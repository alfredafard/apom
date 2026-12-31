package com.apom.music.feature.feed

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.designsystem.ApomWavyLoader
import com.apom.music.core.designsystem.BlurredArtworkBackground
import com.apom.music.core.designsystem.DownloadOptionsSheet
import com.apom.music.core.designsystem.EmptyStatePanel
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.PlaylistCollageArtwork
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.downloader.DownloadEngine
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.Track
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistUiState(
    val isLoading: Boolean = true,
    val tracks: List<Track> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val deezerCatalogClient: DeezerCatalogClient,
    private val apomRepository: ApomRepository,
    private val playbackController: PlaybackController,
    private val downloadEngine: DownloadEngine,
    private val preferences: ApomPreferences,
) : ViewModel() {
    private val _state = MutableStateFlow(PlaylistUiState())
    val state: StateFlow<PlaylistUiState> = _state.asStateFlow()
    val playbackState = playbackController.state

    val localPlaylists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var loadJob: Job? = null

    fun load(playlist: Playlist) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = PlaylistUiState(isLoading = true)
            when {
                playlist.id == "favorites" -> {
                    apomRepository.observeLikedTracks().collect { liked ->
                        _state.value = PlaylistUiState(
                            isLoading = false,
                            tracks = liked.distinctBy { it.id },
                        )
                    }
                }
                !playlist.isRemote -> {
                    apomRepository.observePlaylistTracks(playlist.id).collect { local ->
                        _state.value = PlaylistUiState(
                            isLoading = false,
                            tracks = local.distinctBy { it.id },
                        )
                    }
                }
                else -> {
                    val blockedArtistsLower = preferences.currentSettings()
                        .blockedArtists.map { it.lowercase() }.toSet()
                    deezerCatalogClient.getPlaylistTracks(playlist.id)
                        .onSuccess { list ->
                            _state.value = PlaylistUiState(
                                isLoading = false,
                                tracks = list.distinctBy { it.id }
                                    .filterNot { it.artist.trim().lowercase() in blockedArtistsLower },
                            )
                        }
                        .onFailure { err ->
                            _state.value = PlaylistUiState(
                                isLoading = false,
                                error = err.message ?: "Could not load playlist tracks.",
                            )
                        }
                }
            }
        }
    }

    fun playAll(tracks: List<Track>, startTrack: Track? = null, shuffle: Boolean = false) {
        val safe = tracks.distinctBy { it.id }
        if (safe.isEmpty()) return
        val queue = if (shuffle) safe.shuffled() else safe
        val target = if (shuffle) queue.first() else (startTrack ?: queue.first())
        playbackController.playTrack(target, queue = queue, autoBuildRadio = false)
    }

    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun likeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.LIKED) }
    fun dislikeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.DISLIKED) }
    fun downloadTrack(track: Track, format: DownloadFormat) = viewModelScope.launch {
        downloadEngine.enqueueDownload(track, formatOverride = format)
    }
    fun notInterested(track: Track) = viewModelScope.launch { preferences.markTrackNotInterested(track.id) }
    fun blockArtist(artistName: String) = viewModelScope.launch {
        preferences.blockArtist(artistName)
        _state.value = _state.value.copy(
            tracks = _state.value.tracks.filterNot { it.artist.equals(artistName, ignoreCase = true) },
        )
    }
    fun addToPlaylist(playlistId: String, track: Track) = viewModelScope.launch {
        apomRepository.addTrackToPlaylist(playlistId, track)
    }
    fun createPlaylistAndAdd(name: String, track: Track) = viewModelScope.launch {
        val id = apomRepository.createLocalPlaylist(name)
        apomRepository.addTrackToPlaylist(id, track)
    }
    fun removeFromPlaylist(playlistId: String, trackId: String) = viewModelScope.launch {
        apomRepository.removeTrackFromPlaylist(playlistId, trackId)
    }
    fun deletePlaylist(playlistId: String, onDeleted: () -> Unit) = viewModelScope.launch {
        apomRepository.deletePlaylist(playlistId)
        onDeleted()
    }
}

