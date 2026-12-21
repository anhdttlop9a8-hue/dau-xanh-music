package com.mochyy.mochymusic.importer

import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Fetches real public Spotify catalog search results via Spotify Web Player anonymous token.
 * Never returns fake/YouTube items under a Spotify label; returns empty if Spotify refuses the request.
 */
internal object SpotifyPublicSearch {
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedExpiryMs: Long = 0L

    private fun anonymousToken(): String? {
        val now = System.currentTimeMillis()
        cachedToken?.takeIf { now < cachedExpiryMs - 30_000L }?.let { return it }
        val req = Request.Builder()
            .url("https://open.spotify.com/get_access_token?reason=transport&productType=web-player")
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val obj = json.parseToJsonElement(res.body.string()).jsonObject
                val tok = obj["accessToken"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
                    ?.takeIf { it.length >= 20 } ?: return@use null
                val exp = obj["accessTokenExpirationTimestampMs"]?.let {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull
                } ?: (now + 15 * 60_000L)
                cachedToken = tok
                cachedExpiryMs = exp
                tok
            }
        }.getOrNull()
    }

    private fun largestImage(arr: JsonArray?): String? =
        arr.orEmpty()
            .mapNotNull { it as? JsonObject }
            .maxByOrNull { (it["width"] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull ?: 0L }
            ?.get("url")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.num(key: String): Long? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull

    suspend fun search(query: String, limit: Int = 20): IntegrationSearchResult = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext IntegrationSearchResult()
        val token = anonymousToken() ?: return@withContext IntegrationSearchResult()
        val enc = URLEncoder.encode(clean, "UTF-8")
        val maxItems = limit.coerceIn(1, 25)
        val req = Request.Builder()
            .url("https://api.spotify.com/v1/search?q=$enc&type=track,album,artist,playlist&limit=$maxItems&market=VN")
            .header("User-Agent", UA)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    if (res.code == 401) {
                        cachedToken = null
                        cachedExpiryMs = 0L
                    }
                    return@use IntegrationSearchResult()
                }
                val root = json.parseToJsonElement(res.body.string()).jsonObject
                val tracks = ((root["tracks"] as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id") ?: return@mapNotNull null
                    val title = obj.str("name") ?: return@mapNotNull null
                    val artists = (obj["artists"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonObject)?.str("name") }
                        .joinToString(", ")
                    val album = obj["album"] as? JsonObject
                    IntegrationTrack(
                        id = id,
                        title = title,
                        artist = artists,
                        album = album?.str("name"),
                        durationMs = obj.num("duration_ms"),
                        isrc = (obj["external_ids"] as? JsonObject)?.str("isrc"),
                        artworkUrl = largestImage(album?.get("images") as? JsonArray),
                        shareUrl = (obj["external_urls"] as? JsonObject)?.str("spotify") ?: "https://open.spotify.com/track/$id",
                    )
                }
                val albums = ((root["albums"] as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id") ?: return@mapNotNull null
                    val name = obj.str("name") ?: return@mapNotNull null
                    val artists = (obj["artists"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonObject)?.str("name") }
                        .joinToString(", ")
                    IntegrationAlbum(
                        id = id,
                        name = name,
                        artist = artists,
                        trackCount = obj.num("total_tracks")?.toInt(),
                        releaseYear = obj.str("release_date")?.take(4)?.takeIf { it.length == 4 },
                        artworkUrl = largestImage(obj["images"] as? JsonArray),
                        shareUrl = (obj["external_urls"] as? JsonObject)?.str("spotify") ?: "https://open.spotify.com/album/$id",
                    )
                }
                val artists = ((root["artists"] as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id") ?: return@mapNotNull null
                    val name = obj.str("name") ?: return@mapNotNull null
                    IntegrationArtist(
                        id = id,
                        name = name,
                        artworkUrl = largestImage(obj["images"] as? JsonArray),
                        shareUrl = (obj["external_urls"] as? JsonObject)?.str("spotify") ?: "https://open.spotify.com/artist/$id",
                    )
                }
                val playlists = ((root["playlists"] as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id") ?: return@mapNotNull null
                    val name = obj.str("name") ?: return@mapNotNull null
                    IntegrationPlaylist(
                        id = id,
                        name = name,
                        ownerName = (obj["owner"] as? JsonObject)?.str("display_name"),
                        artworkUrl = largestImage(obj["images"] as? JsonArray),
                        shareUrl = (obj["external_urls"] as? JsonObject)?.str("spotify") ?: "https://open.spotify.com/playlist/$id",
                    )
                }
                IntegrationSearchResult(tracks = tracks, albums = albums, artists = artists, playlists = playlists)
            }
        }.getOrElse { IntegrationSearchResult() }
    }
}
