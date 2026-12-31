package com.apom.music.feature.local

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apom.music.core.common.formatDuration
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.designsystem.EmptyStatePanel
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.MoodFilterBar
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.local.MediaStoreScanner
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.MoodTag
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.Track
import com.apom.music.core.model.TrackSortOption
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LocalViewModel @Inject constructor(
    private val scanner: MediaStoreScanner,
    private val apomRepository: ApomRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {
    // Enrich local/downloaded tracks with saved Room metadata (real Title, Artist, Album, Cover Art!)
    // so even previously downloaded tracks without embedded ID3 tags display complete metadata.
    val tracks: StateFlow<List<Track>> = combine(
        scanner.observeLocalTracks(),
        apomRepository.observeOfflineTracks(),
    ) { deviceTracks, cachedOffline ->
        if (cachedOffline.isEmpty()) return@combine deviceTracks
        val byKey = cachedOffline.associateBy { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }
        deviceTracks.map { tr ->
            val key = "${tr.artist.trim().lowercase()}|${tr.title.trim().lowercase()}"
            val matched = byKey[key]
            if (matched != null) {
                val bestArt = when {
                    tr.artworkUrl?.startsWith("file://") == true -> tr.artworkUrl
                    !matched.artworkUrl.isNullOrBlank() -> matched.artworkUrl
                    else -> tr.artworkUrl
                }
                tr.copy(
                    artist = if (tr.artist.equals("Unknown Artist", true) && matched.artist.isNotBlank()) matched.artist else tr.artist,
                    album = tr.album.ifBlank { matched.album },
                    artworkUrl = bestArt,
                )
            } else tr
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistArtworks: StateFlow<Map<String, List<String>>> = apomRepository.observePlaylistArtworks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val likedTracks: StateFlow<List<Track>> = apomRepository.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playCounts: StateFlow<Map<String, Int>> = apomRepository.observePlayCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val selectedMood = MutableStateFlow<MoodTag?>(null)
    val sortOption = MutableStateFlow(TrackSortOption.NEWEST)
    val playbackState = playbackController.state

    fun rescan() = viewModelScope.launch { scanner.scanOnce() }
    fun selectMood(mood: MoodTag?) { selectedMood.value = mood }
    fun selectSort(option: TrackSortOption) { sortOption.value = option }
    fun playTrack(track: Track, list: List<Track>) =
        playbackController.playTrack(track, queue = list, autoBuildRadio = false)
    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun likeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.LIKED) }
    fun dislikeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.DISLIKED) }

    fun createPlaylist(title: String) = viewModelScope.launch {
        if (title.isNotBlank()) apomRepository.createLocalPlaylist(title)
    }

    fun addTracksToPlaylist(playlistId: String, targets: List<Track>) = viewModelScope.launch {
        apomRepository.addTracksToPlaylist(playlistId, targets)
    }

    fun createPlaylistAndAddTracks(name: String, targets: List<Track>) = viewModelScope.launch {
        val id = apomRepository.createLocalPlaylist(name)
        apomRepository.addTracksToPlaylist(id, targets)
    }

    fun deleteTracks(targets: List<Track>) = viewModelScope.launch {
        targets.forEach { scanner.deleteTrack(it) }
        scanner.scanOnce()
    }

    fun deletePlaylist(playlistId: String) = viewModelScope.launch {
        apomRepository.deletePlaylist(playlistId)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalScreen(
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenArtist: (String, Boolean) -> Unit,
    onOpenPlayer: () -> Unit,
    bottomPadding: PaddingValues,
    viewModel: LocalViewModel = hiltViewModel(),
) {
    val tracks by viewModel.tracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val playCounts by viewModel.playCounts.collectAsState()
    val mood by viewModel.selectedMood.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val playback by viewModel.playbackState.collectAsState()

    var showSortSheet by remember { mutableStateOf(false) }
    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTargetTracks by remember { mutableStateOf<List<Track>?>(null) }
    var pendingDeleteTracks by remember { mutableStateOf<List<Track>?>(null) }

    // Multi-select state
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedIds.isNotEmpty()

    val filteredTracks = remember(tracks, mood, sortOption, playCounts) {
        val activeMood = mood
        val moodFiltered = if (activeMood == null) {
            tracks
        } else {
            val kws = activeMood.localKeywords
            tracks.filter { tr ->
                tr.moodTags.contains(activeMood) ||
                    kws.any { kw ->
                        tr.title.contains(kw, ignoreCase = true) ||
                            tr.artist.contains(kw, ignoreCase = true) ||
                            tr.album.contains(kw, ignoreCase = true) ||
                            (tr.folderName?.contains(kw, ignoreCase = true) == true)
                    }
            }
        }
        when (sortOption) {
            TrackSortOption.NEWEST -> moodFiltered.sortedByDescending { it.dateAddedMs }
            TrackSortOption.MOST_PLAYED -> moodFiltered.sortedWith(
                compareByDescending<Track> { playCounts[it.id] ?: 0 }
                    .thenByDescending { it.dateAddedMs },
            )
            TrackSortOption.TITLE -> moodFiltered.sortedBy { it.title.lowercase() }
            TrackSortOption.ARTIST -> moodFiltered.sortedBy { it.artist.lowercase() }
            TrackSortOption.LONGEST -> moodFiltered.sortedByDescending { it.durationMs }
        }
    }

    if (actionTrack != null) {
        val target = actionTrack!!
        TrackActionSheet(
            track = target,
            onDismiss = { actionTrack = null },
            onPlayNext = { viewModel.playNext(target) },
            onAddToQueue = { viewModel.addToQueue(target) },
            onSaveToPlaylist = { playlistTargetTracks = listOf(target) },
            onGoToArtist = { onOpenArtist(target.artist, false) },
            onLike = { viewModel.likeTrack(target) },
            onDislike = { viewModel.dislikeTrack(target) },
            onDelete = { pendingDeleteTracks = listOf(target) },
        )
    }

    if (playlistTargetTracks != null) {
        val targets = playlistTargetTracks!!
        PlaylistPickerSheet(
            playlists = playlists,
            title = if (targets.size == 1) "Save to Playlist" else "Add ${targets.size} tracks to Playlist",
            onDismiss = { playlistTargetTracks = null },
            onSelectPlaylist = { pl ->
                viewModel.addTracksToPlaylist(pl.id, targets)
                playlistTargetTracks = null
                selectedIds = emptySet()
            },
            onCreateNew = { name ->
                viewModel.createPlaylistAndAddTracks(name, targets)
                playlistTargetTracks = null
                selectedIds = emptySet()
            },
        )
    }

    if (pendingDeleteTracks != null) {
        val targets = pendingDeleteTracks!!
        AlertDialog(
            onDismissRequest = { pendingDeleteTracks = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (targets.size == 1) "Delete track?" else "Delete ${targets.size} tracks?") },
            text = { Text("Selected audio files will be removed from your device storage.") },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    onClick = {
                        viewModel.deleteTracks(targets)
                        pendingDeleteTracks = null
                        selectedIds = emptySet()
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTracks = null }) { Text("Cancel") }
            },
        )
    }

    if (showSortSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Sort tracks", style = MaterialTheme.typography.titleLarge)
                TrackSortOption.entries.forEach { option ->
                    val selected = option == sortOption
                    Surface(
                        onClick = {
                            viewModel.selectSort(option)
                            showSortSheet = false
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = bottomPadding.calculateBottomPadding() + if (isSelectionMode) 88.dp else 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = if (isSelectionMode) "${selectedIds.size} selected" else "Local",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = "${tracks.size} tracks (device + saved)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row {
                        if (isSelectionMode) {
                            IconButton(onClick = {
                                selectedIds = if (selectedIds.size == filteredTracks.size) emptySet()
                                else filteredTracks.map { it.id }.toSet()
                            }) {
                                Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                            }
                            IconButton(onClick = { selectedIds = emptySet() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Exit selection")
                            }
                        } else {
                            IconButton(onClick = {
                                if (filteredTracks.isNotEmpty()) selectedIds = setOf(filteredTracks.first().id)
                            }) {
                                Icon(Icons.Rounded.Checklist, contentDescription = "Select multiple")
                            }
                        }
                    }
                }
            }

            // Clean pill bar: Playlists button right BEFORE Sort button + working Mood chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onOpenPlaylists,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = "Playlists",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Playlists (${playlists.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Surface(
                            onClick = { showSortSheet = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Sort tracks",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(sortOption.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    MoodFilterBar(
                        selectedMood = mood,
                        onSelectMood = viewModel::selectMood,
                    )
                }
            }

            if (filteredTracks.isEmpty()) {
                item {
                    val activeMood = mood
                    EmptyStatePanel(
                        title = if (activeMood != null) "No ${activeMood.label} tracks found" else "No local audio found",
                        subtitle = if (mood != null) {
                            "Try another mood chip or clear the filter to see all songs."
                        } else {
                            "Copy music to your device or save tracks from Deezer/SoundCloud."
                        },
                        icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                        action = if (mood != null) {
                            { Button(shape = CircleShape, onClick = { viewModel.selectMood(null) }) { Text("Clear mood") } }
                        } else null,
                    )
                }
            } else {
                items(filteredTracks, key = { it.id }, contentType = { "track" }) { track ->
                    val count = playCounts[track.id] ?: 0
                    val subtitle = if (sortOption == TrackSortOption.MOST_PLAYED) {
                        "${track.artist} • ${if (count == 1) "1 play" else "$count plays"}"
                    } else {
                        buildString {
                            append(track.artist)
                            if (track.durationMs > 0L) {
                                append(" • ")
                                append(formatDuration(track.durationMs))
                            }
                        }
                    }
                    val selected = track.id in selectedIds
                    InteractiveTrackRow(
                        track = track,
                        isPlaying = playback.currentTrack?.id == track.id,
                        subtitleOverride = subtitle,
                        isSelectionMode = isSelectionMode,
                        isSelected = selected,
                        modifier = Modifier.animateItem(),
                        onClick = {
                            if (isSelectionMode) {
                                selectedIds = if (selected) selectedIds - track.id else selectedIds + track.id
                            } else {
                                viewModel.playTrack(track, filteredTracks)
                                onOpenPlayer()
                            }
                        },
                        onLongClick = {
                            selectedIds = if (selected) selectedIds - track.id else selectedIds + track.id
                        },
                        onMoreClick = { actionTrack = track },
                    )
                }
            }
        }

        // Floating multi-select bulk action pill
        AnimatedVisibility(
            visible = isSelectionMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .padding(bottom = bottomPadding.calculateBottomPadding() + 12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Button(
                        shape = CircleShape,
                        onClick = {
                            val targets = tracks.filter { it.id in selectedIds }
                            if (targets.isNotEmpty()) playlistTargetTracks = targets
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                    IconButton(onClick = {
                        val targets = tracks.filter { it.id in selectedIds }
                        if (targets.isNotEmpty()) pendingDeleteTracks = targets
                    }) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete selected",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
