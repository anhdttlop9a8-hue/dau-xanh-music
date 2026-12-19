use serde_json::{json, Value};

use crate::{shared_http, SUPABASE_ANON_KEY, SUPABASE_URL};

pub async fn fetch_all_users() -> Value {
    let client = shared_http();
    match client
        .get(format!("{SUPABASE_URL}/rest/v1/profiles?select=*&order=last_active_at.desc&limit=200"))
        .header("apikey", SUPABASE_ANON_KEY)
        .header("Authorization", format!("Bearer {SUPABASE_ANON_KEY}"))
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r.json::<Value>().await.unwrap_or(json!([])),
        _ => json!([]),
    }
}

pub async fn fetch_top_songs() -> Value {
    let client = shared_http();
    match client
        .get(format!("{SUPABASE_URL}/rest/v1/song_stats?select=*&order=play_count.desc,total_listen_ms.desc&limit=50"))
        .header("apikey", SUPABASE_ANON_KEY)
        .header("Authorization", format!("Bearer {SUPABASE_ANON_KEY}"))
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r.json::<Value>().await.unwrap_or(json!([])),
        _ => json!([]),
    }
}

pub async fn fetch_announcements() -> Value {
    let client = shared_http();
    match client
        .get(format!("{SUPABASE_URL}/rest/v1/announcements?select=*&order=pinned.desc,created_at.desc&limit=20"))
        .header("apikey", SUPABASE_ANON_KEY)
        .header("Authorization", format!("Bearer {SUPABASE_ANON_KEY}"))
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r.json::<Value>().await.unwrap_or(json!([])),
        _ => json!([]),
    }
}
