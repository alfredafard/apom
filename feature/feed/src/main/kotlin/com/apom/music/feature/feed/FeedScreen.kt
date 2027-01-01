package com.apom.music.feature.feed

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apom.music.core.common.NetworkMonitor
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.designsystem.ApomWavyLoader
import com.apom.music.core.designsystem.DownloadOptionsSheet
import com.apom.music.core.designsystem.EmptyStatePanel
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.LocalSharedArtworkFlight
import com.apom.music.core.designsystem.MoodFilterBar
import com.apom.music.core.designsystem.OfflineStatusBanner
import com.apom.music.core.designsystem.PlaylistCollageArtwork
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.designsystem.trackArtworkBounds
import com.apom.music.core.downloader.DownloadEngine
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.local.MediaStoreScanner
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.FeedSection
import com.apom.music.core.model.GenreTag
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.MoodTag
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.Track
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FeedUiState(
    val sections: List<FeedSection> = emptyList(),
    val featuredPlaylists: List<Playlist> = emptyList(),
    val newReleases: List<Track> = emptyList(),
    val filteredTracks: List<Track> = emptyList(),
    val filteredPlaylists: List<Playlist> = emptyList(),
    val filterSubtitle: String? = null,
    val isFilterLoading: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val selectedMood: MoodTag? = null,
    val selectedGenre: GenreTag? = null,
    val isOnline: Boolean = true,
    val favoriteGenres: Set<GenreTag> = emptySet(),
    val useLocalInFeed: Boolean = true,
    val smartRecommendations: Boolean = true,
)

