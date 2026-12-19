use std::collections::BTreeMap;

use hmac::{Hmac, Mac};
use sha2::{Digest, Sha256, Sha512};

#[cfg(feature = "network")]
use std::time::{SystemTime, UNIX_EPOCH};
#[cfg(feature = "network")]
use once_cell::sync::Lazy;
#[cfg(feature = "network")]
use regex::Regex;
#[cfg(feature = "network")]
use serde_json::Value;
#[cfg(feature = "network")]
use tokio::sync::RwLock;

#[cfg(feature = "network")]
use crate::{bolero, shared_http, PlaylistResult, StreamResolved, Track};

#[cfg(feature = "network")]
const API_KEY: &str = "88265e23d4284f25963e6eedac8fbfa3";
const SECRET_KEY: &str = "2aa2d1c561e809b267f3638c4a307aab";
const API_VERSION: &str = "1.11.1";
#[cfg(feature = "network")]
const BASE_URL: &str = "https://zingmp3.vn";

#[cfg(feature = "network")]
static COOKIE_CACHE: Lazy<RwLock<(String, u64)>> = Lazy::new(|| RwLock::new((String::new(), 0)));
#[cfg(feature = "network")]
static PLAYLIST_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?i)(?:m\.)?(?:zingmp3\.vn|mp3\.zing\.vn)/(?:album|playlist)/[^/?#]+/([A-Za-z0-9]+)\.html").unwrap()
});
#[cfg(feature = "network")]
static SONG_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?i)(?:m\.)?(?:zingmp3\.vn|mp3\.zing\.vn)/bai-hat/[^/?#]+/([A-Za-z0-9]+)\.html").unwrap()
});
#[cfg(feature = "network")]
static ANY_ID_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"(?i)/([A-Za-z0-9]{8,14})\.html").unwrap());

#[cfg(feature = "network")]
fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub fn sha256_hex(input: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(input.as_bytes());
    hex::encode(hasher.finalize())
}

pub fn hmac_sha512_hex(key: &str, data: &str) -> String {
    type HmacSha512 = Hmac<Sha512>;
    let mut mac = HmacSha512::new_from_slice(key.as_bytes()).expect("hmac key");
    mac.update(data.as_bytes());
    hex::encode(mac.finalize().into_bytes())
}

/// Computes exact Zing MP3 v2 request signature (shared with Android JNI bridge).
pub fn sign_path(path: &str, ctime: &str, id: Option<&str>) -> String {
    let mut params = BTreeMap::new();
    params.insert("ctime", ctime);
    params.insert("version", API_VERSION);
    if let Some(id_val) = id.filter(|s| !s.is_empty()) {
        params.insert("id", id_val);
    }
    let hash_input: String = params.iter().map(|(k, v)| format!("{k}={v}")).collect();
    let payload = format!("{path}{}", sha256_hex(&hash_input));
    hmac_sha512_hex(SECRET_KEY, &payload)
}

#[cfg(feature = "network")]
async fn ensure_cookie(force: bool) -> String {
    let now = now_secs();
    if !force {
        let guard = COOKIE_CACHE.read().await;
        if !guard.0.is_empty() && now.saturating_sub(guard.1) < 1200 {
            return guard.0.clone();
        }
    }
    let client = shared_http();
    if let Ok(resp) = client.get(format!("{BASE_URL}/")).send().await {
        let mut pairs = Vec::new();
        for val in resp.headers().get_all(reqwest::header::SET_COOKIE) {
            if let Ok(s) = val.to_str() {
                if let Some(first) = s.split(';').next() {
                    let trimmed = first.trim();
                    if trimmed.contains('=') && !pairs.iter().any(|p| p == trimmed) {
                        pairs.push(trimmed.to_string());
                    }
                }
            }
        }
        if !pairs.is_empty() {
            let joined = pairs.join("; ");
            let mut guard = COOKIE_CACHE.write().await;
            *guard = (joined.clone(), now);
            return joined;
        }
    }
    COOKIE_CACHE.read().await.0.clone()
}

#[cfg(feature = "network")]
async fn api_get(path: &str, id: Option<&str>, extra: &[(&str, &str)]) -> Option<Value> {
    let client = shared_http();
    for attempt in 0..2 {
        let cookie = ensure_cookie(attempt > 0).await;
        let ctime = now_secs().to_string();
        let sig = sign_path(path, &ctime, id);

        let mut query_parts: Vec<String> = extra
            .iter()
            .map(|(k, v)| format!("{}={}", urlencoding::encode(k), urlencoding::encode(v)))
            .collect();
        query_parts.push(format!("ctime={ctime}"));
        if let Some(id_val) = id.filter(|s| !s.is_empty()) {
            query_parts.push(format!("id={}", urlencoding::encode(id_val)));
        }
        query_parts.push(format!("version={API_VERSION}"));
        query_parts.push(format!("sig={sig}"));
        query_parts.push(format!("apiKey={API_KEY}"));

        let url = format!("{BASE_URL}{path}?{}", query_parts.join("&"));
        let mut req = client.get(&url).header("Referer", format!("{BASE_URL}/"));
        if !cookie.is_empty() {
            req = req.header("Cookie", cookie);
        }

        if let Ok(resp) = req.send().await {
            if let Ok(root) = resp.json::<Value>().await {
                if root.get("err").and_then(|v| v.as_i64()) == Some(0) {
                    return root.get("data").cloned();
                }
            }
        }
    }
    None
}

