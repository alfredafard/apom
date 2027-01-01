package com.apom.music.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.apom.music.core.designsystem.GenreFilterBar
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.OfflineStatusBanner
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.downloader.DownloadEngine
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.local.MediaStoreScanner
import com.apom.music.core.model.ArtistSummary
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.GenreTag
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.Track
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val selectedGenre: GenreTag? = null,
    val localResults: List<Track> = emptyList(),
    val onlineTracks: List<Track> = emptyList(),
    val onlineArtists: List<ArtistSummary> = emptyList(),
    val onlinePlaylists: List<Playlist> = emptyList(),
    val isSearchingOnline: Boolean = false,
    val isOnline: Boolean = true,
    val localOnlyMode: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val scanner: MediaStoreScanner,
    private val deezerCatalogClient: DeezerCatalogClient,
    private val apomRepository: ApomRepository,
    private val preferences: ApomPreferences,
    private val playbackController: PlaybackController,
    private val downloadEngine: DownloadEngine,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {
    private val _state = MutableStateFlow(SearchUiState(isOnline = networkMonitor.isOnline.value))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    val playbackState = playbackController.state
    val localPlaylists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val blockedArtists = MutableStateFlow<Set<String>>(emptySet())

    private var cachedLocalTracks: List<Track> = emptyList()
    private var onlineJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collect { prefs ->
                blockedArtists.value = prefs.blockedArtists
                val prevLocalOnly = _state.value.localOnlyMode
                _state.update {
                    it.copy(
                        localOnlyMode = prefs.localOnlyMode,
                        onlineTracks = if (prefs.localOnlyMode) emptyList() else it.onlineTracks,
                        onlineArtists = if (prefs.localOnlyMode) emptyList() else it.onlineArtists,
                        onlinePlaylists = if (prefs.localOnlyMode) emptyList() else it.onlinePlaylists,
                        isSearchingOnline = if (prefs.localOnlyMode) false else it.isSearchingOnline,
                        selectedGenre = if (prefs.localOnlyMode) null else it.selectedGenre,
                    )
                }
                if (prefs.localOnlyMode) {
                    onlineJob?.cancel()
                } else if (prevLocalOnly && _state.value.query.isNotBlank()) {
                    triggerOnlineSearch(_state.value.query)
                }
            }
        }
        viewModelScope.launch {
            scanner.observeLocalTracks().collect { list ->
                cachedLocalTracks = list
                filterLocal(_state.value.query)
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnlineFlow.collect { online ->
                _state.update { it.copy(isOnline = online) }
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _state.update { it.copy(query = newQuery, selectedGenre = null, errorMessage = null) }
        filterLocal(newQuery)
        triggerOnlineSearch(newQuery)
    }

    fun selectGenre(genre: GenreTag?) {
        _state.update { it.copy(selectedGenre = genre, errorMessage = null) }
        if (genre == null) {
            if (_state.value.query.isBlank()) {
                _state.update { it.copy(onlineTracks = emptyList(), onlinePlaylists = emptyList()) }
            } else {
                triggerOnlineSearch(_state.value.query)
            }
            return
        }
        _state.update { it.copy(query = genre.label) }
        filterLocal(genre.label)
        triggerOnlineSearch(genre.query, immediate = true)
    }

    private fun triggerOnlineSearch(query: String, immediate: Boolean = false) {
        onlineJob?.cancel()
        if (query.isBlank() || _state.value.localOnlyMode || !networkMonitor.isOnline.value) {
            _state.update {
                it.copy(
                    onlineTracks = emptyList(),
                    onlineArtists = emptyList(),
                    onlinePlaylists = emptyList(),
                    isSearchingOnline = false,
                )
            }
            return
        }
        onlineJob = viewModelScope.launch {
            if (!immediate) delay(360L)
            _state.update { it.copy(isSearchingOnline = true) }
            preferences.recordSearchQuery(query)
            val trRes = deezerCatalogClient.searchTracks(query)
            val arRes = deezerCatalogClient.searchArtists(query, limit = 10)
            val plRes = deezerCatalogClient.searchPlaylists(query)
            _state.update {
                it.copy(
                    onlineTracks = trRes.getOrDefault(emptyList()),
                    onlineArtists = arRes.getOrDefault(emptyList()),
                    onlinePlaylists = plRes.getOrDefault(emptyList()),
                    isSearchingOnline = false,
                    errorMessage = if (trRes.isFailure && plRes.isFailure && arRes.isFailure) {
                        trRes.exceptionOrNull()?.message
                    } else null,
                )
            }
        }
    }

    private fun filterLocal(query: String) {
        val q = query.trim().lowercase()
        val matches = if (q.isEmpty()) emptyList() else cachedLocalTracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
        _state.update { it.copy(localResults = matches) }
    }

    fun playTrack(track: Track, queue: List<Track>, isOnline: Boolean) =
        playbackController.playTrack(track, queue = queue, autoBuildRadio = isOnline)
    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun likeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.LIKED) }
    fun dislikeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.DISLIKED) }
    fun downloadTrack(track: Track, format: DownloadFormat) = viewModelScope.launch {
        downloadEngine.enqueueDownload(track, formatOverride = format)
    }
    fun blockArtist(artistName: String) = viewModelScope.launch {
        preferences.blockArtist(artistName)
    }
    fun addToPlaylist(playlistId: String, track: Track) = viewModelScope.launch { apomRepository.addTrackToPlaylist(playlistId, track) }
    fun createPlaylistAndAdd(name: String, track: Track) = viewModelScope.launch {
        val id = apomRepository.createLocalPlaylist(name)
        apomRepository.addTrackToPlaylist(id, track)
    }
}

