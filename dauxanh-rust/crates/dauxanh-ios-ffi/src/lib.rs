use std::collections::HashMap;
use std::ffi::{CStr, c_char};
use std::net::SocketAddr;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::OnceLock;

use axum::body::Body;
use axum::extract::Query;
use axum::http::{header, HeaderMap, HeaderValue, StatusCode};
use axum::response::{Html, IntoResponse, Response};
use axum::routing::get;
use axum::{Json, Router};
use serde_json::{json, Value};

const INDEX_HTML: &str = include_str!("../../../web/index.html");
const STYLES_CSS: &str = include_str!("../../../web/styles.css");
const FRAMES_JS: &str = include_str!("../../../web/frames.js");
const VISUALIZER_JS: &str = include_str!("../../../web/visualizer.js");
const STORY_JS: &str = include_str!("../../../web/story.js");
const APP_JS: &str = include_str!("../../../web/app.js");

static SERVER_PORT: OnceLock<u16> = OnceLock::new();
static ENGINE_VERSION: &[u8] = b"2.8.1-rust-ios\0";

#[no_mangle]
pub extern "C" fn dauxanh_ios_version() -> *const c_char {
    ENGINE_VERSION.as_ptr() as *const c_char
}

#[no_mangle]
pub extern "C" fn dauxanh_ios_is_unwanted_text(
    title: *const c_char,
    subtitle: *const c_char,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        let t = if title.is_null() {
            ""
        } else {
            unsafe { CStr::from_ptr(title) }.to_str().unwrap_or("")
        };
        let s = if subtitle.is_null() {
            ""
        } else {
            unsafe { CStr::from_ptr(subtitle) }.to_str().unwrap_or("")
        };
        if dauxanh_core::bolero::is_unwanted_text(t, s) {
            1
        } else {
            0
        }
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "C" fn dauxanh_ios_tiktok_punch(samples: *mut f32, len: i32, drive: f32) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if samples.is_null() || len <= 0 || len > 1_048_576 {
            return;
        }
        let slice = unsafe { std::slice::from_raw_parts_mut(samples, len as usize) };
        dauxanh_core::dsp::tiktok_punch_process_inplace(slice, drive);
    }));
}

#[no_mangle]
pub extern "C" fn dauxanh_ios_start_server() -> u16 {
    if let Some(&port) = SERVER_PORT.get() {
        return port;
    }
    catch_unwind(AssertUnwindSafe(|| {
        let (tx, rx) = std::sync::mpsc::channel::<u16>();
        std::thread::Builder::new()
            .name("dauxanh-ios-axum".to_string())
            .spawn(move || {
                let rt = match tokio::runtime::Builder::new_multi_thread()
                    .worker_threads(2)
                    .enable_all()
                    .build()
                {
                    Ok(rt) => rt,
                    Err(_) => {
                        let _ = tx.send(0);
                        return;
                    }
                };
                rt.block_on(async move {
                    let app = Router::new()
                        .route("/", get(|| async { Html(INDEX_HTML) }))
                        .route("/styles.css", get(|| async {
                            ([(header::CONTENT_TYPE, "text/css; charset=utf-8")], STYLES_CSS)
                        }))
                        .route("/frames.js", get(|| async {
                            ([(header::CONTENT_TYPE, "application/javascript; charset=utf-8")], FRAMES_JS)
                        }))
                        .route("/visualizer.js", get(|| async {
                            ([(header::CONTENT_TYPE, "application/javascript; charset=utf-8")], VISUALIZER_JS)
                        }))
                        .route("/story.js", get(|| async {
                            ([(header::CONTENT_TYPE, "application/javascript; charset=utf-8")], STORY_JS)
                        }))
                        .route("/app.js", get(|| async {
                            ([(header::CONTENT_TYPE, "application/javascript; charset=utf-8")], APP_JS)
                        }))
                        .route("/api/health", get(api_health))
                        .route("/api/home", get(api_home))
                        .route("/api/search", get(api_search))
                        .route("/api/stream", get(api_stream))
                        .route("/api/related", get(api_related))
                        .route("/api/lyrics", get(api_lyrics))
                        .route("/api/import", get(api_import))
                        .route("/api/proxy", get(api_proxy));

                    let listener = match tokio::net::TcpListener::bind(SocketAddr::from(([127, 0, 0, 1], 0))).await {
                        Ok(l) => l,
                        Err(_) => {
                            let _ = tx.send(0);
                            return;
                        }
                    };
                    let port = listener.local_addr().map(|a| a.port()).unwrap_or(0);
                    let _ = tx.send(port);
                    if port > 0 {
                        let _ = axum::serve(listener, app).await;
                    }
                });
            })
            .ok();

        let port = rx
            .recv_timeout(std::time::Duration::from_secs(5))
            .unwrap_or(0);
        if port > 0 {
            let _ = SERVER_PORT.set(port);
        }
        port
    }))
    .unwrap_or(0)
}

