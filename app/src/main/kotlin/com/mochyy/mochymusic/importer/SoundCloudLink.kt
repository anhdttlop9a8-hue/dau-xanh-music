// SoundCloudLink.kt

package com.mochyy.mochymusic.importer

import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.net.URLEncoder

/**
 * Reads public (and secret-link) SoundCloud playlists/albums, likes, and single tracks through
 * SoundCloud's web API v2, using recursive batch hydration and smart Vietnamese title/artist
 * parsing so fan-uploaded tracks still match reliably.
 */
internal object SoundCloudLink {

    private const val API = "https://api-v2.soundcloud.com"
    internal val SET_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/sets/([^/?#]+)(?:/(s-[A-Za-z0-9_-]+))?""", RegexOption.IGNORE_CASE)
    internal val LIKES_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/likes/?(?:\?.*)?$""", RegexOption.IGNORE_CASE)
    private val TRACK_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/([^/?#]+)(?:/(s-[A-Za-z0-9_-]+))?""", RegexOption.IGNORE_CASE)
    private val CLIENT_ID_REGEX = Regex("""(?:client_?id["']?\s*[:=]\s*["']?)([A-Za-z0-9]{20,40})""", RegexOption.IGNORE_CASE)
    private val ASSET_SCRIPT_REGEX = Regex("""https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js""")
    private val RESERVED_SLUGS = setOf("discover", "stream", "search", "you", "upload", "settings", "pages", "terms-of-use", "popular", "charts", "tracks", "sets", "likes", "reposts", "albums", "following", "followers")

    // Smaller batches avoid URL-length/single-bad-ID failures; recursive fallback splits failing batches down to 1
    private const val TRACK_BATCH = 25
    private const val MAX_LIKES_PAGES = 40

    private val DASH_SPLIT_REGEX = Regex("""\s[-–—]\s""")
    private val PIPE_TAIL_REGEX = Regex("""\s*\|\s*.*$""")

    @Volatile private var clientId: String? = null

    fun looksLikeTrackUrl(url: String): Boolean {
        val m = TRACK_REGEX.find(url) ?: return false
        val user = m.groupValues[1].lowercase()
        val slug = m.groupValues[2].lowercase()
        return user !in RESERVED_SLUGS && slug !in RESERVED_SLUGS
    }

    suspend fun fetch(url: String): ParsedImport {
        val cleaned = url.trim().replace("https://m.soundcloud.com/", "https://soundcloud.com/")
            .replace("http://m.soundcloud.com/", "https://soundcloud.com/")
            .replace("https://www.soundcloud.com/", "https://soundcloud.com/")

        SET_REGEX.find(cleaned)?.let { return fetchSet(it) }
        LIKES_REGEX.find(cleaned)?.let { return fetchLikes(it.groupValues[1]) }
        TRACK_REGEX.find(cleaned)?.takeIf { looksLikeTrackUrl(cleaned) }?.let { return fetchSingleTrack(it) }

        throw LinkImportException("Hãy dán link playlist, album, likes hoặc bài hát SoundCloud công khai.")
    }

    private suspend fun fetchSet(match: MatchResult): ParsedImport {
        val user = match.groupValues[1]
        val set = match.groupValues[2]
        val secret = match.groupValues[3].takeIf { it.isNotBlank() }
        val page = buildString {
            append("https://soundcloud.com/$user/sets/$set")
            if (secret != null) append("/$secret")
        }
        val playlist = api("$API/resolve?url=${URLEncoder.encode(page, "UTF-8")}") as? JsonObject
            ?: throw LinkImportException("Không đọc được dữ liệu playlist từ SoundCloud.")

        val name = playlist.string("title") ?: "SoundCloud playlist"
        val entries = playlist["tracks"].array()
        val isAlbum = (playlist["is_album"] as? JsonPrimitive)?.booleanOrNull == true
        val (tracks, skippedCount) = readTracks(entries, album = if (isAlbum) name else null)
        if (tracks.isEmpty()) {
            throw LinkImportException("Playlist SoundCloud này không có bài hát nào đọc được (có thể đang ở chế độ riêng tư hoặc bị chặn vùng).")
        }

        val warnings = buildList {
            if (skippedCount > 0) {
                add("SoundCloud đã ẩn hoặc chặn $skippedCount bài không đọc được trong tổng số ${entries.size} bài.")
            }
        }
        val cover = (playlist.string("artwork_url") ?: entries.firstNotNullOfOrNull { it.obj()?.string("artwork_url") })
            ?.replace("-large.", "-t500x500.")
        val origin = PlaylistOrigin(
            remoteId = playlist.idString("id"),
            remoteUrl = playlist.string("permalink_url") ?: page,
            author = playlist["user"].obj()?.toAuthor(),
        )
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            warnings = warnings,
            provider = ImportSource.SOUNDCLOUD,
            playlistCovers = if (cover != null) mapOf(name to cover) else emptyMap(),
            playlistOrigins = mapOf(name to origin),
        )
    }