@Composable
fun SearchScreen(
    onOpenLocal: () -> Unit,
    onOpenArtist: (String, Boolean) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenPlayer: () -> Unit,
    bottomPadding: PaddingValues,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val localPlaylists by viewModel.localPlaylists.collectAsState()
    val blockedArtists by viewModel.blockedArtists.collectAsState()
    val blockedArtistsLower = remember(blockedArtists) { blockedArtists.map { it.lowercase() }.toSet() }

    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Tracks, 2=Artists, 3=Playlists
    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<Track?>(null) }
    var downloadTargetTrack by remember { mutableStateOf<Track?>(null) }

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Search", style = MaterialTheme.typography.headlineMedium)
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    singleLine = true,
                    placeholder = {
                        Text(
                            if (state.isOnline && !state.localOnlyMode) {
                                "Search tracks, playlists, genres..."
                            } else {
                                "Search Local music..."
                            },
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                )
                if (!state.localOnlyMode) {
                    GenreFilterBar(
                        selectedGenre = state.selectedGenre,
                        onSelectGenre = viewModel::selectGenre,
                    )
                    if (state.query.isBlank().not()) {
                        val tabs = listOf("All", "Tracks", "Artists", "Playlists")
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            tabs.forEachIndexed { idx, label ->
                                SegmentedButton(
                                    selected = filterTab == idx,
                                    onClick = { filterTab = idx },
                                    shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                                ) { Text(label) }
                            }
                        }
                    }
                }
            }
        }

        if (!state.isOnline && !state.localOnlyMode) {
            item { OfflineStatusBanner(onOpenLocal = onOpenLocal) }
        }

        if (state.query.isBlank()) {
            item {
                EmptyStatePanel(
                    title = if (state.localOnlyMode) "Search your device" else "Explore by genre or search",
                    subtitle = if (state.localOnlyMode) {
                        "Local-only mode is active. Online search and Feed are turned off."
                    } else {
                        "Find tracks and playlists on Deezer, or jump straight to your Local library."
                    },
                    icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                )
            }
        } else {
            if ((state.localOnlyMode || filterTab == 0 || filterTab == 1) && state.localResults.isNotEmpty()) {
                item { Text("On this device", style = MaterialTheme.typography.titleLarge) }
                items(state.localResults, key = { "loc_${it.id}" }, contentType = { "track" }) { track ->
                    InteractiveTrackRow(
                        track = track,
                        isPlaying = playback.currentTrack?.id == track.id,
                        modifier = Modifier.animateItem(),
                        onClick = {
                            viewModel.playTrack(track, state.localResults, isOnline = false)
                            onOpenPlayer()
                        },
                        onMoreClick = { actionTrack = track },
                    )
                }
            } else if (state.localOnlyMode && state.localResults.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = "No local matches",
                        subtitle = "No songs on this device match \"${state.query}\".",
                        icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    )
                }
            }

            if (state.isOnline && !state.localOnlyMode) {
                if (state.isSearchingOnline) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) { ApomWavyLoader(size = 50.dp, contained = true) }
                    }
                } else if (!state.errorMessage.isNullOrBlank()) {
                    item {
                        EmptyStatePanel(
                            title = "Search failed",
                            subtitle = state.errorMessage!!,
                            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            action = {
                                Button(
                                    shape = CircleShape,
                                    onClick = { viewModel.onQueryChange(state.query) },
                                ) { Text("Retry") }
                            },
                        )
                    }
                } else {
                    if ((filterTab == 0 || filterTab == 2) && state.onlineArtists.isNotEmpty()) {
                        val visibleArtists = state.onlineArtists.filterNot { it.name.trim().lowercase() in blockedArtistsLower }
                        if (visibleArtists.isNotEmpty()) {
                        item { Text("Artists", style = MaterialTheme.typography.titleLarge) }
                        if (filterTab == 0) {
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(visibleArtists, key = { it.id }, contentType = { "artist_card" }) { artist ->
                                        Column(
                                            modifier = Modifier
                                                .width(104.dp)
                                                .animateItem()
                                                .clickable { onOpenArtist(artist.id, true) }
                                                .padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            TrackArtwork(
                                                artworkUrl = artist.pictureUrl,
                                                contentDescription = artist.name,
                                                isCircular = true,
                                                decodeSizePx = 200,
                                                modifier = Modifier.size(88.dp),
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(artist.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(visibleArtists, key = { "ar_${it.id}" }, contentType = { "artist" }) { artist ->
                                Surface(
                                    onClick = { onOpenArtist(artist.id, true) },
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().animateItem(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TrackArtwork(
                                            artworkUrl = artist.pictureUrl,
                                            contentDescription = artist.name,
                                            isCircular = true,
                                            decodeSizePx = 160,
                                            modifier = Modifier.size(54.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(artist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Artist", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    if ((filterTab == 0 || filterTab == 3) && state.onlinePlaylists.isNotEmpty()) {
                        item { Text("Playlists", style = MaterialTheme.typography.titleLarge) }
                        items(state.onlinePlaylists, key = { "pl_${it.id}" }, contentType = { "playlist" }) { pl ->
                            Surface(
                                onClick = { onOpenPlaylist(pl) },
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().animateItem(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TrackArtwork(
                                        artworkUrl = pl.artworkUrl,
                                        contentDescription = pl.title,
                                        isCircular = false,
                                        cornerRadius = 14.dp,
                                        decodeSizePx = 160,
                                        modifier = Modifier.size(54.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${pl.description} • ${pl.trackCount} tracks",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if ((filterTab == 0 || filterTab == 1) && state.onlineTracks.isNotEmpty()) {
                        val visibleTracks = state.onlineTracks.filterNot { it.artist.trim().lowercase() in blockedArtistsLower }
                        if (visibleTracks.isNotEmpty()) {
                            item { Text("Tracks", style = MaterialTheme.typography.titleLarge) }
                            items(visibleTracks, key = { "dz_${it.id}" }, contentType = { "track" }) { track ->
                                InteractiveTrackRow(
                                    track = track,
                                    isPlaying = playback.currentTrack?.id == track.id,
                                    modifier = Modifier.animateItem(),
                                    onClick = {
                                        viewModel.playTrack(track, listOf(track), isOnline = true)
                                        onOpenPlayer()
                                    },
                                    onMoreClick = { actionTrack = track },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