#[cfg(feature = "network")]
fn parse_track(obj: &Value) -> Option<Track> {
    let id = obj.get("encodeId")?.as_str()?.trim();
    if id.is_empty() {
        return None;
    }
    if obj.get("streamingStatus").and_then(|v| v.as_i64()) == Some(2) {
        // VIP-only preview on Zing MP3 (still playable via 128 or fallback, keep non-empty)
    }
    let title = obj.get("title")?.as_str()?.trim().to_string();
    let artist = obj
        .get("artistsNames")
        .and_then(|v| v.as_str())
        .unwrap_or("Unknown")
        .trim()
        .to_string();
    let thumbnail = obj
        .get("thumbnailM")
        .or_else(|| obj.get("thumbnail"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let duration_sec = obj.get("duration").and_then(|v| v.as_u64()).unwrap_or(0);
    Some(Track {
        id: format!("zmp3:{id}"),
        title,
        artist,
        thumbnail,
        duration_sec,
        source: "zing".to_string(),
        stream_url: None,
        is_hls: false,
    })
}

#[cfg(feature = "network")]
pub async fn chart_realtime(filter_bolero: bool) -> Vec<Track> {
    let Some(data) = api_get("/api/v2/page/get/chart-home", None, &[]).await else {
        return Vec::new();
    };
    let items = data
        .pointer("/RTChart/items")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    items
        .iter()
        .filter_map(parse_track)
        .filter(|t| !filter_bolero || !bolero::is_unwanted_text(&t.title, &t.artist))
        .collect()
}

#[cfg(feature = "network")]
pub async fn new_releases(filter_bolero: bool) -> Vec<Track> {
    let Some(data) = api_get("/api/v2/page/get/newrelease-chart", None, &[]).await else {
        return chart_realtime(filter_bolero).await.into_iter().take(20).collect();
    };
    let items = data
        .get("items")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    items
        .iter()
        .filter_map(parse_track)
        .filter(|t| !filter_bolero || !bolero::is_unwanted_text(&t.title, &t.artist))
        .collect()
}

#[cfg(feature = "network")]
pub async fn search_tracks(query: &str, limit: usize) -> Vec<Track> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let Some(data) = api_get("/api/v2/search/multi", None, &[("q", q)]).await else {
        return Vec::new();
    };
    data.get("songs")
        .and_then(|v| v.as_array())
        .map(|arr| arr.iter().filter_map(parse_track).take(limit).collect())
        .unwrap_or_default()
}

#[cfg(feature = "network")]
pub async fn resolve_stream(raw_id: &str) -> Option<StreamResolved> {
    let clean = raw_id.trim().trim_start_matches("zmp3:");
    if clean.is_empty() {
        return None;
    }
    let data = api_get("/api/v2/song/get/streaming", Some(clean), &[]).await?;
    for key in ["320", "128"] {
        if let Some(url) = data.get(key).and_then(|v| v.as_str()) {
            if url.starts_with("http") {
                return Some(StreamResolved {
                    url: url.to_string(),
                    is_hls: url.contains(".m3u8"),
                    source: "zing".to_string(),
                });
            }
        }
    }
    None
}

#[cfg(feature = "network")]
pub async fn import_url(url: &str) -> Result<PlaylistResult, String> {
    let clean = url.trim();
    if clean.to_lowercase().contains("zing-chart") {
        let tracks = chart_realtime(false).await;
        if tracks.is_empty() {
            return Err("Không tải được bảng xếp hạng #zingchart.".into());
        }
        let cover = tracks.first().map(|t| t.thumbnail.clone()).unwrap_or_default();
        return Ok(PlaylistResult {
            name: "#zingchart Realtime".into(),
            cover,
            source: "zing".into(),
            tracks,
        });
    }
    if let Some(caps) = SONG_RE.captures(clean) {
        let sid = caps.get(1).map(|m| m.as_str()).unwrap_or("");
        let data = api_get("/api/v2/song/get/info", Some(sid), &[])
            .await
            .ok_or_else(|| "Không tìm thấy bài hát Zing MP3 này.".to_string())?;
        let track = parse_track(&data).ok_or_else(|| "Dữ liệu bài hát không hợp lệ.".to_string())?;
        return Ok(PlaylistResult {
            name: track.title.clone(),
            cover: track.thumbnail.clone(),
            source: "zing".into(),
            tracks: vec![track],
        });
    }
    let pid = PLAYLIST_RE
        .captures(clean)
        .and_then(|c| c.get(1))
        .or_else(|| ANY_ID_RE.captures(clean).and_then(|c| c.get(1)))
        .map(|m| m.as_str())
        .ok_or_else(|| "Hãy dán link playlist, album, bài hát hoặc #zingchart từ zingmp3.vn.".to_string())?;

    let data = api_get("/api/v2/page/get/playlist", Some(pid), &[])
        .await
        .ok_or_else(|| "Không đọc được playlist Zing MP3.".to_string())?;
    let name = data
        .get("title")
        .and_then(|v| v.as_str())
        .unwrap_or("Playlist Zing MP3")
        .to_string();
    let cover = data
        .get("thumbnailM")
        .or_else(|| data.get("thumbnail"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let tracks: Vec<Track> = data
        .pointer("/song/items")
        .and_then(|v| v.as_array())
        .map(|arr| arr.iter().filter_map(parse_track).collect())
        .unwrap_or_default();
    if tracks.is_empty() {
        return Err("Playlist Zing MP3 trống hoặc không khả dụng.".into());
    }
    Ok(PlaylistResult {
        name,
        cover,
        source: "zing".into(),
        tracks,
    })
}
