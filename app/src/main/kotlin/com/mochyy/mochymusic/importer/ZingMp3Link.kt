// ZingMp3Link.kt

package com.mochyy.mochymusic.importer

import com.mochyy.mochymusic.module.catalog.CatalogArtistRef
import com.mochyy.mochymusic.module.catalog.SongItem
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Live Zing MP3 v2 client for importing playlists, albums, songs, and #zingchart,
 * 1-tap playlist re-sync, live search, and direct 320/128 kbps MP3 playback (`zmp3:<encodeId>`).
 */
object ZingMp3Link {

    private const val API_KEY = "88265e23d4284f25963e6eedac8fbfa3"
    private const val SECRET_KEY = "2aa2d1c561e809b267f3638c4a307aab"
    private const val API_VERSION = "1.11.1"
    private const val BASE_URL = "https://zingmp3.vn"

    internal val PLAYLIST_REGEX = Regex(
        """(?:m\.)?(?:zingmp3\.vn|mp3\.zing\.vn)/(?:album|playlist)/[^/?#]+/([A-Za-z0-9]+)\.html""",
        RegexOption.IGNORE_CASE,
    )
    internal val SONG_REGEX = Regex(
        """(?:m\.)?(?:zingmp3\.vn|mp3\.zing\.vn)/bai-hat/[^/?#]+/([A-Za-z0-9]+)\.html""",
        RegexOption.IGNORE_CASE,
    )
    internal val CHART_REGEX = Regex(
        """(?:m\.)?(?:zingmp3\.vn|mp3\.zing\.vn)/zing-chart""",
        RegexOption.IGNORE_CASE,
    )
    private val ANY_ID_REGEX = Regex("""/([A-Za-z0-9]{8,14})\.html""", RegexOption.IGNORE_CASE)

    @Volatile private var cachedCookie: String? = null
    @Volatile private var cookieFetchedAtMs: Long = 0L

