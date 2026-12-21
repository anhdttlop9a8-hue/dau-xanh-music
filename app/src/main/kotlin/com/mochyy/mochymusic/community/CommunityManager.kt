package com.mochyy.mochymusic.community

import android.content.Context
import androidx.core.content.edit
import androidx.datastore.preferences.core.edit as dsEdit
import com.mochyy.mochymusic.constants.AvatarFrameKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommunityManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: SupabaseCommunityClient,
) {
    private val prefs = context.getSharedPreferences("dauxanh_community_session", Context.MODE_PRIVATE)
    private val cacheJson = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<CommunitySession?> = _session.asStateFlow()

    private val _users = MutableStateFlow(loadCachedUsers())
    val users: StateFlow<List<CommunityUserProfile>> = _users.asStateFlow()

    private val _topSongs = MutableStateFlow(loadCachedTopSongs())
    val topSongs: StateFlow<List<SongPlayStat>> = _topSongs.asStateFlow()

    private val _announcements = MutableStateFlow(loadCachedAnnouncements())
    val announcements: StateFlow<List<AdminAnnouncement>> = _announcements.asStateFlow()

    private val _reports = MutableStateFlow<List<SongIssueReport>>(emptyList())
    val reports: StateFlow<List<SongIssueReport>> = _reports.asStateFlow()

    private val _remoteConfig = MutableStateFlow<AppRemoteConfig?>(null)
    val remoteConfig: StateFlow<AppRemoteConfig?> = _remoteConfig.asStateFlow()

    private val _googleEnabled = MutableStateFlow(true)
    val googleEnabled: StateFlow<Boolean> = _googleEnabled.asStateFlow()

    private val _unreadBanner = MutableStateFlow<AdminAnnouncement?>(null)
    val unreadBanner: StateFlow<AdminAnnouncement?> = _unreadBanner.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    @Volatile private var activeTrack: MediaMetadata? = null
    @Volatile private var isTrackPlaying: Boolean = false
    @Volatile private var lastTickAtMs: Long = 0L
    @Volatile private var countedSongId: String? = null

    init {
        scope.launch {
            _googleEnabled.value = api.isGoogleProviderEnabled()
            _remoteConfig.value = api.fetchAppRemoteConfig()
            _session.value?.let { current ->
                val refreshed = api.refreshSession(current) ?: current
                val profile = api.fetchProfileById(refreshed.userId)
                val synced = refreshed.copy(
                    username = profile?.username?.ifBlank { refreshed.username } ?: refreshed.username,
                    role = profile?.role ?: refreshed.role,
                    isBanned = profile?.isBanned ?: refreshed.isBanned,
                    banReason = profile?.banReason ?: refreshed.banReason,
                    avatarUrl = profile?.avatarUrl?.ifBlank { refreshed.avatarUrl } ?: refreshed.avatarUrl,
                    avatarFrame = profile?.avatarFrame?.ifBlank { refreshed.avatarFrame } ?: refreshed.avatarFrame,
                )
                saveSession(synced)
            }
            while (isActive) {
                if (CloudConfig.isConfigured(context)) {
                    checkAnnouncements()
                    flushPlaybackTick()
                }
                delay(30_000L)
            }
        }
    }

    fun onPlaybackStateChanged(track: MediaMetadata?, playing: Boolean) {
        val now = System.currentTimeMillis()
        val prevTrack = activeTrack
        val wasPlaying = isTrackPlaying
        val delta = if (wasPlaying && lastTickAtMs > 0L) (now - lastTickAtMs).coerceIn(0L, 60_000L) else 0L

        activeTrack = track
        isTrackPlaying = playing
        lastTickAtMs = if (playing) now else 0L

        val changedTrack = track != null && track.id != prevTrack?.id
        val shouldCount = changedTrack && track != null && track.id != countedSongId
        if (shouldCount && track != null) {
            countedSongId = track.id
        }

        if (!CloudConfig.isConfigured(context)) return

        scope.launch {
            if (prevTrack != null && delta >= 3_000L && changedTrack) {
                api.recordListeningTick(
                    token = _session.value?.accessToken,
                    songId = prevTrack.id,
                    title = prevTrack.title,
                    artist = prevTrack.artists.joinToString { it.name },
                    cover = prevTrack.thumbnailUrl.orEmpty(),
                    isPlaying = false,
                    deltaMs = delta,
                    countPlay = false,
                )
            }
            if (track != null && (changedTrack || !playing)) {
                api.recordListeningTick(
                    token = _session.value?.accessToken,
                    songId = track.id,
                    title = track.title,
                    artist = track.artists.joinToString { it.name },
                    cover = track.thumbnailUrl.orEmpty(),
                    isPlaying = playing,
                    deltaMs = if (changedTrack) 0L else delta,
                    countPlay = shouldCount,
                )
            }
        }
    }

    private suspend fun flushPlaybackTick() {
        val track = activeTrack ?: return
        if (!isTrackPlaying) return
        val now = System.currentTimeMillis()
        val delta = if (lastTickAtMs > 0L) (now - lastTickAtMs).coerceIn(0L, 45_000L) else 0L
        lastTickAtMs = now
        if (delta < 2_000L) return

        val ok = api.recordListeningTick(
            token = _session.value?.accessToken,
            songId = track.id,
            title = track.title,
            artist = track.artists.joinToString { it.name },
            cover = track.thumbnailUrl.orEmpty(),
            isPlaying = true,
            deltaMs = delta,
            countPlay = false,
        )
        if (!ok) {
            _session.value?.let { cur ->
                api.refreshSession(cur)?.let { refreshed ->
                    saveSession(refreshed)
                }
            }
        }
    }

    suspend fun refreshFeed() {
        if (!CloudConfig.isConfigured(context)) return
        _isLoading.value = true
        try {
            val usersList = api.fetchAllUsers()
            val topList = api.fetchTopSongs()
            if (usersList.isNotEmpty()) {
                _users.value = usersList
                saveCachedUsers(usersList)
            }
            if (topList.isNotEmpty()) {
                _topSongs.value = topList
                saveCachedTopSongs(topList)
            }
            _remoteConfig.value = api.fetchAppRemoteConfig()
            _googleEnabled.value = api.isGoogleProviderEnabled()
            _session.value?.let { cur ->
                val latestProfile = api.fetchProfileById(cur.userId)
                if (latestProfile != null && (
                        latestProfile.role != cur.role ||
                            latestProfile.username != cur.username ||
                            latestProfile.isBanned != cur.isBanned ||
                            latestProfile.banReason != cur.banReason ||
                            (latestProfile.avatarUrl.isNotBlank() && latestProfile.avatarUrl != cur.avatarUrl) ||
                            (latestProfile.avatarFrame.isNotBlank() && latestProfile.avatarFrame != cur.avatarFrame) ||
                            latestProfile.totalListenMs > cur.totalListenMs
                        )
                ) {
                    saveSession(
                        cur.copy(
                            role = latestProfile.role,
                            username = latestProfile.username.ifBlank { cur.username },
                            isBanned = latestProfile.isBanned,
                            banReason = latestProfile.banReason,
                            avatarUrl = latestProfile.avatarUrl.ifBlank { cur.avatarUrl },
                            avatarFrame = latestProfile.avatarFrame.ifBlank { cur.avatarFrame },
                            totalListenMs = maxOf(cur.totalListenMs, latestProfile.totalListenMs),
                        ),
                    )
                }
            }
            _session.value?.takeIf { it.isAdmin }?.let { admin ->
                _reports.value = api.fetchReports(admin.accessToken)
            }
            checkAnnouncements()
        } finally {
            _isLoading.value = false
        }
    }

    suspend fun checkAnnouncements(forceShowLatest: Boolean = false, suppressSystemNotify: Boolean = false) {
        val list = api.fetchAnnouncements()
        if (list.isEmpty()) return
        _announcements.value = list
        saveCachedAnnouncements(list)
        val pinnedOrLatest = list.firstOrNull { it.pinned } ?: list.first()
        val fingerprint = "${pinnedOrLatest.id}|${pinnedOrLatest.title.hashCode()}|${pinnedOrLatest.message.hashCode()}|${pinnedOrLatest.pinned}"
        val lastSeenFp = prefs.getString("last_seen_announcement_fp", "").orEmpty()
        val lastSeenId = prefs.getLong("last_seen_announcement_id", 0L)
        val isUpdated = fingerprint != lastSeenFp
        if (forceShowLatest || (pinnedOrLatest.pinned && isUpdated) || pinnedOrLatest.id > lastSeenId || isUpdated) {
            _unreadBanner.value = pinnedOrLatest
            val lastNotifiedFp = prefs.getString("last_notified_announcement_fp", "").orEmpty()
            if (!suppressSystemNotify && fingerprint != lastNotifiedFp) {
                val posted = AnnouncementNotifier.notify(context, pinnedOrLatest)
                if (posted) {
                    prefs.edit {
                        putLong("last_notified_announcement_id", pinnedOrLatest.id)
                        putString("last_notified_announcement_fp", fingerprint)
                    }
                }
            }
        }
    }

    fun googleOAuthUrl(): String = api.googleOAuthUrl()

    suspend fun completePkceCallback(code: String): Result<CommunitySession> {
        val res = api.exchangePkceCode(code)
        res.getOrNull()?.let {
            saveSession(it)
            refreshFeed()
            checkAnnouncements(forceShowLatest = true)
        }
        return res
    }

    suspend fun updateAnnouncement(id: Long, title: String, message: String): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.updateAnnouncement(cur.accessToken, id, title, message)
        if (res.isSuccess) checkAnnouncements(suppressSystemNotify = true)
        return res
    }

    suspend fun adminSetRole(targetUserId: String, makeAdmin: Boolean): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.adminUpdateUser(cur.accessToken, targetUserId, role = if (makeAdmin) "admin" else "user")
        if (res.isSuccess) refreshFeed()
        return res
    }

    suspend fun adminSetBanned(targetUserId: String, banned: Boolean, reason: String = ""): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.adminUpdateUser(cur.accessToken, targetUserId, isBanned = banned, banReason = if (banned) reason else "")
        if (res.isSuccess) refreshFeed()
        return res
    }

    suspend fun adminResetUserStats(targetUserId: String): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.adminUpdateUser(cur.accessToken, targetUserId, resetListenMs = true)
        if (res.isSuccess) refreshFeed()
        return res
    }

    suspend fun adminSaveRemoteConfig(
        minVersion: String,
        forceUpdateUrl: String,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
    ): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.saveAppRemoteConfig(cur.accessToken, minVersion, forceUpdateUrl, maintenanceMode, maintenanceMessage)
        if (res.isSuccess) _remoteConfig.value = api.fetchAppRemoteConfig()
        return res
    }

    suspend fun completeOAuthCallback(accessToken: String, refreshToken: String): Result<CommunitySession> {
        val res = api.completeOAuthSession(accessToken, refreshToken)
        res.getOrNull()?.let {
            saveSession(it)
            refreshFeed()
            checkAnnouncements(forceShowLatest = true)
        }
        return res
    }

    suspend fun deleteAnnouncement(id: Long): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.deleteAnnouncement(cur.accessToken, id)
        if (res.isSuccess) {
            val next = _announcements.value.filterNot { it.id == id }
            _announcements.value = next
            saveCachedAnnouncements(next)
            if (_unreadBanner.value?.id == id) _unreadBanner.value = null
        }
        return res
    }

    suspend fun togglePinAnnouncement(id: Long, currentlyPinned: Boolean): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.setAnnouncementPinned(cur.accessToken, id, !currentlyPinned)
        if (res.isSuccess) checkAnnouncements(suppressSystemNotify = true)
        return res
    }

    suspend fun submitReport(songId: String, title: String, artist: String, reason: String): Result<Unit> =
        api.submitIssueReport(
            songId = songId,
            title = title,
            artist = artist,
            reason = reason,
            reporterUsername = _session.value?.username ?: "guest",
        )

    suspend fun deleteReport(id: Long): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Không có quyền Admin"))
        val res = api.deleteReport(cur.accessToken, id)
        if (res.isSuccess) _reports.value = _reports.value.filterNot { it.id == id }
        return res
    }

    fun onlineUsersCount(): Int {
        val nowMs = System.currentTimeMillis()
        val windowMs = 5L * 60L * 1000L
        return _users.value.count { user ->
            user.isPlaying || parseIsoTimeMs(user.lastActiveAt)?.let { nowMs - it <= windowMs } == true
        }
    }

    private fun parseIsoTimeMs(raw: String): Long? {
        if (raw.isBlank()) return null
        return runCatching {
            val trimmed = raw.substringBefore('.').substringBefore('+').substringBefore('Z')
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.parse(trimmed)?.time
        }.getOrNull()
    }

    private fun saveCachedUsers(list: List<CommunityUserProfile>) {
        runCatching {
            prefs.edit { putString("cache_users", cacheJson.encodeToString(ListSerializer(CommunityUserProfile.serializer()), list)) }
        }
    }

    private fun loadCachedUsers(): List<CommunityUserProfile> =
        prefs.getString("cache_users", null)?.let {
            runCatching { cacheJson.decodeFromString(ListSerializer(CommunityUserProfile.serializer()), it) }.getOrNull()
        }.orEmpty()

    private fun saveCachedTopSongs(list: List<SongPlayStat>) {
        runCatching {
            prefs.edit { putString("cache_top_songs", cacheJson.encodeToString(ListSerializer(SongPlayStat.serializer()), list)) }
        }
    }

    private fun loadCachedTopSongs(): List<SongPlayStat> =
        prefs.getString("cache_top_songs", null)?.let {
            runCatching { cacheJson.decodeFromString(ListSerializer(SongPlayStat.serializer()), it) }.getOrNull()
        }.orEmpty()

    private fun saveCachedAnnouncements(list: List<AdminAnnouncement>) {
        runCatching {
            prefs.edit { putString("cache_announcements", cacheJson.encodeToString(ListSerializer(AdminAnnouncement.serializer()), list)) }
        }
    }

    private fun loadCachedAnnouncements(): List<AdminAnnouncement> =
        prefs.getString("cache_announcements", null)?.let {
            runCatching { cacheJson.decodeFromString(ListSerializer(AdminAnnouncement.serializer()), it) }.getOrNull()
        }.orEmpty()

    fun markAnnouncementRead(id: Long) {
        val current = prefs.getLong("last_seen_announcement_id", 0L)
        val banner = _unreadBanner.value?.takeIf { it.id == id }
            ?: _announcements.value.firstOrNull { it.id == id }
        val fp = banner?.let { "${it.id}|${it.title.hashCode()}|${it.message.hashCode()}|${it.pinned}" }.orEmpty()
        prefs.edit {
            if (id > current) putLong("last_seen_announcement_id", id)
            if (fp.isNotEmpty()) putString("last_seen_announcement_fp", fp)
        }
        if (_unreadBanner.value?.id == id) {
            _unreadBanner.value = null
        }
    }

    suspend fun signUp(username: String, displayName: String, password: String): Result<CommunitySession> {
        val res = api.signUp(username, displayName, password)
        res.getOrNull()?.let {
            saveSession(it)
            refreshFeed()
            checkAnnouncements(forceShowLatest = true)
        }
        return res
    }

    suspend fun signIn(username: String, password: String): Result<CommunitySession> {
        val res = api.signIn(username, password)
        res.getOrNull()?.let {
            saveSession(it)
            refreshFeed()
            checkAnnouncements(forceShowLatest = true)
        }
        return res
    }

    suspend fun updateMyProfile(displayName: String, photoPath: String, avatarFrame: String): Result<Unit> {
        // Persist locally to DataStore immediately so ProfileScreen & Community update instantaneously
        runCatching {
            context.dataStore.dsEdit { ds ->
                if (displayName.isNotBlank()) ds[UsernameKey] = displayName
                if (photoPath.isNotBlank()) ds[ProfilePicUriKey] = photoPath
                ds[AvatarFrameKey] = avatarFrame.ifBlank { "none" }
            }
        }
        val cur = _session.value ?: return Result.success(Unit)
        val updatedSession = cur.copy(
            avatarFrame = avatarFrame.ifBlank { "none" },
            avatarUrl = if (photoPath.startsWith("http")) photoPath else cur.avatarUrl,
        )
        saveSession(updatedSession)
        val res = api.updateMyProfile(
            uid = cur.userId,
            token = cur.accessToken,
            displayName = displayName.ifBlank { cur.username },
            avatarFrame = avatarFrame.ifBlank { "none" },
            avatarUrl = photoPath.takeIf { it.startsWith("http") },
        )
        if (res.isSuccess) {
            refreshFeed()
        }
        return res
    }

    fun signOut() {
        _session.value = null
        prefs.edit { clear() }
    }

    suspend fun sendAdminBroadcast(title: String, message: String): Result<Unit> {
        val cur = _session.value ?: return Result.failure(IllegalStateException("Chưa đăng nhập"))
        if (!cur.isAdmin) return Result.failure(IllegalStateException("Chỉ tài khoản Admin mới có quyền gửi"))
        val res = api.sendAdminAnnouncement(cur.accessToken, title, message, cur.username)
        if (res.isSuccess) {
            checkAnnouncements()
        }
        return res
    }

    private fun saveSession(session: CommunitySession) {
        _session.value = session
        prefs.edit {
            putString("uid", session.userId)
            putString("username", session.username)
            putString("email", session.email)
            putString("access_token", session.accessToken)
            putString("refresh_token", session.refreshToken)
            putString("role", session.role)
            putBoolean("is_banned", session.isBanned)
            putString("ban_reason", session.banReason)
            putString("avatar_url", session.avatarUrl)
            putString("avatar_frame", session.avatarFrame)
            putLong("total_listen_ms", session.totalListenMs)
        }
        // Automatically mirror Google OAuth avatar to app profile picture if unset or previously synced from Google
        val avatar = session.avatarUrl
        if (avatar.isNotBlank()) {
            scope.launch {
                runCatching {
                    context.dataStore.dsEdit { ds ->
                        val current = ds[ProfilePicUriKey].orEmpty()
                        if (current.isBlank() || current.startsWith("https://lh3.googleusercontent.com/")) {
                            ds[ProfilePicUriKey] = avatar
                        }
                    }
                }
            }
        }
    }

    private fun loadSession(): CommunitySession? {
        val uid = prefs.getString("uid", null)?.takeIf { it.isNotBlank() } ?: return null
        val token = prefs.getString("access_token", null)?.takeIf { it.isNotBlank() } ?: return null
        return CommunitySession(
            userId = uid,
            username = prefs.getString("username", "").orEmpty(),
            email = prefs.getString("email", "").orEmpty(),
            accessToken = token,
            refreshToken = prefs.getString("refresh_token", "").orEmpty(),
            role = prefs.getString("role", "user").orEmpty(),
            isBanned = prefs.getBoolean("is_banned", false),
            banReason = prefs.getString("ban_reason", "").orEmpty(),
            avatarUrl = prefs.getString("avatar_url", "").orEmpty(),
            avatarFrame = prefs.getString("avatar_frame", "none").orEmpty().ifBlank { "none" },
            totalListenMs = prefs.getLong("total_listen_ms", 0L),
        )
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Accessor {
        fun communityManager(): CommunityManager
    }

    companion object {
        fun get(context: Context): CommunityManager =
            EntryPointAccessors.fromApplication(context.applicationContext, Accessor::class.java).communityManager()
    }
}
