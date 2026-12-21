package com.mochyy.mochymusic.playback.queues

import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.importer.SoundCloudLink
import com.mochyy.mochymusic.importer.ZingMp3Link
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.utils.FreshTasteFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Radio queue for direct-source tracks (`sc:<trackId>` / `zmp3:<trackId>`).
 * Starts playback immediately with the tapped track and fetches native SoundCloud/Zing
 * related tracks via [nextPage] regardless of `InfiniteQueueKey` or `AppRoutes.queueSources()`
 * ordering — matching how `YouTubeQueue.radio(...)` behaves for YouTube Music songs.
 */
class DirectSourceRadioQueue(
    private val song: SongItem,
) : Queue {
    private var fetchedRelated = false

    override val preloadItem: MediaMetadata? = null
    override val firstSongId: String? get() = song.id
    override val isSongRadio: Boolean = true

    override suspend fun getInitialStatus(): Queue.Status =
        Queue.Status(
            title = song.title,
            items = listOf(song.toMediaItem()),
            mediaItemIndex = 0,
        )

    override fun hasNextPage(): Boolean = !fetchedRelated

    override suspend fun nextPage(): List<MediaItem> = withContext(Dispatchers.IO) {
        if (fetchedRelated) return@withContext emptyList()
        fetchedRelated = true

        val artistName = song.artists.firstOrNull()?.name
        val primary = when {
            song.id.startsWith("sc:") -> runCatching {
                SoundCloudLink.relatedTracks(
                    trackId = song.id,
                    title = song.title,
                    artist = artistName,
                    limit = 20,
                )
            }.getOrDefault(emptyList())

            song.id.startsWith("zmp3:") -> {
                val query = artistName?.takeIf { it.isNotBlank() } ?: song.title
                runCatching {
                    ZingMp3Link.searchTracks(query, limit = 18)
                        .filterNot { it.id == song.id }
                        .filterNot {
                            FreshTasteFilter.isUnwantedText(
                                it.title,
                                it.artists.joinToString { a -> a.name },
                            )
                        }
                }.getOrDefault(emptyList())
            }

            else -> emptyList()
        }
        if (primary.isNotEmpty()) {
            return@withContext primary.distinctBy { it.id }.map { it.toMediaItem() }
        }

        val fallbackQuery = listOfNotNull(song.title, artistName)
            .joinToString(" ")
            .trim()
        if (fallbackQuery.isNotBlank()) {
            val ytFallback = runCatching {
                CatalogBackend.search(fallbackQuery, SearchFilter.FILTER_SONG)
                    .getOrNull()?.items.orEmpty()
                    .filterIsInstance<SongItem>()
                    .filterNot {
                        FreshTasteFilter.isUnwantedText(
                            it.title,
                            it.artists.joinToString { a -> a.name },
                        )
                    }
                    .distinctBy { it.id }
            }.getOrDefault(emptyList())
            if (ytFallback.isNotEmpty()) {
                return@withContext ytFallback.map { it.toMediaItem() }
            }
        }
        emptyList()
    }
}
