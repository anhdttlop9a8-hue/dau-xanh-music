// SoundCloudLink.kt

package com.mochyy.mochymusic.importer

import com.mochyy.mochymusic.module.catalog.CatalogArtistRef
import com.mochyy.mochymusic.module.catalog.SongItem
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
 * SoundCloud's web API v2, searches SoundCloud live for multi-source search, and resolves direct
 * HLS/progressive audio streams (`sc:<trackId>`) so SoundCloud-exclusive remixes & lofi tracks
 * import and play reliably without login.
 */
object SoundCloudLink {

    private const val API = "https://api-v2.soundcloud.com"
    internal val SET_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/sets/([^/?#]+)(?:/(s-[A-Za-z0-9_-]+))?""", RegexOption.IGNORE_CASE)
    internal val LIKES_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/likes/?(?:\?.*)?$""", RegexOption.IGNORE_CASE)
    private val TRACK_REGEX = Regex("""(?:m\.|www\.)?soundcloud\.com/([^/?#]+)/([^/?#]+)(?:/(s-[A-Za-z0-9_-]+))?""", RegexOption.IGNORE_CASE)
    private val STRICT_CLIENT_ID_REGEX = Regex("""client_id\s*:\s*["']([A-Za-z0-9]{24,40})["']""")
    private val BROAD_CLIENT_ID_REGEX = Regex("""(?:client_?id["']?\s*[:=]\s*["']?)([A-Za-z0-9]{24,40})""", RegexOption.IGNORE_CASE)
    private val ASSET_SCRIPT_REGEX = Regex("""https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js""")
    private val RESERVED_SLUGS = setOf("discover", "stream", "search", "you", "upload", "settings", "pages", "terms-of-use", "popular", "charts", "tracks", "sets", "likes", "reposts", "albums", "following", "followers")

    private const val TRACK_BATCH = 25
    private const val MAX_LIKES_PAGES = 40

    private val DOUBLE_PIPE_SPLIT = Regex("""\s*\|\|\s*""")
    private val SINGLE_PIPE_SPLIT = Regex("""\s*\|\s*""")
    private val DASH_SPLIT_REGEX = Regex("""\s+[-–—]\s+""")
    private val SLASH_ARTIST_SPLIT = Regex("""\s+/([^/]{2,48})$""")
    private val ARTIST_HINT_REGEX = Regex("""\b(ft\.?|feat\.?|x|&|prod\.?)\b|,""", RegexOption.IGNORE_CASE)

    @Volatile private var clientId: String? = null

    fun looksLikeTrackUrl(url: String): Boolean {
        val m = TRACK_REGEX.find(url) ?: return false
        val user = m.groupValues[1].lowercase()
        val slug = m.groupValues[2].lowercase()
        return user !in RESERVED_SLUGS && slug !in RESERVED_SLUGS
    }

    suspend fun fetch(url: String): ParsedImport {
        val cleaned = url.trim()
            .replace("https://m.soundcloud.com/", "https://soundcloud.com/")
            .replace("http://m.soundcloud.com/", "https://soundcloud.com/")
            .replace("https://www.soundcloud.com/", "https://soundcloud.com/")

        SET_REGEX.find(cleaned)?.let { return fetchSet(it) }
        LIKES_REGEX.find(cleaned)?.let { return fetchLikes(it.groupValues[1]) }
        TRACK_REGEX.find(cleaned)?.takeIf { looksLikeTrackUrl(cleaned) }?.let { return fetchSingleTrack(it) }

        throw LinkImportException("Hãy dán link playlist, album, likes hoặc bài hát SoundCloud công khai.")
    }

    /** Searches live public SoundCloud tracks for unified multi-source search (`id = "sc:<trackId>"`). */
    suspend fun searchTracks(query: String, limit: Int = 20): List<SongItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")
        val root = runCatching {
            api("$API/search/tracks?q=$encoded&limit=${limit.coerceIn(1, 30)}") as? JsonObject
        }.getOrNull() ?: return emptyList()
        return root["collection"].array().mapNotNull { elem ->
            val obj = elem.obj() ?: return@mapNotNull null
            if (obj.string("policy")?.equals("BLOCK", ignoreCase = true) == true) return@mapNotNull null
            val track = obj.toTrack(album = null) ?: return@mapNotNull null
            val scId = obj.idString("id") ?: return@mapNotNull null
            val artistNames = TrackMatcher.splitArtists(track.artist).ifEmpty {
                listOfNotNull(obj["user"].obj()?.string("username")?.takeIf { it.isNotBlank() })
            }
            SongItem(
                id = "sc:$scId",
                title = track.title,
                artists = artistNames.map { CatalogArtistRef(name = it, id = null) },
                album = null,
                duration = track.durationMs?.let { (it / 1000L).toInt() }?.takeIf { it > 0 },
                thumbnail = track.thumbnailUrl ?: obj["user"].obj()?.string("avatar_url")?.replace("-large.", "-t500x500.").orEmpty(),
            )
        }
    }

    /**
     * Fetches SoundCloud related tracks for auto-queue / radio when listening to a SoundCloud song (`sc:<trackId>`).
     * Uses SoundCloud v2 `/tracks/{id}/related` first, then falls back to artist/title search on SoundCloud,
     * filtering out Bolero/Karaoke junk automatically.
     */
    suspend fun relatedTracks(
        trackId: String,
        title: String? = null,
        artist: String? = null,
        limit: Int = 20,
    ): List<SongItem> {
        val cleanId = trackId.removePrefix("sc:").removePrefix("soundcloud:track:").trim()
        val out = ArrayList<SongItem>(limit)
        val seen = HashSet<String>().apply { if (cleanId.isNotEmpty()) add("sc:$cleanId") }

        fun appendFromArray(arr: List<JsonElement>) {
            for (elem in arr) {
                val obj = elem.obj() ?: continue
                val policy = obj.string("policy")
                if (policy?.equals("BLOCK", ignoreCase = true) == true || policy?.equals("SNIP", ignoreCase = true) == true) continue
                val scId = obj.idString("id") ?: continue
                val fullId = "sc:$scId"
                if (!seen.add(fullId)) continue
                val track = obj.toTrack(album = null) ?: continue
                val artistNames = TrackMatcher.splitArtists(track.artist).ifEmpty {
                    listOfNotNull(obj["user"].obj()?.string("username")?.takeIf { it.isNotBlank() })
                }
                if (com.mochyy.mochymusic.utils.FreshTasteFilter.isUnwantedText(track.title, artistNames.joinToString())) continue
                out += SongItem(
                    id = fullId,
                    title = track.title,
                    artists = artistNames.map { CatalogArtistRef(name = it, id = null) },
                    album = null,
                    duration = track.durationMs?.let { (it / 1000L).toInt() }?.takeIf { it > 0 },
                    thumbnail = track.thumbnailUrl ?: obj["user"].obj()?.string("avatar_url")?.replace("-large.", "-t500x500.").orEmpty(),
                )
                if (out.size >= limit) return
            }
        }

        if (cleanId.isNotEmpty()) {
            val relatedObj = runCatching {
                api("$API/tracks/$cleanId/related?limit=${limit.coerceIn(5, 30)}") as? JsonObject
            }.getOrNull()
            if (relatedObj != null) {
                appendFromArray(relatedObj["collection"].array())
            }
        }

        if (out.size < 6) {
            val cleanTitle = title.orEmpty()
                .replace(Regex("""\([^)]*\)|\[[^\]]*]|\|.*$"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val cleanArtist = artist?.trim().orEmpty()
            val shortTitle = cleanTitle.split(" ").take(3).joinToString(" ").trim()
            val queries = listOfNotNull(
                cleanArtist.takeIf { it.length >= 2 },
                cleanTitle.takeIf { it.length >= 2 },
                shortTitle.takeIf { it.length >= 2 && it != cleanTitle },
            ).distinct()
            for (query in queries) {
                if (out.size >= limit) break
                val fallback = searchTracks(query, limit = limit)
                for (song in fallback) {
                    if (seen.add(song.id) && !com.mochyy.mochymusic.utils.FreshTasteFilter.isUnwantedText(song.title, song.artists.joinToString { it.name })) {
                        out += song
                        if (out.size >= limit) break
                    }
                }
            }
        }
        return out
    }

    /**
     * Resolves a SoundCloud track ID into a directly playable audio stream URL (`url to isHls`).
     * Prefers progressive MP3/AAC when present, falling back to SoundCloud's standard HLS AAC/MP3 stream.
     */
    suspend fun resolveStreamUrl(trackId: String): Pair<String, Boolean>? {
        val cleanId = trackId.removePrefix("sc:").removePrefix("soundcloud:track:").trim()
        if (cleanId.isEmpty()) return null
        val obj = runCatching { api("$API/tracks/$cleanId") as? JsonObject }.getOrNull() ?: return null
        val transcodings = obj["media"].obj()?.get("transcodings").array().mapNotNull { it.obj() }
        if (transcodings.isEmpty()) return null

        val ordered = transcodings.sortedBy { t ->
            val proto = t["format"].obj()?.string("protocol").orEmpty()
            val mime = t["format"].obj()?.string("mime_type").orEmpty()
            val snipped = (t["snipped"] as? JsonPrimitive)?.booleanOrNull == true
            val baseRank = when {
                proto == "progressive" -> 0
                proto == "hls" && "mp4" in mime -> 1
                proto == "hls" && "mpeg" in mime -> 2
                proto == "hls" -> 3
                else -> 4
            }
            if (snipped) baseRank + 10 else baseRank
        }

        val trackAuth = obj.string("track_authorization")
        for (t in ordered) {
            val transcodingUrl = t.string("url") ?: continue
            val isHls = t["format"].obj()?.string("protocol") == "hls"
            val fullReq = buildString {
                append(transcodingUrl)
                if (!trackAuth.isNullOrBlank()) {
                    append(if ('?' in transcodingUrl) '&' else '?')
                    append("track_authorization=")
                    append(URLEncoder.encode(trackAuth, "UTF-8"))
                }
            }
            val resolved = runCatching { api(fullReq) as? JsonObject }.getOrNull()
            val streamUrl = resolved?.string("url")?.takeIf { it.startsWith("http") }
            if (streamUrl != null) return streamUrl to isHls
        }
        return null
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
            if (missing.size > TRACK_BATCH) delay(100L)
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
        if (ids.size == 1) return
        val mid = (ids.size + 1) / 2
        hydrateBatch(ids.subList(0, mid), out)
        hydrateBatch(ids.subList(mid, ids.size), out)
    }

    /**
     * Parses SoundCloud titles accurately for Vietnamese & international formats:
     * - Handles `Title || Artist`, `Title - Artist | Remix`, `Artist - Title`, and `Title /Artist`.
     * - Never blindly reverses `Title - Artist` into swapped garbage; uses publisher_metadata and
     *   artist hints, and TrackMatcher additionally tests both orientations symmetrically.
     */
    private fun JsonObject.toTrack(album: String?): ImportedTrack? {
        val rawTitle = string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val metaArtist = this["publisher_metadata"].obj()?.string("artist")?.trim()?.takeIf { it.isNotEmpty() }
        val uploader = this["user"].obj()?.string("username")?.trim().orEmpty()

        val (title, artist) = if (metaArtist != null) {
            rawTitle to metaArtist
        } else {
            parseTitleAndArtist(rawTitle, uploader)
        }
        val thumb = (string("artwork_url") ?: this["user"].obj()?.string("avatar_url"))
            ?.replace("-large.", "-t500x500.")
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

    private fun parseTitleAndArtist(rawTitle: String, uploader: String): Pair<String, String> {
        // 1. "Title || Artist" (very common on Vietnamese SoundCloud uploads)
        val doublePipe = DOUBLE_PIPE_SPLIT.split(rawTitle, limit = 2)
        if (doublePipe.size == 2 && doublePipe[0].isNotBlank() && doublePipe[1].length in 2..60) {
            return doublePipe[0].trim() to doublePipe[1].trim()
        }

        // Strip trailing "| Channel / Remix label" ONLY when there is a dash split before it, or keep remix note clean
        val pipeParts = SINGLE_PIPE_SPLIT.split(rawTitle, limit = 2)
        val primaryChunk = pipeParts[0].trim()
        val tailPipe = pipeParts.getOrNull(1)?.trim().orEmpty()

        // 2. "Title /Artist"
        SLASH_ARTIST_SPLIT.find(primaryChunk)?.let { m ->
            val left = primaryChunk.substring(0, m.range.first).trim()
            val right = m.groupValues[1].trim()
            if (left.length >= 2 && right.length >= 2) {
                return left to right
            }
        }

        // 3. "A - B": determine whether A or B is the artist (Vietnamese tracks are predominantly "Title - Artist")
        val dashParts = DASH_SPLIT_REGEX.split(primaryChunk, limit = 2)
        if (dashParts.size == 2) {
            val left = dashParts[0].trim()
            val right = dashParts[1].trim()
            if (left.length in 2..80 && right.length in 2..80) {
                val leftLooksArtist = ARTIST_HINT_REGEX.containsMatchIn(left) ||
                    (uploader.length >= 3 && left.contains(uploader, ignoreCase = true))
                val rightLooksArtist = ARTIST_HINT_REGEX.containsMatchIn(right) ||
                    (uploader.length >= 3 && right.contains(uploader, ignoreCase = true))
                return when {
                    leftLooksArtist && !rightLooksArtist -> right to left
                    rightLooksArtist && !leftLooksArtist -> left to right
                    // Default: preserve left as title, right as artist (Vietnamese SC standard); TrackMatcher also tries swapped!
                    else -> left to right
                }
            }
        }

        val fallbackArtist = uploader.ifBlank { tailPipe }
        return primaryChunk.ifEmpty { rawTitle } to fallbackArtist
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
        (STRICT_CLIENT_ID_REGEX.find(home) ?: BROAD_CLIENT_ID_REGEX.find(home))?.groupValues?.get(1)?.let {
            clientId = it
            return it
        }
        val scripts = ASSET_SCRIPT_REGEX.findAll(home).map { it.value }.distinct().toList().takeLast(12)
        for (scriptUrl in scripts.asReversed()) {
            val js = runCatching { LinkImporter.getOk(scriptUrl, "SoundCloud") }.getOrNull() ?: continue
            (STRICT_CLIENT_ID_REGEX.find(js) ?: BROAD_CLIENT_ID_REGEX.find(js))?.groupValues?.get(1)?.let {
                clientId = it
                return it
            }
        }
        throw LinkImportException("SoundCloud vừa đổi cấu trúc trang nên tạm thời chưa lấy được mã truy cập.")
    }
}