@Composable
fun PlaylistScreen(
    playlist: Playlist,
    onBack: () -> Unit,
    onOpenArtist: (String, Boolean) -> Unit,
    onOpenPlayer: () -> Unit,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val localPlaylists by viewModel.localPlaylists.collectAsState()
    val context = LocalContext.current

    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<Track?>(null) }
    var downloadTargetTrack by remember { mutableStateOf<Track?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val canDeletePlaylist = !playlist.isRemote && playlist.id != "favorites"

    if (showDeleteConfirm && canDeletePlaylist) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete playlist?") },
            text = { Text("\"${playlist.title}\" will be deleted. Your local audio files stay safe.") },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deletePlaylist(playlist.id, onDeleted = onBack)
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    LaunchedEffect(playlist.id, playlist.isRemote) {
        viewModel.load(playlist)
    }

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
            onRemoveFromPlaylist = if (!playlist.isRemote && playlist.id != "favorites") {
                { viewModel.removeFromPlaylist(playlist.id, target.id) }
            } else null,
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

    val heroArtwork = playlist.artworkUrl?.takeIf { it.isNotBlank() }
        ?: state.tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
    val accent = rememberArtworkAccentColor(
        artworkUrl = heroArtwork,
        fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    val bgColor = MaterialTheme.colorScheme.background
    val totalMinutes = remember(state.tracks) {
        (state.tracks.sumOf { it.durationMs } / 60_000L)
    }
    val trackCountLabel = state.tracks.size.takeIf { it > 0 } ?: playlist.trackCount

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Full-bleed pre-blurred playlist cover background (zero per-frame blur shader cost)
        BlurredArtworkBackground(
            artworkUrl = heroArtwork,
            fallbackBrush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.82f), bgColor)),
            overlayBrush = Brush.verticalGradient(
                0.0f to Color.Black.copy(alpha = 0.25f),
                0.38f to bgColor.copy(alpha = 0.50f),
                0.68f to bgColor.copy(alpha = 0.86f),
                1.0f to bgColor.copy(alpha = 0.96f),
            ),
            blurRadius = 6,
            modifier = Modifier.fillMaxSize(),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top bar: Back | badge | spacer
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.28f),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                            )
                        }
                    }
                    Text(
                        text = when {
                            playlist.id == "favorites" -> "FAVORITES"
                            playlist.isRemote -> "PLAYLIST"
                            else -> "GLOBAL PLAYLIST"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                    if (canDeletePlaylist) {
                        Surface(
                            onClick = { showDeleteConfirm = true },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.28f),
                            modifier = Modifier.size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete playlist",
                                    tint = Color.White,
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.size(42.dp))
                    }
                }
            }

            // Sleek centered hero header with cover, title, meta & prominent Play / Shuffle pills
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val heroCollage = remember(state.tracks) {
                        state.tracks.mapNotNull { it.artworkUrl?.takeIf { u -> u.isNotBlank() } }.distinct().take(4)
                    }
                    PlaylistCollageArtwork(
                        artworkUrls = heroCollage,
                        fallbackArtworkUrl = heroArtwork,
                        contentDescription = playlist.title,
                        cornerRadius = 28.dp,
                        decodeSizePx = 360,
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(28.dp)),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            if (playlist.description.isNotBlank()) {
                                append(playlist.description)
                                append(" • ")
                            }
                            append("$trackCountLabel tracks")
                            if (totalMinutes > 0L) {
                                append(" • ")
                                append(if (totalMinutes >= 60L) "${totalMinutes / 60L}h ${totalMinutes % 60L}m" else "${totalMinutes}m")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            shape = CircleShape,
                            enabled = state.tracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF101218),
                            ),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                            onClick = {
                                viewModel.playAll(state.tracks, shuffle = false)
                                onOpenPlayer()
                            },
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            shape = CircleShape,
                            enabled = state.tracks.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                            onClick = {
                                viewModel.playAll(state.tracks, shuffle = true)
                                onOpenPlayer()
                            },
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                    }
                }
            }

            when {
                state.isLoading -> {
                    item {
                        AnimatedContent(
                            targetState = true,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                            label = "pl_loading",
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 64.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ApomWavyLoader(color = Color.White, size = 46.dp)
                            }
                        }
                    }
                }
                state.error != null -> {
                    item {
                        EmptyStatePanel(
                            title = "Could not load playlist",
                            subtitle = state.error!!,
                            icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                            action = {
                                Button(shape = CircleShape, onClick = { viewModel.load(playlist) }) {
                                    Text("Retry")
                                }
                            },
                        )
                    }
                }
                state.tracks.isEmpty() -> {
                    item {
                        EmptyStatePanel(
                            title = "Playlist is empty",
                            subtitle = "Add songs using the 3-dot menu on any track.",
                            icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                        )
                    }
                }
                else -> {
                    itemsIndexed(
                        items = state.tracks,
                        key = { idx, track -> "${track.id}_$idx" },
                        contentType = { _, _ -> "playlist_track" },
                    ) { _, track ->
                        // Each track tile softly blends the album cover's extracted color over the blurred backdrop
                        val isCurrent = playback.currentTrack?.id == track.id
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = if (isCurrent) {
                                accent.copy(alpha = 0.42f)
                            } else {
                                accent.copy(alpha = 0.16f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                        ) {
                            InteractiveTrackRow(
                                track = track,
                                isPlaying = isCurrent,
                                onClick = {
                                    viewModel.playAll(state.tracks, startTrack = track, shuffle = false)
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
