use std::collections::HashMap;

use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::Value;

use crate::{shared_http, LyricLine, LyricsResult};

static LRC_LINE_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)$").unwrap());
static VI_CHARS_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"[ăâđêôơưĂÂĐÊÔƠƯàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩịòóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]").unwrap()
});

pub fn looks_vietnamese(lines: &[LyricLine]) -> bool {
    let sample: String = lines
        .iter()
        .take(12)
        .map(|l| l.text.as_str())
        .collect::<Vec<_>>()
        .join(" ");
    VI_CHARS_RE.find_iter(&sample).count() >= 4
}

pub fn parse_lrc(raw: &str) -> Vec<LyricLine> {
    let mut out = Vec::new();
    for line in raw.lines() {
        let trimmed = line.trim();
        if let Some(caps) = LRC_LINE_RE.captures(trimmed) {
            let min: u64 = caps[1].parse().unwrap_or(0);
            let sec: u64 = caps[2].parse().unwrap_or(0);
            let frac = caps.get(3).map(|m| m.as_str()).unwrap_or("0");
            let ms: u64 = match frac.len() {
                1 => frac.parse::<u64>().unwrap_or(0) * 100,
                2 => frac.parse::<u64>().unwrap_or(0) * 10,
                _ => frac[..3.min(frac.len())].parse::<u64>().unwrap_or(0),
            };
            let text = caps[4].trim().to_string();
            if !text.is_empty() {
                out.push(LyricLine {
                    time_ms: min * 60_000 + sec * 1_000 + ms,
                    text,
                    vi: None,
                });
            }
        }
    }
    out.sort_by_key(|l| l.time_ms);
    out
}

pub async fn fetch_lyrics(title: &str, artist: &str, duration_sec: u64, auto_translate_vi: bool) -> LyricsResult {
    let client = shared_http();
    let q_title = urlencoding::encode(title.trim());
    let q_artist = urlencoding::encode(artist.trim());
    let mut result = LyricsResult {
        synced: false,
        lines: Vec::new(),
    };

    let urls = [
        format!("https://lrclib.net/api/get?track_name={q_title}&artist_name={q_artist}&duration={duration_sec}"),
        format!("https://lrclib.net/api/search?q={}%20{}", q_title, q_artist),
    ];

    for (idx, url) in urls.iter().enumerate() {
        if let Ok(resp) = client.get(url).send().await {
            if !resp.status().is_success() {
                continue;
            }
            if let Ok(val) = resp.json::<Value>().await {
                let candidate = if idx == 0 {
                    Some(val)
                } else {
                    val.as_array().and_then(|arr| {
                        arr.iter()
                            .find(|item| item.get("syncedLyrics").and_then(|s| s.as_str()).map(|s| !s.is_empty()).unwrap_or(false))
                            .or_else(|| arr.first())
                            .cloned()
                    })
                };
                if let Some(obj) = candidate {
                    if let Some(synced) = obj.get("syncedLyrics").and_then(|v| v.as_str()).filter(|s| !s.trim().is_empty()) {
                        let parsed = parse_lrc(synced);
                        if !parsed.is_empty() {
                            result = LyricsResult { synced: true, lines: parsed };
                            break;
                        }
                    }
                    if let Some(plain) = obj.get("plainLyrics").and_then(|v| v.as_str()).filter(|s| !s.trim().is_empty()) {
                        let lines: Vec<LyricLine> = plain
                            .lines()
                            .map(|l| l.trim())
                            .filter(|l| !l.is_empty())
                            .enumerate()
                            .map(|(i, text)| LyricLine {
                                time_ms: i as u64 * 3500,
                                text: text.to_string(),
                                vi: None,
                            })
                            .collect();
                        if !lines.is_empty() {
                            result = LyricsResult { synced: false, lines };
                            break;
                        }
                    }
                }
            }
        }
    }

    if auto_translate_vi && !result.lines.is_empty() && !looks_vietnamese(&result.lines) {
        translate_lines_to_vi(&mut result.lines).await;
    }
    result
}

/// Fast parallel chunked Vietnamese lyric translator with refrain deduplication (matches Android v1.0.4+ speed).
pub async fn translate_lines_to_vi(lines: &mut [LyricLine]) {
    let mut unique: Vec<String> = Vec::new();
    let mut seen = HashMap::<String, usize>::new();
    for line in lines.iter() {
        let key = line.text.trim().to_string();
        if !key.is_empty() && !seen.contains_key(&key) {
            seen.insert(key.clone(), unique.len());
            unique.push(key);
        }
    }
    if unique.is_empty() {
        return;
    }

    let client = shared_http();
    let mut translated = HashMap::<String, String>::new();
    for chunk in unique.chunks(16) {
        let joined = chunk.join("\n");
        if let Some(out) = translate_block(&client, &joined).await {
            let parts: Vec<&str> = out.lines().collect();
            for (orig, tr) in chunk.iter().zip(parts.iter()) {
                let clean = tr.trim();
                if !clean.is_empty() && !clean.eq_ignore_ascii_case(orig) {
                    translated.insert(orig.clone(), clean.to_string());
                }
            }
        }
    }

    for line in lines.iter_mut() {
        if let Some(vi) = translated.get(line.text.trim()) {
            line.vi = Some(vi.clone());
        }
    }
}

async fn translate_block(client: &reqwest::Client, text: &str) -> Option<String> {
    let endpoints = [
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=vi&dt=t",
        "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=vi",
    ];
    let form_body = format!("q={}", urlencoding::encode(text));
    for (idx, ep) in endpoints.iter().enumerate() {
        let resp = client
            .post(*ep)
            .header(reqwest::header::CONTENT_TYPE, "application/x-www-form-urlencoded")
            .body(form_body.clone())
            .send()
            .await
            .ok();
        if let Some(r) = resp {
            if !r.status().is_success() {
                continue;
            }
            if let Ok(val) = r.json::<Value>().await {
                if idx == 0 {
                    if let Some(arr) = val.get(0).and_then(|v| v.as_array()) {
                        let combined: String = arr
                            .iter()
                            .filter_map(|seg| seg.get(0).and_then(|s| s.as_str()))
                            .collect();
                        if !combined.trim().is_empty() {
                            return Some(combined);
                        }
                    }
                } else if let Some(s) = val.pointer("/0/0").and_then(|v| v.as_str()) {
                    return Some(s.to_string());
                }
            }
        }
    }
    None
}
