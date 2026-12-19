pub mod bolero;
pub mod dsp;
pub mod lyrics;
pub mod soundcloud;
pub mod supabase;
pub mod youtube;
pub mod zing;

use serde::{Deserialize, Serialize};

pub const CORE_VERSION: &str = "2.7.0-rust";
pub const SUPABASE_URL: &str = "https://kqpfhbyieqrkgdppndyt.supabase.co";
pub const SUPABASE_ANON_KEY: &str = "sb_publishable_36C5eSk-ho_9HNffu9Kl9g_EL0vXfX3";
pub const ADMIN_EMAIL: &str = "anhdtt.lop9a8@gmail.com";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Track {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub thumbnail: String,
    pub duration_sec: u64,
    pub source: String, // "zing" | "soundcloud" | "youtube"
    #[serde(default)]
    pub stream_url: Option<String>,
    #[serde(default)]
    pub is_hls: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlaylistResult {
    pub name: String,
    pub cover: String,
    pub source: String,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LyricLine {
    pub time_ms: u64,
    pub text: String,
    #[serde(default)]
    pub vi: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LyricsResult {
    pub synced: bool,
    pub lines: Vec<LyricLine>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamResolved {
    pub url: String,
    pub is_hls: bool,
    pub source: String,
}

pub fn shared_http() -> reqwest::Client {
    reqwest::Client::builder()
        .user_agent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
        .timeout(std::time::Duration::from_secs(18))
        .build()
        .expect("reqwest client")
}