@HiltViewModel
class FeedViewModel @Inject constructor(
    private val deezerCatalogClient: DeezerCatalogClient,
    private val apomRepository: ApomRepository,
    private val localScanner: MediaStoreScanner,
    private val playbackController: PlaybackController,
    private val downloadEngine: DownloadEngine,
    private val preferences: ApomPreferences,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {
    private val _state = MutableStateFlow(
        FeedUiState(isOnline = networkMonitor.isOnline.value, isLoading = networkMonitor.isOnline.value),
    )
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    val playbackState = playbackController.state

    val listenAgain: StateFlow<List<Track>> = apomRepository.observeRecentlyPlayedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistArtworks: StateFlow<Map<String, List<String>>> = apomRepository.observePlaylistArtworks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val hiddenIds = MutableStateFlow<Set<String>>(emptySet())
    val dislikedIds = MutableStateFlow<Set<String>>(emptySet())
    val blockedArtists = MutableStateFlow<Set<String>>(emptySet())

    private var refreshJob: Job? = null
    private var filterJob: Job? = null
    private var initialBootDone = false

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collect { prefs ->
                hiddenIds.value = prefs.hiddenTrackIds
                blockedArtists.value = prefs.blockedArtists
                _state.update {
                    it.copy(
                        favoriteGenres = prefs.favoriteGenres,
                        useLocalInFeed = prefs.useLocalInFeed,
                        smartRecommendations = prefs.smartRecommendations,
                    )
                }
            }
        }
        viewModelScope.launch {
            apomRepository.observeDislikedIds().collect { ids ->
                dislikedIds.value = ids
            }
        }
        viewModelScope.launch {
            preferences.settingsFlow
                .map { listOf(it.favoriteGenres, it.useLocalInFeed, it.smartRecommendations, it.blockedArtists, it.followedArtists, it.localOnlyMode) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (initialBootDone) refresh()
                }
        }
        viewModelScope.launch {
            networkMonitor.isOnlineFlow.collect { online ->
                _state.update { it.copy(isOnline = online) }
                if (online && initialBootDone && _state.value.sections.isEmpty() && !_state.value.isLoading && !preferences.currentSettings().localOnlyMode) {
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            apomRepository.observeFeedCache().collect { cached ->
                val personalOnly = cached.filter { (section, _) ->
                    isPersonalizedSection(section)
                }
                if (_state.value.sections.isEmpty() && personalOnly.isNotEmpty()) {
                    val grouped = personalOnly.groupBy({ it.first }, { it.second })
                        .entries.mapIndexed { i, e -> FeedSection("cache_$i", e.key, e.value) }
                    _state.update { it.copy(sections = grouped) }
                }
            }
        }
        // Auto-load on launch AFTER first emissions are ready (fixes "No feed yet" on open).
        viewModelScope.launch {
            runCatching {
                preferences.currentSettings()
                apomRepository.observeRecentlyPlayedTracks().first()
                apomRepository.observeLikedTracks().first()
                apomRepository.observeDislikedIds().first()
            }
            initialBootDone = true
            refresh()
        }
    }

    private fun isPersonalizedSection(title: String): Boolean =
        title.startsWith("Because you searched") ||
            title.startsWith("More like") ||
            title.startsWith("From your local taste") ||
            title.startsWith("Your ")

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (preferences.currentSettings().localOnlyMode) {
                _state.update { it.copy(isLoading = false) }
                return@launch
            }
            if (!networkMonitor.isOnline.value) {
                _state.update { it.copy(isLoading = false, isOnline = false) }
                return@launch
            }
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val prefs = preferences.currentSettings()
            val recentTracks = apomRepository.observeRecentlyPlayedTracks().first()
            val likedTracks = apomRepository.observeLikedTracks().first()
            val disliked = apomRepository.observeDislikedIds().first()

            val recentArtists = recentTracks.map { it.artist }
                .filter { it.isNotBlank() && !it.equals("Unknown Artist", true) }
            val likedArtists = buildList {
                // Followed artists ALWAYS get top priority in Feed
                addAll(prefs.followedArtists)
                if (prefs.smartRecommendations) {
                    addAll(likedTracks.map { it.artist }.filter { it.isNotBlank() && !it.equals("Unknown Artist", true) })
                }
            }.distinctBy { it.lowercase() }

            val localArtists = if (prefs.useLocalInFeed) {
                runCatching {
                    localScanner.scanOnce()
                        .map { it.artist.trim() }
                        .filter { it.length >= 2 && !it.equals("Unknown Artist", true) && !it.equals("<unknown>", true) }
                        .groupingBy { it }
                        .eachCount()
                        .entries
                        .sortedByDescending { it.value }
                        .map { it.key }
                }.getOrDefault(emptyList())
            } else emptyList()

            val genreSeeds = prefs.favoriteGenres.map { it.label to it.query }

            val excludedIds = if (prefs.smartRecommendations) {
                prefs.hiddenTrackIds + disliked
            } else {
                prefs.hiddenTrackIds
            }

            // Exclude explicitly blocked artists + (if smartRecs ON) artists with >= 2 disliked tracks.
            val manualBlockedArtists = prefs.blockedArtists.map { it.lowercase() }.toSet()
            val excludedArtists = buildSet {
                addAll(manualBlockedArtists)
                if (prefs.smartRecommendations && disliked.isNotEmpty()) {
                    val counts = mutableMapOf<String, Int>()
                    disliked.take(60).forEach { id ->
                        val tr = apomRepository.getTrackById(id)
                        val a = tr?.artist?.trim().orEmpty()
                        if (a.length >= 2 && !a.equals("Unknown Artist", true)) {
                            val key = a.lowercase()
                            counts[key] = (counts[key] ?: 0) + 1
                        }
                    }
                    addAll(counts.filterValues { it >= 2 }.keys)
                }
            }

            val hasPersonalSeeds = prefs.recentSearches.isNotEmpty() ||
                recentArtists.isNotEmpty() ||
                likedArtists.isNotEmpty() ||
                localArtists.isNotEmpty() ||
                genreSeeds.isNotEmpty()

            if (!hasPersonalSeeds) {
                apomRepository.clearFeedCache()
                _state.update {
                    it.copy(
                        sections = emptyList(),
                        featuredPlaylists = emptyList(),
                        newReleases = emptyList(),
                        isLoading = false,
                        errorMessage = null,
                    )
                }
                return@launch
            }

            deezerCatalogClient.getPersonalizedFeed(
                recentSearches = prefs.recentSearches,
                recentArtists = recentArtists,
                likedArtists = likedArtists,
                localArtists = localArtists,
                favoriteGenres = genreSeeds,
                excludedTrackIds = excludedIds,
                excludedArtists = excludedArtists,
            )
                .onSuccess { (sections, playlists) ->
                    apomRepository.clearFeedCache()
                    sections.forEach { apomRepository.cacheFeedSection(it.title, it.items) }
                    _state.update {
                        it.copy(
                            sections = sections,
                            featuredPlaylists = playlists,
                            newReleases = emptyList(),
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Could not load your mixes.")
                    }
                }
        }
    }

    fun toggleFavoriteGenre(genre: GenreTag) {
        viewModelScope.launch {
            val current = _state.value.favoriteGenres
            val next = if (genre in current) current - genre else current + genre
            preferences.setFavoriteGenres(next)
        }
    }

    fun setUseLocalInFeed(enabled: Boolean) {
        viewModelScope.launch { preferences.setUseLocalInFeed(enabled) }
    }

    fun setSmartRecommendations(enabled: Boolean) {
        viewModelScope.launch { preferences.setSmartRecommendations(enabled) }
    }

    fun selectMood(mood: MoodTag?) {
        filterJob?.cancel()
        _state.update { it.copy(selectedMood = mood, selectedGenre = null, filterSubtitle = null) }
        if (mood == null) {
            _state.update {
                it.copy(
                    filteredTracks = emptyList(),
                    filteredPlaylists = emptyList(),
                    filterSubtitle = null,
                    isFilterLoading = false,
                )
            }
            return
        }
        fetchPersonalizedMood(mood)
    }

    fun selectGenre(genre: GenreTag?) {
        filterJob?.cancel()
        _state.update { it.copy(selectedGenre = genre, selectedMood = null, filterSubtitle = null) }
        if (genre == null) {
            _state.update {
                it.copy(
                    filteredTracks = emptyList(),
                    filteredPlaylists = emptyList(),
                    filterSubtitle = null,
                    isFilterLoading = false,
                )
            }
            return
        }
        fetchFiltered(genre.query, label = genre.label)
    }

    private fun fetchPersonalizedMood(mood: MoodTag) {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            _state.update { it.copy(isFilterLoading = true) }
            val prefs = preferences.currentSettings()
            val recentTracks = apomRepository.observeRecentlyPlayedTracks().first()
            val likedTracks = apomRepository.observeLikedTracks().first()
            val disliked = apomRepository.observeDislikedIds().first()

            val likedArtists = if (prefs.smartRecommendations) {
                likedTracks.map { it.artist }.filter { it.isNotBlank() && !it.equals("Unknown Artist", true) }
            } else emptyList()
            val recentArtists = recentTracks.map { it.artist }
                .filter { it.isNotBlank() && !it.equals("Unknown Artist", true) }
            val localArtists = if (prefs.useLocalInFeed) {
                runCatching {
                    localScanner.scanOnce()
                        .map { it.artist.trim() }
                        .filter { it.length >= 2 && !it.equals("Unknown Artist", true) && !it.equals("<unknown>", true) }
                        .groupingBy { it }
                        .eachCount()
                        .entries
                        .sortedByDescending { it.value }
                        .map { it.key }
                }.getOrDefault(emptyList())
            } else emptyList()
            val genreLabels = prefs.favoriteGenres.map { it.label }

            val excludedIds = if (prefs.smartRecommendations) prefs.hiddenTrackIds + disliked else prefs.hiddenTrackIds
            val excludedArtists = buildSet {
                addAll(prefs.blockedArtists.map { it.lowercase() })
                if (prefs.smartRecommendations && disliked.isNotEmpty()) {
                    val counts = mutableMapOf<String, Int>()
                    disliked.take(60).forEach { id ->
                        val a = apomRepository.getTrackById(id)?.artist?.trim().orEmpty()
                        if (a.length >= 2 && !a.equals("Unknown Artist", true)) {
                            val key = a.lowercase()
                            counts[key] = (counts[key] ?: 0) + 1
                        }
                    }
                    addAll(counts.filterValues { it >= 2 }.keys)
                }
            }

            // Prioritize: followed artists -> liked artists -> favorite genres -> recent searches -> played artists -> local artists
            val tasteAnchors = (prefs.followedArtists.toList() + likedArtists + genreLabels + prefs.recentSearches + recentArtists + localArtists)
                .map { it.trim() }
                .filter { it.length >= 2 && excludedArtists.none { ex -> it.equals(ex, true) } }
                .distinctBy { it.lowercase() }

            val subtitle = if (tasteAnchors.isNotEmpty()) {
                "Tuned to ${tasteAnchors.take(2).joinToString(" & ")}"
            } else {
                "Based on ${mood.label.lowercase()} picks"
            }

            val (tracks, playlists) = deezerCatalogClient.getPersonalizedMoodResults(
                moodLabel = mood.label,
                fallbackQuery = mood.searchQuery,
                tasteAnchors = tasteAnchors,
                excludedTrackIds = excludedIds,
                excludedArtists = excludedArtists,
            ).getOrDefault(emptyList<Track>() to emptyList())

            _state.update {
                it.copy(
                    filteredTracks = tracks,
                    filteredPlaylists = playlists,
                    filterSubtitle = subtitle,
                    isFilterLoading = false,
                )
            }
        }
    }

    private fun fetchFiltered(query: String, label: String) {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            _state.update { it.copy(isFilterLoading = true) }
            val prefs = preferences.currentSettings()
            val blocked = if (prefs.smartRecommendations) {
                prefs.hiddenTrackIds + dislikedIds.value
            } else prefs.hiddenTrackIds
            val tr = deezerCatalogClient.searchTracks(query).getOrDefault(emptyList())
                .filterNot { it.id in blocked }
            val pl = deezerCatalogClient.searchPlaylists(query, limit = 8).getOrDefault(emptyList())
            _state.update {
                it.copy(
                    filteredTracks = tr,
                    filteredPlaylists = pl,
                    filterSubtitle = "Genre: $label",
                    isFilterLoading = false,
                )
            }
        }
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track)) =
        playbackController.playTrack(track, queue = queue, autoBuildRadio = queue.size == 1)

    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun likeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.LIKED) }
    fun dislikeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.DISLIKED) }
    fun downloadTrack(track: Track, format: DownloadFormat) = viewModelScope.launch {
        downloadEngine.enqueueDownload(track, formatOverride = format)
    }
    fun notInterested(track: Track) = viewModelScope.launch { preferences.markTrackNotInterested(track.id) }
    fun blockArtist(artistName: String) = viewModelScope.launch { preferences.blockArtist(artistName) }
    fun addToPlaylist(playlistId: String, track: Track) = viewModelScope.launch {
        apomRepository.addTrackToPlaylist(playlistId, track)
    }
    fun createPlaylistAndAdd(name: String, track: Track) = viewModelScope.launch {
        val id = apomRepository.createLocalPlaylist(name)
        apomRepository.addTrackToPlaylist(id, track)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeedScreen(
    onOpenLocal: () -> Unit,
    onOpenArtist: (String, Boolean) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenTaste: () -> Unit,
    onOpenPlayer: () -> Unit,
    bottomPadding: PaddingValues,
    viewModel: FeedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val listenAgain by viewModel.listenAgain.collectAsState()
    val localPlaylists by viewModel.playlists.collectAsState()
    val playlistArtworks by viewModel.playlistArtworks.collectAsState()
    val hidden by viewModel.hiddenIds.collectAsState()
    val disliked by viewModel.dislikedIds.collectAsState()
    val blockedArtists by viewModel.blockedArtists.collectAsState()

    val blockedArtistsLower = remember(blockedArtists) {
        blockedArtists.map { it.lowercase() }.toSet()
    }
    val blockedIds = remember(hidden, disliked, state.smartRecommendations) {
        if (state.smartRecommendations) hidden + disliked else hidden
    }
    val isTrackVisible: (Track) -> Boolean = { tr ->
        tr.id !in blockedIds && tr.artist.trim().lowercase() !in blockedArtistsLower
    }

    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<Track?>(null) }
    var downloadTargetTrack by remember { mutableStateOf<Track?>(null) }

    val filterActive = state.selectedMood != null || state.selectedGenre != null

    if (actionTrack != null) {
        val target = actionTrack!!
        TrackActionSheet(
            track = target,
            onDismiss = { actionTrack = null },
            onPlayNext = { viewModel.playNext(target) },
            onAddToQueue = { viewModel.addToQueue(target) },
            onSaveToPlaylist = { playlistTargetTrack = target },
            onLike = { viewModel.likeTrack(target) },
            onDislike = { viewModel.dislikeTrack(target) },
            onDownload = { downloadTargetTrack = target },
            onGoToArtist = { onOpenArtist(target.artist, false) },
            onNotInterested = { viewModel.notInterested(target) },
            onBlockArtist = { viewModel.blockArtist(target.artist) },
        )
    }

    if (downloadTargetTrack != null) {
        val target = downloadTargetTrack!!
        DownloadOptionsSheet(
            track = target,
            onDismiss = { downloadTargetTrack = null },
            onSelectFormat = { viewModel.downloadTrack(target, it) },
        )
    }

    if (playlistTargetTrack != null) {
        val target = playlistTargetTrack!!
        PlaylistPickerSheet(
            playlists = localPlaylists,
            onDismiss = { playlistTargetTrack = null },
            onSelectPlaylist = { pl ->
                viewModel.addToPlaylist(pl.id, target)
                playlistTargetTrack = null
            },
            onCreateNew = { name ->
                viewModel.createPlaylistAndAdd(name, target)
                playlistTargetTrack = null
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text("Whats inside your mind ?", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = if (state.isOnline) {
                        buildString {
                            append("Your tastes")
                            if (state.useLocalInFeed) append(" • local")
                            if (state.favoriteGenres.isNotEmpty()) append(" • ${state.favoriteGenres.size} genres")
                        }
                    } else "Showing cached picks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!state.isOnline) {
            item(key = "offline_banner") {
                OfflineStatusBanner(
                    onOpenLocal = onOpenLocal,
                    modifier = Modifier.animateItem(),
                )
            }
        }

        // First tiles: Real Listen Again from actual play history (always anchored above Mood chips!)
        val realHistory = listenAgain.filter(isTrackVisible).distinctBy { it.id }.take(6)
        if (realHistory.isNotEmpty()) {
            item(key = "listen_again") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.animateItem(),
                ) {
                    Text("Listen again", style = MaterialTheme.typography.titleLarge)
                    val rows = realHistory.chunked(2)
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { track ->
                                // Fully rounded pill tile tinted by the song's cover color, with square rounded artwork!
                                val flightState = LocalSharedArtworkFlight.current
                                var tileArtBounds by remember(track.id) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                                val rawAccent = rememberArtworkAccentColor(
                                    artworkUrl = track.artworkUrl,
                                    fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                val tileColor by animateColorAsState(
                                    targetValue = rawAccent.copy(alpha = 0.78f),
                                    animationSpec = tween(380),
                                    label = "listen_again_tint_${track.id}",
                                )
                                Surface(
                                    onClick = {
                                        flightState.captureSource(
                                            url = track.artworkUrl,
                                            rect = tileArtBounds,
                                            cornerRadiusDp = 10f,
                                            isCircular = false,
                                            trackId = track.id,
                                        )
                                        viewModel.playTrack(track, realHistory)
                                        onOpenPlayer()
                                    },
                                    shape = CircleShape,
                                    color = tileColor,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 11.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TrackArtwork(
                                            artworkUrl = track.artworkUrl,
                                            contentDescription = track.title,
                                            isCircular = false,
                                            cornerRadius = 11.dp,
                                            decodeSizePx = 120,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .trackArtworkBounds { tileArtBounds = it },
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Mood chips ONLY (no genre row here) sitting neatly right below the first tiles
        item(key = "mood_bar") {
            MoodFilterBar(
                selectedMood = state.selectedMood,
                onSelectMood = viewModel::selectMood,
            )
        }

        if (filterActive) {
            if (state.isFilterLoading) {
                item(key = "filter_loading") {
                    AnimatedContent(
                        targetState = true,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                        label = "filter_loading",
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) { ApomWavyLoader(size = 50.dp, contained = true) }
                    }
                }
            } else {
                val filterLabel = state.selectedMood?.label ?: state.selectedGenre?.label.orEmpty()
                if (state.filteredPlaylists.isNotEmpty()) {
                    item(key = "flt_pl_header") {
                        Text("$filterLabel Playlists", style = MaterialTheme.typography.titleLarge, modifier = Modifier.animateItem())
                    }
                    item(key = "flt_pl_row") {
                        PlaylistCarousel(
                            playlists = state.filteredPlaylists,
                            onOpenPlaylist = onOpenPlaylist,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                item(key = "flt_tr_header") {
                    Column(modifier = Modifier.animateItem()) {
                        Text("$filterLabel Tracks", style = MaterialTheme.typography.titleLarge)
                        if (!state.filterSubtitle.isNullOrBlank()) {
                            Text(
                                text = state.filterSubtitle!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(
                    state.filteredTracks.filter(isTrackVisible),
                    key = { "flt_${it.id}" },
                    contentType = { "track" },
                ) { track ->
                    InteractiveTrackRow(
                        track = track,
                        isPlaying = playback.currentTrack?.id == track.id,
                        onClick = {
                            viewModel.playTrack(track)
                            onOpenPlayer()
                        },
                        onMoreClick = { actionTrack = track },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        } else {
            // User's Global Playlists Carousel (mixes both local & online songs, right in Feed!)
            if (localPlaylists.isNotEmpty()) {
                item(key = "your_playlists") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.animateItem(),
                    ) {
                        Text("Your playlists", style = MaterialTheme.typography.titleLarge)
                        PlaylistCarousel(
                            playlists = localPlaylists,
                            playlistArtworks = playlistArtworks,
                            onOpenPlaylist = onOpenPlaylist,
                        )
                    }
                }
            }

            // Suggested Playlists Carousel
            if (state.featuredPlaylists.isNotEmpty()) {
                item(key = "featured_playlists") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.animateItem(),
                    ) {
                        Text("Suggested playlists", style = MaterialTheme.typography.titleLarge)
                        PlaylistCarousel(
                            playlists = state.featuredPlaylists,
                            onOpenPlaylist = onOpenPlaylist,
                        )
                    }
                }
            }

            when {
                state.isLoading && state.sections.isEmpty() -> {
                    item(key = "feed_loading") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 72.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ApomWavyLoader(size = 52.dp, contained = true)
                        }
                    }
                }
                state.sections.isEmpty() -> {
                    item(key = "feed_empty") {
                        EmptyStatePanel(
                            title = if (state.isOnline) "Personalize your feed" else "You are offline",
                            subtitle = state.errorMessage
                                ?: "Open Taste Studio in Settings to pick your favorite genres — APOM also blends your local music and searches.",
                            icon = { Icon(if (state.isOnline) Icons.Rounded.AutoAwesome else Icons.Rounded.WifiOff, contentDescription = null) },
                            action = {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (state.isOnline) {
                                        Button(shape = CircleShape, onClick = onOpenTaste) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Taste Studio")
                                        }
                                    }
                                    Button(shape = CircleShape, onClick = onOpenLocal) { Text("Local") }
                                }
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                else -> {
                    items(state.sections, key = { it.id }) { section ->
                        val itemsVisible = section.items.filter(isTrackVisible).distinctBy { it.id }
                        if (itemsVisible.isEmpty()) return@items
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.animateItem(),
                        ) {
                            Text(section.title, style = MaterialTheme.typography.titleLarge)
                            if (section.id.endsWith("0")) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(itemsVisible, key = { it.id }, contentType = { "feed_card" }) { track ->
                                        Column(
                                            modifier = Modifier
                                                .width(142.dp)
                                                .clip(RoundedCornerShape(24.dp))
                                                .clickable {
                                                    viewModel.playTrack(track)
                                                    onOpenPlayer()
                                                }
                                                .padding(6.dp)
                                                .animateItem(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            TrackArtwork(
                                                artworkUrl = track.artworkUrl,
                                                contentDescription = track.title,
                                                isCircular = true,
                                                decodeSizePx = 280,
                                                modifier = Modifier.size(126.dp),
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            } else {
                                itemsVisible.take(6).forEach { track ->
                                    InteractiveTrackRow(
                                        track = track,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        onClick = {
                                            viewModel.playTrack(track)
                                            onOpenPlayer()
                                        },
                                        onMoreClick = { actionTrack = track },
                                    )
                                }
                            }
                        }
                    }

                    if (state.newReleases.isNotEmpty()) {
                        item(key = "new_rel_header") {
                            Text("New releases", style = MaterialTheme.typography.titleLarge)
                        }
                        items(
                            state.newReleases.filterNot { it.id in blockedIds }.distinctBy { it.id },
                            key = { "new_${it.id}" },
                            contentType = { "track" },
                        ) { track ->
                            InteractiveTrackRow(
                                track = track,
                                isPlaying = playback.currentTrack?.id == track.id,
                                onClick = {
                                    viewModel.playTrack(track)
                                    onOpenPlayer()
                                },
                                onMoreClick = { actionTrack = track },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistCarousel(
    playlists: List<Playlist>,
    onOpenPlaylist: (Playlist) -> Unit,
    modifier: Modifier = Modifier,
    playlistArtworks: Map<String, List<String>> = emptyMap(),
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier,
    ) {
        items(playlists, key = { it.id }, contentType = { "playlist_card" }) { playlist ->
            Surface(
                onClick = { onOpenPlaylist(playlist) },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .width(156.dp)
                    .animateItem(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    PlaylistCollageArtwork(
                        artworkUrls = playlistArtworks[playlist.id].orEmpty(),
                        fallbackArtworkUrl = playlist.artworkUrl,
                        contentDescription = playlist.title,
                        cornerRadius = 18.dp,
                        decodeSizePx = 300,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(136.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${playlist.trackCount} tracks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