async fn api_health() -> Json<Value> {
    Json(json!({
        "ok": true,
        "engine": dauxanh_core::CORE_VERSION,
        "platform": "ios-rust-ipa",
        "supabaseUrl": dauxanh_core::SUPABASE_URL,
        "supabaseKey": dauxanh_core::SUPABASE_ANON_KEY,
        "adminEmail": dauxanh_core::ADMIN_EMAIL,
    }))
}

async fn api_home() -> Json<Value> {
    let (mut chart, mut fresh) = tokio::join!(
        dauxanh_core::zing::chart_realtime(true),
        dauxanh_core::zing::new_releases(true),
    );
    if chart.is_empty() {
        chart = dauxanh_core::soundcloud::search_tracks("V-Pop Top Hit 2026", 16).await;
    }
    if fresh.is_empty() {
        fresh = dauxanh_core::soundcloud::search_tracks("Nhạc trẻ Việt Nam mới 2026", 16).await;
    }
    Json(json!({
        "chart": chart,
        "newReleases": fresh,
    }))
}

async fn api_search(Query(q): Query<HashMap<String, String>>) -> Json<Value> {
    let query = q.get("q").cloned().unwrap_or_default();
    let source = q.get("source").cloned().unwrap_or_else(|| "all".to_string());
    if query.trim().is_empty() {
        return Json(json!({ "tracks": [] }));
    }
    let tracks = match source.as_str() {
        "zing" => dauxanh_core::zing::search_tracks(&query, 24).await,
        "soundcloud" => dauxanh_core::soundcloud::search_tracks(&query, 24).await,
        "youtube" => dauxanh_core::youtube::search_tracks(&query, 24).await,
        _ => {
            let (z, s, y) = tokio::join!(
                dauxanh_core::zing::search_tracks(&query, 12),
                dauxanh_core::soundcloud::search_tracks(&query, 12),
                dauxanh_core::youtube::search_tracks(&query, 12),
            );
            let mut merged = Vec::new();
            let max_len = z.len().max(s.len()).max(y.len());
            for i in 0..max_len {
                if let Some(t) = z.get(i) { merged.push(t.clone()); }
                if let Some(t) = s.get(i) { merged.push(t.clone()); }
                if let Some(t) = y.get(i) { merged.push(t.clone()); }
            }
            merged
        }
    };
    Json(json!({ "tracks": tracks }))
}

async fn api_stream(Query(q): Query<HashMap<String, String>>) -> Json<Value> {
    let id = q.get("id").cloned().unwrap_or_default();
    let title = q.get("title").cloned().unwrap_or_default();
    let artist = q.get("artist").cloned().unwrap_or_default();

    let resolved = if id.starts_with("zmp3:") {
        dauxanh_core::zing::resolve_stream(&id).await
    } else if id.starts_with("sc:") {
        dauxanh_core::soundcloud::resolve_stream(&id).await
    } else {
        dauxanh_core::youtube::resolve_stream(&id).await
    };

    let resolved = match resolved {
        Some(r) => Some(r),
        None if !title.is_empty() => {
            let fallback_q = format!("{title} {artist}").trim().to_string();
            let sc = dauxanh_core::soundcloud::search_tracks(&fallback_q, 3).await;
            let mut found = None;
            for cand in sc {
                if let Some(r) = dauxanh_core::soundcloud::resolve_stream(&cand.id).await {
                    found = Some(r);
                    break;
                }
            }
            if found.is_none() {
                let z = dauxanh_core::zing::search_tracks(&fallback_q, 3).await;
                for cand in z {
                    if let Some(r) = dauxanh_core::zing::resolve_stream(&cand.id).await {
                        found = Some(r);
                        break;
                    }
                }
            }
            found
        }
        None => None,
    };

    match resolved {
        Some(r) => {
            let proxied = format!("/api/proxy?url={}", urlencoding::encode(&r.url));
            Json(json!({
                "ok": true,
                "url": proxied,
                "rawUrl": r.url,
                "isHls": r.is_hls,
                "source": r.source,
            }))
        }
        None => Json(json!({ "ok": false, "error": "Không lấy được luồng phát cho bài này." })),
    }
}

