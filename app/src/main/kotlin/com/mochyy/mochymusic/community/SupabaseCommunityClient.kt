package com.mochyy.mochymusic.community

import android.content.Context
import com.mochyy.mochymusic.utils.AppProxy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class SupabaseAuthUser(
    val id: String = "",
    val email: String = "",
    @SerialName("user_metadata") val userMetadata: JsonObject? = null,
) {
    fun extractedAvatarUrl(): String {
        val m = userMetadata ?: return ""
        return m["avatar_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: m["picture"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: ""
    }

    fun extractedDisplayName(): String {
        val m = userMetadata ?: return ""
        return m["full_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: m["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: ""
    }
}

@Serializable
private data class SupabaseAuthResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseAuthUser? = null,
    val msg: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

@Singleton
class SupabaseCommunityClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(AppProxy.dispatcher)
            .connectionPool(AppProxy.connectionPool)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun baseUrl() = CloudConfig.url(context)
    private fun anonKey() = CloudConfig.anonKey(context)

    fun toAuthEmail(usernameOrEmail: String): String {
        val clean = usernameOrEmail.trim().lowercase()
        return if ('@' in clean) clean else "${clean.replace(Regex("[^a-z0-9._-]"), "_")}@dauxanh.music"
    }

    suspend fun signUp(usernameOrEmail: String, displayName: String, password: String): Result<CommunitySession> =
        withContext(Dispatchers.IO) {
            if (!CloudConfig.isConfigured(context)) {
                return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
            }
            val email = toAuthEmail(usernameOrEmail)
            val cleanUsername = usernameOrEmail.trim().substringBefore('@').lowercase()
            val body = buildJsonObject {
                put("email", email)
                put("password", password)
                put("data", buildJsonObject {
                    put("username", cleanUsername)
                    put("display_name", displayName.ifBlank { cleanUsername })
                })
            }.toString()

            val req = Request.Builder()
                .url("${baseUrl()}/auth/v1/signup")
                .header("apikey", anonKey())
                .header("Authorization", "Bearer ${anonKey()}")
                .post(body.toRequestBody(jsonMedia))
                .build()

            runCatching {
                client.newCall(req).execute().use { res ->
                    val raw = res.body.string()
                    if (!res.isSuccessful) {
                        val errMsg = runCatching { json.parseToJsonElement(raw).jsonObject["msg"]?.jsonPrimitive?.content }.getOrNull()
                            ?: runCatching { json.parseToJsonElement(raw).jsonObject["error_description"]?.jsonPrimitive?.content }.getOrNull()
                            ?: "Đăng ký thất bại (${res.code})"
                        throw IllegalStateException(errMsg)
                    }
                    val parsed = json.decodeFromString<SupabaseAuthResponse>(raw)
                    val token = parsed.accessToken
                        ?: throw IllegalStateException("Cần tắt 'Confirm email' trong Supabase Auth để đăng ký 1 chạm")
                    val uid = parsed.user?.id ?: throw IllegalStateException("Thiếu user id")
                    upsertInitialProfile(uid, cleanUsername, displayName.ifBlank { cleanUsername }, token)
                    val profile = fetchProfileById(uid)
                    CommunitySession(
                        userId = uid,
                        username = profile?.username ?: cleanUsername,
                        email = email,
                        accessToken = token,
                        refreshToken = parsed.refreshToken.orEmpty(),
                        role = profile?.role ?: "user",
                        avatarUrl = profile?.avatarUrl.orEmpty(),
                    )
                }
            }
        }

    suspend fun signIn(usernameOrEmail: String, password: String): Result<CommunitySession> =
        withContext(Dispatchers.IO) {
            if (!CloudConfig.isConfigured(context)) {
                return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
            }
            val email = toAuthEmail(usernameOrEmail)
            val cleanUsername = usernameOrEmail.trim().substringBefore('@').lowercase()
            val body = buildJsonObject {
                put("email", email)
                put("password", password)
            }.toString()

            val req = Request.Builder()
                .url("${baseUrl()}/auth/v1/token?grant_type=password")
                .header("apikey", anonKey())
                .header("Authorization", "Bearer ${anonKey()}")
                .post(body.toRequestBody(jsonMedia))
                .build()

            runCatching {
                client.newCall(req).execute().use { res ->
                    val raw = res.body.string()
                    if (!res.isSuccessful) {
                        throw IllegalStateException("Sai tên đăng nhập hoặc mật khẩu (${res.code})")
                    }
                    val parsed = json.decodeFromString<SupabaseAuthResponse>(raw)
                    val token = parsed.accessToken ?: throw IllegalStateException("Thiếu access token")
                    val uid = parsed.user?.id ?: throw IllegalStateException("Thiếu user id")
                    var profile = fetchProfileById(uid)
                    if (profile == null) {
                        upsertInitialProfile(uid, cleanUsername, cleanUsername, token)
                        profile = fetchProfileById(uid)
                    }
                    CommunitySession(
                        userId = uid,
                        username = profile?.username ?: cleanUsername,
                        email = email,
                        accessToken = token,
                        refreshToken = parsed.refreshToken.orEmpty(),
                        role = profile?.role ?: "user",
                        avatarUrl = profile?.avatarUrl.orEmpty(),
                    )
                }
            }
        }

    suspend fun refreshSession(session: CommunitySession): CommunitySession? = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context) || session.refreshToken.isBlank()) return@withContext null
        val body = buildJsonObject { put("refresh_token", session.refreshToken) }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/token?grant_type=refresh_token")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .post(body.toRequestBody(jsonMedia))
            .build()

        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val parsed = json.decodeFromString<SupabaseAuthResponse>(res.body.string())
                val newAccess = parsed.accessToken ?: return@use null
                val profile = fetchProfileById(session.userId)
                session.copy(
                    accessToken = newAccess,
                    refreshToken = parsed.refreshToken ?: session.refreshToken,
                    role = profile?.role ?: session.role,
                    avatarUrl = profile?.avatarUrl?.ifBlank { session.avatarUrl } ?: session.avatarUrl,
                    avatarFrame = profile?.avatarFrame?.ifBlank { session.avatarFrame } ?: session.avatarFrame,
                )
            }
        }.getOrNull()
    }

    private fun upsertInitialProfile(
        uid: String,
        username: String,
        displayName: String,
        token: String,
        avatarUrl: String = "",
    ) {
        val payload = buildJsonObject {
            put("id", uid)
            put("username", username)
            put("display_name", displayName)
            if (avatarUrl.isNotBlank()) put("avatar_url", avatarUrl)
            put("role", "user")
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .header("Prefer", "resolution=merge-duplicates")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        runCatching { client.newCall(req).execute().close() }
    }

    private fun updateProfileAvatar(uid: String, avatarUrl: String, displayName: String, token: String) {
        if (avatarUrl.isBlank() && displayName.isBlank()) return
        val payload = buildJsonObject {
            if (avatarUrl.isNotBlank()) put("avatar_url", avatarUrl)
            if (displayName.isNotBlank()) put("display_name", displayName)
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?id=eq.$uid")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .patch(payload.toRequestBody(jsonMedia))
            .build()
        runCatching { client.newCall(req).execute().close() }
    }

    suspend fun updateMyProfile(
        uid: String,
        token: String,
        displayName: String,
        avatarFrame: String,
        avatarUrl: String? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext Result.failure(IllegalStateException("Chưa cấu hình Cloud"))
        val payload = buildJsonObject {
            if (displayName.isNotBlank()) put("display_name", displayName)
            put("avatar_frame", avatarFrame.ifBlank { "none" })
            if (!avatarUrl.isNullOrBlank() && avatarUrl.startsWith("http")) {
                put("avatar_url", avatarUrl)
            }
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?id=eq.$uid")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .header("Prefer", "return=minimal")
            .patch(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    // Graceful fallback if avatar_frame column isn't added yet: retry display_name only
                    val fallbackPayload = buildJsonObject {
                        if (displayName.isNotBlank()) put("display_name", displayName)
                        if (!avatarUrl.isNullOrBlank() && avatarUrl.startsWith("http")) put("avatar_url", avatarUrl)
                    }.toString()
                    val fallbackReq = Request.Builder()
                        .url("${baseUrl()}/rest/v1/profiles?id=eq.$uid")
                        .header("apikey", anonKey())
                        .header("Authorization", "Bearer $token")
                        .header("Prefer", "return=minimal")
                        .patch(fallbackPayload.toRequestBody(jsonMedia))
                        .build()
                    client.newCall(fallbackReq).execute().close()
                }
            }
        }
    }

    suspend fun fetchProfileById(uid: String): CommunityUserProfile? = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext null
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?id=eq.$uid&select=*")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                json.decodeFromString<List<CommunityUserProfile>>(res.body.string()).firstOrNull()
            }
        }.getOrNull()
    }

    suspend fun fetchAllUsers(): List<CommunityUserProfile> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext emptyList()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?select=*&order=last_active_at.desc&limit=200")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                json.decodeFromString<List<CommunityUserProfile>>(res.body.string())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchTopSongs(): List<SongPlayStat> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext emptyList()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/song_stats?select=*&order=play_count.desc,total_listen_ms.desc&limit=50")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                json.decodeFromString<List<SongPlayStat>>(res.body.string())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun recordListeningTick(
        token: String?,
        songId: String,
        title: String,
        artist: String,
        cover: String,
        isPlaying: Boolean,
        deltaMs: Long,
        countPlay: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext false
        val auth = token?.takeIf { it.isNotBlank() } ?: anonKey()
        val payload = buildJsonObject {
            put("p_song_id", songId)
            put("p_title", title)
            put("p_artist", artist)
            put("p_cover", cover)
            put("p_is_playing", isPlaying)
            put("p_delta_ms", deltaMs.coerceIn(0L, 120_000L))
            put("p_count_play", countPlay)
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/rpc/record_listening_tick")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $auth")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private val pkcePrefs by lazy { context.getSharedPreferences("dauxanh_oauth_pkce", Context.MODE_PRIVATE) }

    fun googleOAuthUrl(): String {
        val verifierBytes = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val verifier = android.util.Base64.encodeToString(
            verifierBytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
        )
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = android.util.Base64.encodeToString(
            digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
        )
        pkcePrefs.edit().putString("code_verifier", verifier).apply()
        val redirect = android.net.Uri.encode("dauxanhmusic://auth/callback")
        return "${baseUrl()}/auth/v1/authorize?provider=google&redirect_to=$redirect&code_challenge=$challenge&code_challenge_method=S256"
    }

    suspend fun exchangePkceCode(code: String): Result<CommunitySession> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) {
            return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
        }
        val verifier = pkcePrefs.getString("code_verifier", "").orEmpty()
        if (verifier.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Phiên PKCE đã hết hạn, vui lòng bấm Đăng nhập Google lại"))
        }
        val body = buildJsonObject {
            put("auth_code", code)
            put("code_verifier", verifier)
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/token?grant_type=pkce")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .post(body.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                val raw = res.body.string()
                if (!res.isSuccessful) {
                    val errMsg = runCatching { json.parseToJsonElement(raw).jsonObject["msg"]?.jsonPrimitive?.content }.getOrNull()
                        ?: runCatching { json.parseToJsonElement(raw).jsonObject["error_description"]?.jsonPrimitive?.content }.getOrNull()
                        ?: "Đăng nhập Google thất bại (${res.code})"
                    throw IllegalStateException(errMsg)
                }
                val parsed = json.decodeFromString<SupabaseAuthResponse>(raw)
                val access = parsed.accessToken ?: throw IllegalStateException("Thiếu access_token từ Google OAuth")
                val refresh = parsed.refreshToken.orEmpty()
                pkcePrefs.edit().remove("code_verifier").apply()
                completeOAuthSession(access, refresh).getOrThrow()
            }
        }
    }

    suspend fun isGoogleProviderEnabled(): Boolean = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext false
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/settings")
            .header("apikey", anonKey())
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use false
                val root = json.parseToJsonElement(res.body.string()).jsonObject
                root["external"]?.jsonObject?.get("google")?.jsonPrimitive?.content == "true"
            }
        }.getOrDefault(false)
    }

    suspend fun updateAnnouncement(token: String, id: Long, title: String, message: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("title", title.trim())
                put("message", message.trim())
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl()}/rest/v1/announcements?id=eq.$id")
                .header("apikey", anonKey())
                .header("Authorization", "Bearer $token")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            runCatching {
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("Không sửa được thông báo (${res.code})")
                }
            }
        }

    suspend fun adminUpdateUser(
        token: String,
        targetUserId: String,
        role: String? = null,
        isBanned: Boolean? = null,
        banReason: String? = null,
        resetListenMs: Boolean = false,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            role?.let { put("role", it) }
            isBanned?.let { put("is_banned", it) }
            banReason?.let { put("ban_reason", it) }
            if (resetListenMs) put("total_listen_ms", 0L)
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?id=eq.$targetUserId")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .patch(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không cập nhật được user (${res.code})")
            }
        }
    }

    suspend fun fetchAppRemoteConfig(): AppRemoteConfig? = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext null
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/app_config?id=eq.1&select=*")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                json.decodeFromString<List<AppRemoteConfig>>(res.body.string()).firstOrNull()
            }
        }.getOrNull()
    }

    suspend fun saveAppRemoteConfig(
        token: String,
        minVersion: String,
        forceUpdateUrl: String,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("id", 1)
            put("min_version", minVersion.trim().ifBlank { "1.0.0" })
            put("force_update_url", forceUpdateUrl.trim())
            put("maintenance_mode", maintenanceMode)
            put("maintenance_message", maintenanceMessage.trim())
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/app_config?id=eq.1")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .header("Prefer", "resolution=merge-duplicates")
            .patch(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không lưu được cấu hình hệ thống (${res.code})")
            }
        }
    }

    suspend fun completeOAuthSession(accessToken: String, refreshToken: String): Result<CommunitySession> =
        withContext(Dispatchers.IO) {
            if (!CloudConfig.isConfigured(context)) {
                return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
            }
            val userReq = Request.Builder()
                .url("${baseUrl()}/auth/v1/user")
                .header("apikey", anonKey())
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            runCatching {
                client.newCall(userReq).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("Xác thực OAuth thất bại (${res.code})")
                    val user = json.decodeFromString<SupabaseAuthUser>(res.body.string())
                    if (user.id.isBlank()) throw IllegalStateException("Thiếu user id từ Google")
                    val fallbackName = user.email.substringBefore('@').ifBlank { "google_user" }
                    val googleDisplay = user.extractedDisplayName().ifBlank { fallbackName }
                    val googleAvatar = user.extractedAvatarUrl()
                    var profile = fetchProfileById(user.id)
                    if (profile == null) {
                        upsertInitialProfile(user.id, fallbackName, googleDisplay, accessToken, googleAvatar)
                        profile = fetchProfileById(user.id)
                    } else if (googleAvatar.isNotBlank() && profile.avatarUrl != googleAvatar) {
                        updateProfileAvatar(user.id, googleAvatar, googleDisplay, accessToken)
                        profile = profile.copy(avatarUrl = googleAvatar)
                    }
                    val resolvedAvatar = googleAvatar.ifBlank { profile?.avatarUrl.orEmpty() }
                    CommunitySession(
                        userId = user.id,
                        username = profile?.username ?: fallbackName,
                        email = user.email,
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        role = profile?.role ?: "user",
                        isBanned = profile?.isBanned ?: false,
                        banReason = profile?.banReason.orEmpty(),
                        avatarUrl = resolvedAvatar,
                    )
                }
            }
        }

    suspend fun fetchAnnouncements(): List<AdminAnnouncement> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext emptyList()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/announcements?select=*&order=pinned.desc,id.desc&limit=20")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                json.decodeFromString<List<AdminAnnouncement>>(res.body.string())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteAnnouncement(token: String, id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/announcements?id=eq.$id")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không xóa được (${res.code})")
            }
        }
    }

    suspend fun setAnnouncementPinned(token: String, id: Long, pinned: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("pinned", pinned) }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/announcements?id=eq.$id")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .patch(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không ghim được (${res.code})")
            }
        }
    }

    suspend fun submitIssueReport(
        songId: String,
        title: String,
        artist: String,
        reason: String,
        reporterUsername: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) {
            return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
        }
        val payload = buildJsonObject {
            put("song_id", songId)
            put("title", title)
            put("artist", artist)
            put("reason", reason.trim().ifBlank { "Lỗi phát nhạc / sai lời" })
            put("reporter_username", reporterUsername.ifBlank { "guest" })
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/reports")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer ${anonKey()}")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không gửi được báo lỗi (${res.code})")
            }
        }
    }

    suspend fun fetchReports(token: String): List<SongIssueReport> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) return@withContext emptyList()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/reports?select=*&order=id.desc&limit=50")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                json.decodeFromString<List<SongIssueReport>>(res.body.string())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteReport(token: String, id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/reports?id=eq.$id")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Không xóa được báo cáo (${res.code})")
            }
        }
    }

    suspend fun sendAdminAnnouncement(
        token: String,
        title: String,
        message: String,
        createdBy: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!CloudConfig.isConfigured(context)) {
            return@withContext Result.failure(IllegalStateException("Chưa kết nối máy chủ Cloud"))
        }
        val payload = buildJsonObject {
            put("title", title.trim())
            put("message", message.trim())
            put("created_by", createdBy.ifBlank { "Admin Tuấn Anh" })
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/announcements")
            .header("apikey", anonKey())
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("Không gửi được (${res.code}) - kiểm tra quyền Admin trong bảng profiles")
                }
            }
        }
    }
}