    private suspend fun ensureCookie(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        val existing = cachedCookie
        if (!forceRefresh && !existing.isNullOrBlank() && now - cookieFetchedAtMs < 20 * 60 * 1000L) {
            return existing
        }
        val response = LinkImporter.get("$BASE_URL/")
        val rawCookies = response.headers.getAll("Set-Cookie").orEmpty()
        val cookieHeader = rawCookies
            .map { it.substringBefore(';').trim() }
            .filter { it.contains('=') }
            .distinct()
            .joinToString("; ")
        if (cookieHeader.isNotBlank()) {
            cachedCookie = cookieHeader
            cookieFetchedAtMs = now
        }
        return cachedCookie.orEmpty()
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hmacSha512Hex(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA512"))
        val bytes = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private suspend fun apiGet(
        path: String,
        id: String? = null,
        extraParams: Map<String, String> = emptyMap(),
    ): JsonObject? {
        repeat(2) { attempt ->
            val cookie = ensureCookie(forceRefresh = attempt > 0)
            val ctime = (System.currentTimeMillis() / 1000L).toString()
            val sigParams = sortedMapOf<String, String>(
                "ctime" to ctime,
                "version" to API_VERSION,
            )
            if (!id.isNullOrBlank()) sigParams["id"] = id
            val hashInput = sigParams.entries.joinToString("") { "${it.key}=${it.value}" }
            val sig = com.mochyy.mochymusic.rust.RustCoreBridge.signZingPath(path, ctime, id)
                ?: hmacSha512Hex(SECRET_KEY, path + sha256Hex(hashInput))

            val allParams = LinkedHashMap<String, String>()
            allParams.putAll(extraParams)
            allParams.putAll(sigParams)
            allParams["sig"] = sig
            allParams["apiKey"] = API_KEY

            val query = allParams.entries.joinToString("&") { (k, v) ->
                "${k.encodeURLParameter()}=${v.encodeURLParameter()}"
            }
            val headers = buildMap {
                if (cookie.isNotBlank()) put("Cookie", cookie)
                put("Referer", "$BASE_URL/")
            }
            val res = LinkImporter.get("$BASE_URL$path?$query", extraHeaders = headers)
            val body = runCatching { res.bodyAsText() }.getOrNull() ?: return@repeat
            val root = runCatching { LinkImporter.json.parseToJsonElement(body).obj() }.getOrNull()
            if (root != null) {
                val err = root.long("err") ?: -1L
                if (err == 0L) return root["data"].obj()
                // Retry once with a fresh cookie if Zing returned a cookie/signature error
                if (attempt == 0) {
                    cachedCookie = null
                } else {
                    return null
                }
            }
        }
        return null
    }

    /** Imports a Zing MP3 playlist, album, single song, or live #zingchart link. */
    suspend fun fetch(url: String): ParsedImport {
        val cleanUrl = url.trim()

        // 1. Live #zingchart Realtime Top 100
        if (CHART_REGEX.containsMatchIn(cleanUrl)) {
            val data = apiGet("/api/v2/page/get/chart-home")
                ?: throw LinkImportException("Không tải được bảng xếp hạng #zingchart lúc này.")
            val items = data.path("RTChart", "items").array().mapNotNull { it.obj()?.toImportedTrack() }
            if (items.isEmpty()) throw LinkImportException("Bảng xếp hạng #zingchart hiện đang trống.")
            val name = "#zingchart Realtime"
            val cover = items.firstOrNull()?.thumbnailUrl
            return ParsedImport(
                likedSongs = emptyList(),
                playlists = mapOf(name to items),
                provider = ImportSource.ZING_MP3,
                playlistCovers = if (cover != null) mapOf(name to cover) else emptyMap(),
                playlistOrigins = mapOf(
                    name to PlaylistOrigin(
                        remoteId = "zing-chart",
                        remoteUrl = "$BASE_URL/zing-chart",
                        author = PlaylistAuthor("Zing MP3"),
                    ),
                ),
            )
        }

        // 2. Single song link
        SONG_REGEX.find(cleanUrl)?.let { m ->
            val songId = m.groupValues[1]
            val data = apiGet("/api/v2/song/get/info", id = songId)
                ?: throw LinkImportException("Không tìm thấy bài hát Zing MP3 này.")
            val track = data.toImportedTrack()
                ?: throw LinkImportException("Dữ liệu bài hát Zing MP3 không hợp lệ.")
            return ParsedImport(
                likedSongs = emptyList(),
                playlists = mapOf(track.title to listOf(track)),
                provider = ImportSource.ZING_MP3,
                playlistCovers = track.thumbnailUrl?.let { mapOf(track.title to it) }.orEmpty(),
                playlistOrigins = mapOf(
                    track.title to PlaylistOrigin(
                        remoteId = songId,
                        remoteUrl = cleanUrl,
                        author = track.artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) },
                    ),
                ),
            )
        }

        // 3. Playlist or Album link
        val playlistId = PLAYLIST_REGEX.find(cleanUrl)?.groupValues?.getOrNull(1)
            ?: ANY_ID_REGEX.find(cleanUrl)?.groupValues?.getOrNull(1)
            ?: throw LinkImportException("Hãy dán link playlist, album, bài hát hoặc #zingchart từ zingmp3.vn.")

        val data = apiGet("/api/v2/page/get/playlist", id = playlistId)
            ?: throw LinkImportException("Không đọc được playlist Zing MP3 (link sai hoặc playlist riêng tư).")

        val title = data.string("title") ?: "Playlist Zing MP3"
        val cover = data.string("thumbnailM") ?: data.string("thumbnail")
        val creatorName = data.string("userName") ?: data.string("artistsNames") ?: "Zing MP3"
        val tracks = data.path("song", "items").array().mapNotNull { it.obj()?.toImportedTrack() }
        if (tracks.isEmpty()) {
            throw LinkImportException("Playlist \"$title\" trên Zing MP3 không có bài hát công khai nào.")
        }

        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(title to tracks),
            provider = ImportSource.ZING_MP3,
            playlistCovers = cover?.let { mapOf(title to it) }.orEmpty(),
            playlistOrigins = mapOf(
                title to PlaylistOrigin(
                    remoteId = playlistId,
                    remoteUrl = cleanUrl,
                    author = PlaylistAuthor(name = creatorName),
                ),
            ),
        )
    }

    /** Searches Zing MP3 live and returns directly playable SongItems (`zmp3:<encodeId>`). */
    suspend fun searchTracks(query: String, limit: Int = 20): List<SongItem> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val data = runCatching {
            apiGet("/api/v2/search/multi", extraParams = mapOf("q" to q))
        }.getOrNull() ?: return emptyList()

        return data["songs"].array().take(limit).mapNotNull { el ->
            val obj = el.obj() ?: return@mapNotNull null
            val encodeId = obj.string("encodeId") ?: return@mapNotNull null
            val title = obj.string("title") ?: return@mapNotNull null
            val artistsNames = obj.string("artistsNames").orEmpty()
            val artistRefs = obj["artists"].array().mapNotNull { a ->
                a.obj()?.string("name")?.let { CatalogArtistRef(name = it, id = null) }
            }.ifEmpty {
                TrackMatcher.splitArtists(artistsNames)
                    .ifEmpty { listOf("Zing MP3") }
                    .map { CatalogArtistRef(name = it, id = null) }
            }
            val thumb = obj.string("thumbnailM") ?: obj.string("thumbnail").orEmpty()
            val durSec = obj.long("duration")?.toInt()?.takeIf { it > 0 }
            SongItem(
                id = "zmp3:$encodeId",
                title = title,
                artists = artistRefs,
                album = null,
                duration = durSec,
                thumbnail = thumb,
            )
        }
    }

    /** Resolves a direct 320 kbps or 128 kbps stream URL for `zmp3:<encodeId>`. */
    suspend fun resolveStreamUrl(mediaId: String): Pair<String, Boolean>? {
        val encodeId = mediaId.removePrefix("zmp3:").trim()
        if (encodeId.isBlank()) return null
        val data = runCatching {
            apiGet("/api/v2/song/get/streaming", id = encodeId)
        }.getOrNull() ?: return null

        val url320 = data.string("320")?.takeIf { it.startsWith("http") }
        val url128 = data.string("128")?.takeIf { it.startsWith("http") }
        val chosen = url320 ?: url128 ?: return null
        val isHls = chosen.contains(".m3u8", ignoreCase = true)
        return chosen to isHls
    }

    private fun JsonObject.toImportedTrack(): ImportedTrack? {
        val encodeId = string("encodeId") ?: return null
        val title = string("title") ?: return null
        val artist = string("artistsNames").orEmpty()
        val albumName = this["album"].obj()?.string("title")
        val durMs = long("duration")?.takeIf { it > 0L }?.times(1000L)
        val thumb = string("thumbnailM") ?: string("thumbnail")
        return ImportedTrack(
            title = title,
            artist = artist,
            album = albumName,
            durationMs = durMs,
            thumbnailUrl = thumb,
            sourceId = "zingmp3:track:$encodeId",
        )
    }
}