async fn api_related(Query(q): Query<HashMap<String, String>>) -> Json<Value> {
    let id = q.get("id").cloned().unwrap_or_default();
    let title = q.get("title").cloned();
    let artist = q.get("artist").cloned();
    let tracks = if id.starts_with("sc:") {
        dauxanh_core::soundcloud::related_tracks(&id, title.as_deref(), artist.as_deref(), 16).await
    } else if id.starts_with("zmp3:") {
        let query = artist
            .as_deref()
            .filter(|s| !s.trim().is_empty())
            .or(title.as_deref())
            .unwrap_or("V-Pop");
        dauxanh_core::zing::search_tracks(query, 16)
            .await
            .into_iter()
            .filter(|t| t.id != id && !dauxanh_core::bolero::is_unwanted_text(&t.title, &t.artist))
            .collect()
    } else {
        dauxanh_core::youtube::related_tracks(&id, title.as_deref(), artist.as_deref(), 16).await
    };
    Json(json!({ "tracks": tracks }))
}

async fn api_lyrics(Query(q): Query<HashMap<String, String>>) -> Json<Value> {
    let title = q.get("title").cloned().unwrap_or_default();
    let artist = q.get("artist").cloned().unwrap_or_default();
    let duration = q.get("duration").and_then(|s| s.parse::<u64>().ok()).unwrap_or(0);
    let translate = q.get("translate").map(|s| s != "0").unwrap_or(true);
    let res = dauxanh_core::lyrics::fetch_lyrics(&title, &artist, duration, translate).await;
    Json(json!(res))
}

async fn api_import(Query(q): Query<HashMap<String, String>>) -> Json<Value> {
    let url = q.get("url").cloned().unwrap_or_default();
    let low = url.to_lowercase();
    let res = if low.contains("zingmp3.vn") || low.contains("mp3.zing.vn") {
        dauxanh_core::zing::import_url(&url).await
    } else if low.contains("soundcloud.com") {
        dauxanh_core::soundcloud::import_url(&url).await
    } else {
        Err("Hỗ trợ dán link Zing MP3 (playlist/album/bài hát/#zingchart) hoặc SoundCloud.".into())
    };
    match res {
        Ok(pl) => Json(json!({ "ok": true, "playlist": pl })),
        Err(e) => Json(json!({ "ok": false, "error": e })),
    }
}

async fn api_proxy(Query(q): Query<HashMap<String, String>>, req_headers: HeaderMap) -> Response {
    let Some(target) = q.get("url").filter(|u| u.starts_with("http")) else {
        return (StatusCode::BAD_REQUEST, "missing url").into_response();
    };
    let client = dauxanh_core::shared_http();
    let mut builder = client.get(target);
    if let Some(range) = req_headers.get(header::RANGE) {
        builder = builder.header(header::RANGE, range);
    }
    if target.contains("zdn.vn") || target.contains("zingmp3") {
        builder = builder.header("Referer", "https://zingmp3.vn/");
    }

    let Ok(upstream) = builder.send().await else {
        return (StatusCode::BAD_GATEWAY, "upstream fetch failed").into_response();
    };
    let status = StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::OK);
    let content_type = upstream
        .headers()
        .get(header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("application/octet-stream")
        .to_string();

    if content_type.contains("mpegurl") || target.contains(".m3u8") {
        let text = upstream.text().await.unwrap_or_default();
        let base_dir = target.rsplit_once('/').map(|(b, _)| b).unwrap_or(target);
        let rewritten: String = text
            .lines()
            .map(|line| {
                let t = line.trim();
                if t.is_empty() || t.starts_with('#') {
                    line.to_string()
                } else {
                    let abs = if t.starts_with("http") {
                        t.to_string()
                    } else {
                        format!("{base_dir}/{t}")
                    };
                    format!("/api/proxy?url={}", urlencoding::encode(&abs))
                }
            })
            .collect::<Vec<_>>()
            .join("\n");
        let mut resp = Response::new(Body::from(rewritten));
        *resp.status_mut() = status;
        resp.headers_mut().insert(
            header::CONTENT_TYPE,
            HeaderValue::from_static("application/vnd.apple.mpegurl"),
        );
        resp.headers_mut().insert(
            header::ACCESS_CONTROL_ALLOW_ORIGIN,
            HeaderValue::from_static("*"),
        );
        return resp;
    }

    let mut out_headers = HeaderMap::new();
    for h in [
        header::CONTENT_TYPE,
        header::CONTENT_LENGTH,
        header::CONTENT_RANGE,
        header::ACCEPT_RANGES,
        header::CACHE_CONTROL,
    ] {
        if let Some(v) = upstream.headers().get(&h) {
            out_headers.insert(h, v.clone());
        }
    }
    out_headers.insert(header::ACCESS_CONTROL_ALLOW_ORIGIN, HeaderValue::from_static("*"));

    let stream = upstream.bytes_stream();
    let mut resp = Response::new(Body::from_stream(stream));
    *resp.status_mut() = status;
    *resp.headers_mut() = out_headers;
    resp
}