    private suspend fun fetchSingleTrack(match: MatchResult): ParsedImport {
        val user = match.groupValues[1]
        val slug = match.groupValues[2]
        val secret = match.groupValues[3].takeIf { it.isNotBlank() }
        val page = buildString {
            append("https://soundcloud.com/$user/$slug")
            if (secret != null) append("/$secret")
        }
        val obj = api("$API/resolve?url=${URLEncoder.encode(page, "UTF-8")}") as? JsonObject
            ?: throw LinkImportException("Không đọc được bài hát SoundCloud này.")
        val track = obj.toTrack(album = null)
            ?: throw LinkImportException("Bài hát SoundCloud này đang bị ẩn hoặc không hỗ trợ.")
        val cover = obj.string("artwork_url")?.replace("-large.", "-t500x500.")
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(track.title to listOf(track)),
            provider = ImportSource.SOUNDCLOUD,
            playlistCovers = if (cover != null) mapOf(track.title to cover) else emptyMap(),
            playlistOrigins = mapOf(
                track.title to PlaylistOrigin(
                    remoteId = obj.idString("id"),
                    remoteUrl = obj.string("permalink_url") ?: page,
                    author = obj["user"].obj()?.toAuthor(),
                ),
            ),
        )
    }

    private suspend fun fetchLikes(userSlug: String): ParsedImport {
        val userUrl = "https://soundcloud.com/$userSlug"
        val user = api("$API/resolve?url=${URLEncoder.encode(userUrl, "UTF-8")}") as? JsonObject
            ?: throw LinkImportException("Không tìm thấy tài khoản SoundCloud này.")
        val uid = user.idString("id") ?: throw LinkImportException("Không đọc được ID tài khoản SoundCloud.")
        val display = user.string("username") ?: userSlug

        val tracks = mutableListOf<ImportedTrack>()
        var nextUrl: String? = "$API/users/$uid/track_likes?limit=100&linked_partitioning=1"
        var pages = 0
        while (nextUrl != null && pages++ < MAX_LIKES_PAGES) {
            val page = api(nextUrl) as? JsonObject ?: break
            page["collection"].array().forEach { item ->
                val trackObj = item.obj()?.get("track").obj() ?: return@forEach
                trackObj.toTrack(album = null)?.let { tracks += it }
            }
            nextUrl = page.string("next_href")?.takeIf { it.startsWith("https://api-v2.soundcloud.com/") }
        }
        if (tracks.isEmpty()) throw LinkImportException("Tài khoản SoundCloud này chưa có bài yêu thích công khai.")
        val name = "SoundCloud Likes — $display"
        val cover = user.string("avatar_url")?.replace("-large.", "-t500x500.")
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            provider = ImportSource.SOUNDCLOUD,
            playlistCovers = if (cover != null) mapOf(name to cover) else emptyMap(),
            playlistOrigins = mapOf(
                name to PlaylistOrigin(
                    remoteId = "likes:$uid",
                    remoteUrl = "$userUrl/likes",
                    author = user.toAuthor(),
                ),
            ),
        )
    }

    /** Hydrates missing track stubs with recursive batch splitting so one dead/blocked ID never drops 50 tracks. */
    private suspend fun readTracks(entries: List<JsonElement>, album: String?): Pair<List<ImportedTrack>, Int> {
        val full = HashMap<String, JsonObject>(entries.size)
        val missing = mutableListOf<String>()
        entries.forEach { element ->
            val obj = element.obj() ?: return@forEach
            val id = obj.idString("id") ?: return@forEach
            if (obj.string("title") != null) full[id] = obj else missing += id
        }
        missing.distinct().chunked(TRACK_BATCH).forEach { ids ->
            hydrateBatch(ids, full)
            // Keep requests polite so large playlists (300-1000+ songs) don't trip 429 rate limits
            if (missing.size > TRACK_BATCH) delay(120L)
        }
        val tracks = entries.mapNotNull { element ->
            element.obj()?.idString("id")?.let(full::get)?.toTrack(album)
        }
        return tracks to (entries.size - tracks.size).coerceAtLeast(0)
    }

    private suspend fun hydrateBatch(ids: List<String>, out: MutableMap<String, JsonObject>) {
        if (ids.isEmpty()) return
        val result = runCatching {
            api("$API/tracks?ids=${ids.joinToString(",")}") as? JsonArray
        }.getOrNull()
        if (result != null) {
            result.forEach { elem ->
                val obj = elem.obj() ?: return@forEach
                obj.idString("id")?.let { out[it] = obj }
            }
            return
        }
        // Batch failed (often a single blocked/deleted track or transient error) -> split and isolate bad IDs
        if (ids.size == 1) return
        val mid = (ids.size + 1) / 2
        hydrateBatch(ids.subList(0, mid), out)
        hydrateBatch(ids.subList(mid, ids.size), out)
    }

    private fun JsonObject.toTrack(album: String?): ImportedTrack? {
        val rawTitle = string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val metaArtist = this["publisher_metadata"].obj()?.string("artist")?.trim()?.takeIf { it.isNotEmpty() }
        val uploader = this["user"].obj()?.string("username")?.trim().orEmpty()

        // Vietnamese/indie SoundCloud tracks frequently put "Artist - Song | Channel" in the title while user.username is a fan page
        val (title, artist) = if (metaArtist != null) {
            rawTitle to metaArtist
        } else {
            val noPipe = rawTitle.replace(PIPE_TAIL_REGEX, "").trim()
            val parts = DASH_SPLIT_REGEX.split(noPipe, limit = 2)
            if (parts.size == 2 && parts[0].length in 2..48 && parts[1].length in 2..80) {
                parts[1].trim() to parts[0].trim()
            } else {
                noPipe.ifEmpty { rawTitle } to uploader
            }
        }
        val thumb = string("artwork_url")?.replace("-large.", "-t500x500.")
        val id = idString("id")
        return ImportedTrack(
            title = title,
            artist = artist,
            album = album,
            durationMs = long("duration"),
            thumbnailUrl = thumb,
            sourceId = id?.let { "soundcloud:track:$it" },
        )
    }

    private fun JsonObject.toAuthor(): PlaylistAuthor? {
        val name = string("username") ?: return null
        return PlaylistAuthor(
            name = name,
            avatarUrl = string("avatar_url")?.replace("-large.", "-t300x300."),
            profileUrl = string("permalink_url"),
        )
    }

    /** Calls SoundCloud API v2, refreshing client_id on 401/403 and backing off on 429/5xx. */
    private suspend fun api(url: String): JsonElement {
        val sep = if ('?' in url) '&' else '?'
        repeat(4) { attempt ->
            val id = clientId ?: readClientId()
            val authedUrl = if ("client_id=" in url) url else "$url${sep}client_id=$id"
            val response = LinkImporter.get(authedUrl)
            when (response.status.value) {
                in 200..299 -> return LinkImporter.json.parseToJsonElement(response.bodyAsText())
                401, 403 -> {
                    clientId = null
                    if (attempt < 3) delay(350L * (attempt + 1))
                }
                404 -> throw LinkImportException("Playlist hoặc bài hát SoundCloud này đang ở chế độ riêng tư hoặc không tồn tại.")
                429, 502, 503, 504 -> {
                    val waitMs = (response.headers["Retry-After"]?.toLongOrNull()?.coerceIn(1, 10) ?: (1L shl attempt)) * 800L
                    if (attempt < 3) delay(waitMs)
                }
                else -> throw LinkImportException("SoundCloud trả về mã lỗi (${response.status.value}).")
            }
        }
        throw LinkImportException("SoundCloud đang tạm giới hạn truy cập. Hãy thử lại sau ít phút.")
    }

    private suspend fun readClientId(): String {
        val home = LinkImporter.getOk("https://soundcloud.com/", "SoundCloud")
        CLIENT_ID_REGEX.find(home)?.groupValues?.get(1)?.let {
            clientId = it
            return it
        }
        val scripts = ASSET_SCRIPT_REGEX.findAll(home).map { it.value }.distinct().toList().takeLast(10)
        for (scriptUrl in scripts.asReversed()) {
            val js = runCatching { LinkImporter.getOk(scriptUrl, "SoundCloud") }.getOrNull() ?: continue
            CLIENT_ID_REGEX.find(js)?.groupValues?.get(1)?.let {
                clientId = it
                return it
            }
        }
        throw LinkImportException("SoundCloud vừa đổi cấu trúc trang nên tạm thời chưa lấy được mã truy cập.")
    }
}
