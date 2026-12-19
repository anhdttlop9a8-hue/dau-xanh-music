use std::collections::HashSet;

use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::Value;
use tokio::sync::RwLock;

use crate::{bolero, shared_http, PlaylistResult, StreamResolved, Track};

const API: &str = "https://api-v2.soundcloud.com";

static CLIENT_ID: Lazy<RwLock<Option<String>>> = Lazy::new(|| RwLock::new(None));
static ASSET_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js"#).unwrap());
static STRICT_CID_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"client_id\s*:\s*["']([A-Za-z0-9]{24,40})["']"#).unwrap());
static BROAD_CID_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?i)(?:client_?id["']?\s*[:=]\s*["']?)([A-Za-z0-9]{24,40})"#).unwrap());

async fn ensure_client_id(force: bool) -> Option<String> {
    if !force {
        if let Some(cid) = CLIENT_ID.read().await.clone() {
            return Some(cid);
        }
    }
    let client = shared_http();
    let html = client.get("https://soundcloud.com/").send().await.ok()?.text().await.ok()?;
    let scripts: Vec<String> = ASSET_RE
        .find_iter(&html)
        .map(|m| m.as_str().to_string())
        .collect();
    for script_url in scripts.into_iter().rev().take(12) {
        if let Ok(resp) = client.get(&script_url).send().await {
            if let Ok(js) = resp.text().await {
                if let Some(cid) = STRICT_CID_RE
                    .captures(&js)
                    .or_else(|| BROAD_CID_RE.captures(&js))
                    .and_then(|c| c.get(1))
                    .map(|m| m.as_str().to_string())
                {
                    *CLIENT_ID.write().await = Some(cid.clone());
                    return Some(cid);
                }
            }
        }
    }
    None
}

async fn api_get(url: &str) -> Option<Value> {
    let client = shared_http();
    for attempt in 0..2 {
        let cid = ensure_client_id(attempt > 0).await?;
        let sep = if url.contains('?') { '&' } else { '?' };
        let full = format!("{url}{sep}client_id={cid}");
        if let Ok(resp) = client.get(&full).send().await {
            if resp.status().is_success() {
                if let Ok(v) = resp.json::<Value>().await {
                    return Some(v);
                }
            }
        }
    }
    None
}

fn parse_track(obj: &Value) -> Option<Track> {
    if obj.get("policy").and_then(|v| v.as_str()).map(|s| s.eq_ignore_ascii_case("BLOCK")) == Some(true) {
        return None;
    }
    let id = obj
        .get("id")
        .and_then(|v| v.as_u64().map(|n| n.to_string()).or_else(|| v.as_str().map(|s| s.to_string())))?;
    let title = obj.get("title")?.as_str()?.trim().to_string();
    if title.is_empty() {
        return None;
    }
    let artist = obj
        .pointer("/publisher_metadata/artist")
        .or_else(|| obj.pointer("/user/username"))
        .and_then(|v| v.as_str())
        .unwrap_or("SoundCloud")
        .trim()
        .to_string();
    let art = obj
        .get("artwork_url")
        .or_else(|| obj.pointer("/user/avatar_url"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .replace("-large.", "-t500x500.");
    let duration_sec = obj.get("duration").and_then(|v| v.as_u64()).unwrap_or(0) / 1000;
    Some(Track {
        id: format!("sc:{id}"),
        title,
        artist,
        thumbnail: art,
        duration_sec,
        source: "soundcloud".to_string(),
        stream_url: None,
        is_hls: false,
    })
}

pub async fn search_tracks(query: &str, limit: usize) -> Vec<Track> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let url = format!(
        "{API}/search/tracks?q={}&limit={}",
        urlencoding::encode(q),
        limit.clamp(1, 30)
    );
    let Some(root) = api_get(&url).await else {
        return Vec::new();
    };
    root.get("collection")
        .and_then(|v| v.as_array())
        .map(|arr| arr.iter().filter_map(parse_track).collect())
        .unwrap_or_default()
}

pub async fn related_tracks(
    track_id: &str,
    title: Option<&str>,
    artist: Option<&str>,
    limit: usize,
) -> Vec<Track> {
    let clean = track_id
        .trim()
        .trim_start_matches("sc:")
        .trim_start_matches("soundcloud:track:");
    let mut out = Vec::with_capacity(limit);
    let mut seen = HashSet::new();
    if !clean.is_empty() {
        seen.insert(format!("sc:{clean}"));
        let url = format!("{API}/tracks/{clean}/related?limit={}", limit.clamp(5, 30));
        if let Some(root) = api_get(&url).await {
            if let Some(arr) = root.get("collection").and_then(|v| v.as_array()) {
                for item in arr {
                    if let Some(t) = parse_track(item) {
                        if seen.insert(t.id.clone()) && !bolero::is_unwanted_text(&t.title, &t.artist) {
                            out.push(t);
                            if out.len() >= limit {
                                return out;
                            }
                        }
                    }
                }
            }
        }
    }
    if out.len() < 6 {
        let q = artist
            .filter(|s| !s.trim().is_empty())
            .or(title.filter(|s| !s.trim().is_empty()))
            .unwrap_or("");
        if !q.is_empty() {
            for t in search_tracks(q, limit).await {
                if seen.insert(t.id.clone()) && !bolero::is_unwanted_text(&t.title, &t.artist) {
                    out.push(t);
                    if out.len() >= limit {
                        break;
                    }
                }
            }
        }
    }
    out
}

pub async fn resolve_stream(raw_id: &str) -> Option<StreamResolved> {
    let clean = raw_id
        .trim()
        .trim_start_matches("sc:")
        .trim_start_matches("soundcloud:track:");
    if clean.is_empty() {
        return None;
    }
    let obj = api_get(&format!("{API}/tracks/{clean}")).await?;
    let mut transcodings = obj
        .pointer("/media/transcodings")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    if transcodings.is_empty() {
        return None;
    }
    transcodings.sort_by_key(|t| {
        let proto = t.pointer("/format/protocol").and_then(|v| v.as_str()).unwrap_or("");
        let mime = t.pointer("/format/mime_type").and_then(|v| v.as_str()).unwrap_or("");
        let snipped = t.get("snipped").and_then(|v| v.as_bool()).unwrap_or(false);
        let rank = match (proto, mime.contains("mp4"), mime.contains("mpeg")) {
            ("progressive", _, _) => 0,
            ("hls", true, _) => 1,
            ("hls", _, true) => 2,
            ("hls", _, _) => 3,
            _ => 4,
        };
        if snipped { rank + 10 } else { rank }
    });
    let track_auth = obj.get("track_authorization").and_then(|v| v.as_str()).unwrap_or("");
    for t in transcodings {
        let Some(turl) = t.get("url").and_then(|v| v.as_str()) else {
            continue;
        };
        let is_hls = t.pointer("/format/protocol").and_then(|v| v.as_str()) == Some("hls");
        let full = if track_auth.is_empty() {
            turl.to_string()
        } else {
            let sep = if turl.contains('?') { '&' } else { '?' };
            format!("{turl}{sep}track_authorization={}", urlencoding::encode(track_auth))
        };
        if let Some(res) = api_get(&full).await {
            if let Some(stream_url) = res.get("url").and_then(|v| v.as_str()) {
                if stream_url.starts_with("http") {
                    return Some(StreamResolved {
                        url: stream_url.to_string(),
                        is_hls,
                        source: "soundcloud".to_string(),
                    });
                }
            }
        }
    }
    None
}

pub async fn import_url(url: &str) -> Result<PlaylistResult, String> {
    let cleaned = url
        .trim()
        .replace("https://m.soundcloud.com/", "https://soundcloud.com/")
        .replace("http://m.soundcloud.com/", "https://soundcloud.com/")
        .replace("https://www.soundcloud.com/", "https://soundcloud.com/");
    let resolved = api_get(&format!("{API}/resolve?url={}", urlencoding::encode(&cleaned)))
        .await
        .ok_or_else(|| "Không đọc được link SoundCloud (có thể đang riêng tư).".to_string())?;
    let kind = resolved.get("kind").and_then(|v| v.as_str()).unwrap_or("");
    if kind == "track" {
        let t = parse_track(&resolved).ok_or_else(|| "Bài hát SoundCloud bị ẩn hoặc chặn.".to_string())?;
        return Ok(PlaylistResult {
            name: t.title.clone(),
            cover: t.thumbnail.clone(),
            source: "soundcloud".into(),
            tracks: vec![t],
        });
    }
    if kind == "playlist" {
        let name = resolved.get("title").and_then(|v| v.as_str()).unwrap_or("SoundCloud Playlist").to_string();
        let entries = resolved.get("tracks").and_then(|v| v.as_array()).cloned().unwrap_or_default();
        let mut tracks = Vec::new();
        let mut missing_ids = Vec::new();
        for e in &entries {
            if e.get("title").is_some() {
                if let Some(t) = parse_track(e) {
                    tracks.push(t);
                }
            } else if let Some(id) = e.get("id").and_then(|v| v.as_u64()) {
                missing_ids.push(id.to_string());
            }
        }
        for chunk in missing_ids.chunks(25) {
            let ids_param = chunk.join(",");
            if let Some(arr) = api_get(&format!("{API}/tracks?ids={ids_param}")).await.and_then(|v| v.as_array().cloned()) {
                for item in arr {
                    if let Some(t) = parse_track(&item) {
                        tracks.push(t);
                    }
                }
            }
        }
        if tracks.is_empty() {
            return Err("Playlist SoundCloud không có bài hát công khai nào.".into());
        }
        let cover = resolved
            .get("artwork_url")
            .and_then(|v| v.as_str())
            .map(|s| s.replace("-large.", "-t500x500."))
            .or_else(|| tracks.first().map(|t| t.thumbnail.clone()))
            .unwrap_or_default();
        return Ok(PlaylistResult {
            name,
            cover,
            source: "soundcloud".into(),
            tracks,
        });
    }
    Err("Hãy dán link bài hát hoặc playlist SoundCloud công khai.".into())
}
