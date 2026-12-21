// OnlineSearchViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.SoundCloudLink
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.importer.ZingMp3Link
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.models.ItemsPage
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.filterYoutubeShorts
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.modules.graph.AppRoutes
import com.mochyy.mochymusic.modules.graph.SlotItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    // navigation already decoded it, decoding again turned a typed + into a space
    val query = savedStateHandle.get<String>("query").orEmpty()
    val filter = MutableStateFlow<com.mochyy.mochymusic.module.catalog.SearchFilter?>(null)
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
    var summaryFailed by mutableStateOf(false)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
    val failedFilters = mutableStateMapOf<String, Boolean>()

    /** non-null when an installed service module (Spotify, Apple Music, etc.) is replacing Mochy Search */
    var activeServiceId by mutableStateOf<String?>(null)
        private set
    var activeServiceName by mutableStateOf<String?>(null)
        private set
    var serviceResult by mutableStateOf<IntegrationSearchResult?>(null)
        private set
    var serviceSearching by mutableStateOf(false)
        private set
    var serviceBusyTrackKey by mutableStateOf<String?>(null)
        private set

    /** every source search can switch between: prioritized Spotify -> YouTube Music -> SoundCloud -> Zing MP3 */
    val sources: List<Pair<String, String>> = buildList {
        add(SOURCE_ALL to "Tất cả")
        add(ServiceIds.SPOTIFY to "Spotify")
        add(SlotItems.Catalog to "YouTube Music")
        add(SOURCE_SOUNDCLOUD to "SoundCloud")
        add(SOURCE_ZINGMP3 to "Zing MP3")
        AppRoutes.searchSources().forEach { id ->
            if (none { it.first == id }) add(id to sourceName(id))
        }
    }

    var selectedSource by mutableStateOf(SOURCE_ALL)
        private set

    var soundCloudResults by mutableStateOf<List<SongItem>>(emptyList())
        private set
    var soundCloudSearching by mutableStateOf(false)
        private set

    var zingResults by mutableStateOf<List<SongItem>>(emptyList())
        private set
    var zingSearching by mutableStateOf(false)
        private set

    var spotifyConnected by mutableStateOf(false)
        private set
    var spotifyQuickTracks by mutableStateOf<List<IntegrationTrack>>(emptyList())
        private set

    private var searchJob: Job? = null
    private var auxSearchJob: Job? = null

    init {
        start(selectedSource)
    }

    /** runs the same search on another source from the stack, the chips above the results */
    fun selectSource(id: String) {
        if (id == selectedSource) return
        selectedSource = id
        serviceResult = null
        start(id)
    }

    private fun sourceName(id: String): String = when (id) {
        SOURCE_ALL -> "Tất cả"
        SOURCE_SOUNDCLOUD -> "SoundCloud"
        SOURCE_ZINGMP3 -> "Zing MP3"
        ServiceIds.SPOTIFY -> "Spotify"
        else -> if (AppRoutes.isService(id)) ServiceIntegrationBackend.module(id)?.info?.name ?: id
        else CatalogBackend.activeProviderName.value ?: "YouTube Music"
    }

    private fun launchAuxSourcesIfNeeded() {
        if (auxSearchJob != null) return
        auxSearchJob = viewModelScope.launch {
            launch(Dispatchers.IO) {
                val spMod = ServiceIntegrationBackend.module(ServiceIds.SPOTIFY)
                val spSignedIn = spMod != null && ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)
                val res = if (spSignedIn && spMod != null) {
                    runCatching { spMod.search(query, limit = 8) }.getOrNull()?.takeIf { it.tracks.isNotEmpty() }
                        ?: com.mochyy.mochymusic.importer.SpotifyPublicSearch.search(query, limit = 8)
                } else {
                    com.mochyy.mochymusic.importer.SpotifyPublicSearch.search(query, limit = 8)
                }
                withContext(Dispatchers.Main) {
                    spotifyConnected = spSignedIn || res.tracks.isNotEmpty()
                    if (res.tracks.isNotEmpty()) {
                        spotifyQuickTracks = res.tracks.take(6)
                    }
                }
            }
            launch(Dispatchers.IO) {
                withContext(Dispatchers.Main) { soundCloudSearching = true }
                val tracks = runCatching { SoundCloudLink.searchTracks(query, limit = 20) }.getOrDefault(emptyList())
                withContext(Dispatchers.Main) {
                    soundCloudResults = tracks
                    soundCloudSearching = false
                }
            }
            launch(Dispatchers.IO) {
                withContext(Dispatchers.Main) { zingSearching = true }
                val tracks = runCatching { ZingMp3Link.searchTracks(query, limit = 20) }.getOrDefault(emptyList())
                withContext(Dispatchers.Main) {
                    zingResults = tracks
                    zingSearching = false
                }
            }
        }
    }

    private fun start(source: String) {
        searchJob?.cancel()
        launchAuxSourcesIfNeeded()
        searchJob = viewModelScope.launch {
            if (source == SOURCE_SOUNDCLOUD || source == SOURCE_ZINGMP3) {
                activeServiceId = null
                activeServiceName = null
                return@launch
            }
            val activeMod = if (source != SOURCE_ALL && source != SlotItems.Catalog) {
                ServiceIntegrationBackend.module(source)
            } else null
            if (source == ServiceIds.SPOTIFY) {
                activeServiceId = ServiceIds.SPOTIFY
                activeServiceName = "Spotify"
                serviceSearching = true
                val res = withContext(Dispatchers.IO) {
                    val modRes = if (activeMod != null && ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)) {
                        runCatching { activeMod.search(query, limit = 25) }.getOrNull()
                    } else null
                    if (modRes != null && (modRes.tracks.isNotEmpty() || modRes.albums.isNotEmpty() || modRes.artists.isNotEmpty() || modRes.playlists.isNotEmpty())) {
                        modRes
                    } else {
                        com.mochyy.mochymusic.importer.SpotifyPublicSearch.search(query, limit = 25)
                    }
                }
                val hasAny = res.tracks.isNotEmpty() || res.albums.isNotEmpty() || res.artists.isNotEmpty() || res.playlists.isNotEmpty()
                spotifyConnected = hasAny || ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)
                serviceResult = res
                serviceSearching = false
                return@launch
            }
            if (activeMod != null) {
                activeServiceId = activeMod.serviceId
                activeServiceName = activeMod.info.name
                serviceSearching = true
                val res = withContext(Dispatchers.IO) {
                    runCatching { activeMod.search(query, limit = 25) }.getOrElse { IntegrationSearchResult() }
                }
                serviceResult = res
                serviceSearching = false
                return@launch
            }
            activeServiceId = null
            activeServiceName = null

            filter.collect { activeFilter ->
                loadFilter(activeFilter)
            }
        }
    }

    fun playDirectSourceTrack(song: SongItem, playerConnection: PlayerConnection) {
        playerConnection.playQueue(
            ListQueue(
                title = song.title,
                items = listOf(song.toMediaItem()),
            ),
        )
    }

    fun playSpotifyQuickTrack(track: IntegrationTrack, playerConnection: PlayerConnection) {
        val key = trackKey(track)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), ImportSource.SPOTIFY) else null
                val songItem = try {
                    ServiceHomeProvider.toPlayableSongItem(track, ServiceIds.SPOTIFY, matcher)
                } finally {
                    matcher?.flush()
                }
                withContext(Dispatchers.Main) {
                    if (CatalogBackend.isAvailable.value && !songItem.id.startsWith("svc:")) {
                        playerConnection.playQueue(YouTubeQueue.radio(songItem.toMediaMetadata()))
                    } else {
                        playerConnection.playQueue(
                            ListQueue(title = track.title, items = listOf(songItem.toMediaItem())),
                        )
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    companion object {
        const val SOURCE_ALL = "dauxanh_all"
        const val SOURCE_SOUNDCLOUD = "dauxanh_soundcloud"
        const val SOURCE_ZINGMP3 = "dauxanh_zingmp3"
    }

    fun retry() {
        if (activeServiceId != null) return
        val activeFilter = filter.value
        if (activeFilter == null) {
            summaryFailed = false
        } else {
            failedFilters[activeFilter.value] = false
        }
        viewModelScope.launch {
            loadFilter(activeFilter)
        }
    }

    private suspend fun loadFilter(activeFilter: com.mochyy.mochymusic.module.catalog.SearchFilter?) {
        if (activeFilter == null) {
            if (summaryPage != null || summaryFailed) return
            CatalogBackend
                .searchSummary(query)
                .onSuccess {
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    summaryFailed = false
                    summaryPage =
                        it.filterExplicit(
                            hideExplicit,
                        ).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts).withoutRepeats()
                }.onFailure {
                    summaryFailed = true
                    reportException(it)
                }
        } else {
            val key = activeFilter.value
            if (viewStateMap[key] != null || failedFilters[key] == true) return
            CatalogBackend
                .search(query, activeFilter)
                .onSuccess { result ->
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    failedFilters[key] = false
                    viewStateMap[key] =
                        ItemsPage(
                            result.items
                                .distinctBy { it.id }
                                .filterExplicit(
                                    hideExplicit,
                                )
                                .filterVideoSongs(hideVideoSongs)
                                .filterYoutubeShorts(hideYoutubeShorts),
                            result.continuation,
                        )
                }.onFailure {
                    failedFilters[key] = true
                    reportException(it)
                }
        }
    }

    // youtube sometimes lists the same song twice in one section, and two rows with one key closed the app
    private fun SearchSummaryPage.withoutRepeats() =
        copy(summaries = summaries.map { section -> section.copy(items = section.items.distinctBy { it.id }) })

    fun loadMore() {
        if (activeServiceId != null) return
        val filter = filter.value?.value
        viewModelScope.launch {
            if (filter == null) return@launch
            val viewState = viewStateMap[filter] ?: return@launch
            val continuation = viewState.continuation
            if (continuation != null) {
                val searchResult =
                    CatalogBackend.searchContinuation(continuation).getOrNull() ?: return@launch
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                val newItems = searchResult.items
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filter] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            }
        }
    }

    fun playServiceTrack(track: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val importSource = importSourceOf(serviceId)
        val key = trackKey(track)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val songItem = try {
                    ServiceHomeProvider.toPlayableSongItem(track, serviceId, matcher)
                } finally {
                    matcher?.flush()
                }
                withContext(Dispatchers.Main) {
                    if (CatalogBackend.isAvailable.value && !songItem.id.startsWith("svc:")) {
                        playerConnection.playQueue(YouTubeQueue.radio(songItem.toMediaMetadata()))
                    } else {
                        playerConnection.playQueue(
                            ListQueue(title = track.title, items = listOf(songItem.toMediaItem())),
                        )
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startServiceRadio(seed: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = trackKey(seed)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedTracks = listOfNotNull(seed.id),
                    limit = 16,
                )
                val candidates = (listOf(seed) + recs).distinctBy { it.id ?: "${it.title}|${it.artist}" }
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        candidates.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${seed.title} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started $serviceName Radio (${items.size} tracks)", thumbnail = seed.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startArtistRadio(artist: IntegrationArtist, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = "artist:${artist.id}"
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedArtists = listOf(artist.id),
                    limit = 16,
                )
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        recs.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${artist.name} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started ${artist.name} Radio ($serviceName)", thumbnail = artist.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun trackKey(track: IntegrationTrack): String = "${track.id ?: track.title}|${track.artist}"

    private fun importSourceOf(serviceId: String): ImportSource = when (serviceId) {
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        ServiceIds.NAVIDROME -> ImportSource.NAVIDROME
        else -> ImportSource.OTHER
    }
}
