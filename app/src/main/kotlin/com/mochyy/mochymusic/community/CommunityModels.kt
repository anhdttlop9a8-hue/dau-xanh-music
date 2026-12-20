package com.mochyy.mochymusic.community

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CommunityUserProfile(
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("avatar_frame") val avatarFrame: String = "none",
    val role: String = "user",
    @SerialName("is_banned") val isBanned: Boolean = false,
    @SerialName("ban_reason") val banReason: String = "",
    @SerialName("current_song_id") val currentSongId: String = "",
    @SerialName("current_song_title") val currentSongTitle: String = "",
    @SerialName("current_song_artist") val currentSongArtist: String = "",
    @SerialName("current_song_cover") val currentSongCover: String = "",
    @SerialName("is_playing") val isPlaying: Boolean = false,
    @SerialName("total_listen_ms") val totalListenMs: Long = 0L,
    @SerialName("last_active_at") val lastActiveAt: String = "",
) {
    val isAdmin: Boolean get() = role.equals("admin", ignoreCase = true)
}

@Serializable
data class SongPlayStat(
    @SerialName("song_id") val songId: String = "",
    val title: String = "",
    val artist: String = "",
    val cover: String = "",
    @SerialName("play_count") val playCount: Long = 0L,
    @SerialName("total_listen_ms") val totalListenMs: Long = 0L,
    @SerialName("last_played_at") val lastPlayedAt: String = "",
)

@Serializable
data class AdminAnnouncement(
    val id: Long = 0L,
    val title: String = "",
    val message: String = "",
    @SerialName("created_by") val createdBy: String = "Admin",
    val pinned: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SongIssueReport(
    val id: Long = 0L,
    @SerialName("song_id") val songId: String = "",
    val title: String = "",
    val artist: String = "",
    val reason: String = "",
    @SerialName("reporter_username") val reporterUsername: String = "guest",
    val status: String = "open",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AppRemoteConfig(
    val id: Int = 1,
    @SerialName("min_version") val minVersion: String = "1.0.0",
    @SerialName("force_update_url") val forceUpdateUrl: String = "",
    @SerialName("maintenance_mode") val maintenanceMode: Boolean = false,
    @SerialName("maintenance_message") val maintenanceMessage: String = "",
)

data class CommunitySession(
    val userId: String,
    val username: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val role: String = "user",
    val isBanned: Boolean = false,
    val banReason: String = "",
    val avatarUrl: String = "",
    val avatarFrame: String = "none",
    val totalListenMs: Long = 0L,
) {
    val isAdmin: Boolean get() = role.equals("admin", ignoreCase = true)
}
