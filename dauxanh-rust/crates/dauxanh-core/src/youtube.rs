use serde_json::Value;

use crate::{bolero, shared_http, StreamResolved, Track};

const PIPED_INSTANCES: &[&str] = &[
    "https://api.piped.private.coffee",
    "https://pipedapi.kavin.rocks",
    "https://pipedapi.adminforge.de",
    "https://pipedapi.drgns.space",
];

fn parse_piped_item(obj: &Value) -> Option<Track> {
    let url = obj.get("url")?.as_str()?;
    let vid = url
        .split("v=")
        .nth(1)
        .map(|s| s.split('&').next().unwrap_or(s))
        .unwrap_or("")
        .trim();
    if vid.is_empty() {
        return None;
    }
    let title = obj.get("title")?.as_str()?.trim().to_string();
    let artist = obj
        .get("uploaderName")
        .and_then(|v| v.as_str())
        .unwrap_or("YouTube Music")
        .trim()
        .to_string();
    let thumbnail = obj
        .get("thumbnail")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let duration_sec = obj.get("duration").and_then(|v| v.as_u64()).unwrap_or(0);
    Some(Track {
        id: vid.to_string(),
        title,
        artist,
        thumbnail,
        duration_sec,
        source: "youtube".to_string(),
        stream_url: None,
        is_hls: false,
    })
}

pub async fn search_tracks(query: &str, limit: usize) -> Vec<Track> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let client = shared_http();
    let enc = urlencoding::encode(q);
    for base in PIPED_INSTANCES {
        let url = format!("{base}/search?q={enc}&filter=music_songs");
        if let Ok(resp) = client.get(&url).send().await {
            if resp.status().is_success() {
                if let Ok(root) = resp.json::<Value>().await {
                    let tracks: Vec<Track> = root
                        .get("items")
                        .and_then(|v| v.as_array())
                        .map(|arr| arr.iter().filter_map(parse_piped_item).take(limit).collect())
                        .unwrap_or_default();
                    if !tracks.is_empty() {
                        return tracks;
                    }
                }
            }
        }
    }
    Vec::new()
}

pub async fn resolve_stream(video_id: &str) -> Option<StreamResolved> {
    let vid = video_id.trim();
    if vid.is_empty() {
        return None;
    }
    let client = shared_http();
    for base in PIPED_INSTANCES {
        let url = format!("{base}/streams/{vid}");
        if let Ok(resp) = client.get(&url).send().await {
            if !resp.status().is_success() {
                continue;
            }
            if let Ok(root) = resp.json::<Value>().await {
                if let Some(streams) = root.get("audioStreams").and_then(|v| v.as_array()) {
                    let best = streams
                        .iter()
                        .filter(|s| {
                            s.get("url")
                                .and_then(|u| u.as_str())
                                .map(|u| u.starts_with("http"))
                                .unwrap_or(false)
                        })
                        .max_by_key(|s| {
                            let bitrate = s.get("bitrate").and_then(|b| b.as_u64()).unwrap_or(0);
                            let mime = s.get("mimeType").and_then(|m| m.as_str()).unwrap_or("");
                            let bonus = if mime.contains("mp4") || mime.contains("m4a") { 50_000 } else { 0 };
                            bitrate + bonus
                        });
                    if let Some(pick) = best {
                        if let Some(u) = pick.get("url").and_then(|v| v.as_str()) {
                            return Some(StreamResolved {
                                url: u.to_string(),
                                is_hls: false,
                                source: "youtube".to_string(),
                            });
                        }
                    }
                }
                if let Some(hls) = root.get("hls").and_then(|v| v.as_str()) {
                    if hls.starts_with("http") {
                        return Some(StreamResolved {
                            url: hls.to_string(),
                            is_hls: true,
                            source: "youtube".to_string(),
                        });
                    }
                }
            }
        }
    }
    None
}

pub async fn related_tracks(video_id: &str, title: Option<&str>, artist: Option<&str>, limit: usize) -> Vec<Track> {
    let client = shared_http();
    for base in PIPED_INSTANCES {
        if let Ok(resp) = client.get(format!("{base}/streams/{video_id}")).send().await {
            if let Ok(root) = resp.json::<Value>().await {
                let list: Vec<Track> = root
                    .get("relatedStreams")
                    .and_then(|v| v.as_array())
                    .map(|arr| {
                        arr.iter()
                            .filter_map(parse_piped_item)
                            .filter(|t| !bolero::is_unwanted_text(&t.title, &t.artist))
                            .take(limit)
                            .collect()
                    })
                    .unwrap_or_default();
                if !list.is_empty() {
                    return list;
                }
            }
        }
    }
    let q = artist.or(title).unwrap_or("");
    search_tracks(q, limit)
        .await
        .into_iter()
        .filter(|t| t.id != video_id && !bolero::is_unwanted_text(&t.title, &t.artist))
        .collect()
}
