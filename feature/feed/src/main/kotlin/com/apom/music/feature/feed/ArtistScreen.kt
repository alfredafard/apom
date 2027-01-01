package com.apom.music.feature.feed

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.downloader.DownloadEngine
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.model.ArtistProfile
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.Track
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArtistUiState(
    val isLoading: Boolean = true,
    val profile: ArtistProfile? = null,
    val error: String? = null,
)

@HiltViewModel
class ArtistViewModel @Inject constructor(
    private val deezerCatalogClient: DeezerCatalogClient,
    private val playbackController: PlaybackController,
    private val apomRepository: ApomRepository,
    private val preferences: ApomPreferences,
    private val downloadEngine: DownloadEngine,
) : ViewModel() {
    private val _state = MutableStateFlow(ArtistUiState())
    val state: StateFlow<ArtistUiState> = _state.asStateFlow()
    val playbackState = playbackController.state
    val playlists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val blockedArtists: StateFlow<Set<String>> = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet()).also { flow ->
        viewModelScope.launch {
            preferences.settingsFlow.collect { flow.value = it.blockedArtists }
        }
    }
    val followedArtists: StateFlow<Set<String>> = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet()).also { flow ->
        viewModelScope.launch {
            preferences.settingsFlow.collect { flow.value = it.followedArtists }
        }
    }

    fun load(artistIdOrName: String, isId: Boolean) {
        viewModelScope.launch {
            if (preferences.currentSettings().localOnlyMode) {
                _state.value = ArtistUiState(
                    isLoading = false,
                    error = "Local-only mode is active. Disable it in Settings to view online artist profiles.",
                )
                return@launch
            }
            _state.value = ArtistUiState(isLoading = true)
            val result = if (isId) {
                deezerCatalogClient.getArtistProfileById(artistIdOrName)
            } else {
                deezerCatalogClient.getArtistProfileByName(artistIdOrName)
            }
            result.onSuccess { profile ->
                _state.value = ArtistUiState(isLoading = false, profile = profile)
            }.onFailure { err ->
                _state.value = ArtistUiState(isLoading = false, error = err.message ?: "Artist not found")
            }
        }
    }

    fun playTrack(track: Track, list: List<Track>) =
        playbackController.playTrack(track, queue = list, autoBuildRadio = false)

    fun shufflePlay(list: List<Track>) {
        if (list.isEmpty()) return
        val shuffled = list.shuffled()
        playbackController.playTrack(shuffled.first(), queue = shuffled, autoBuildRadio = false)
    }

    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun likeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.LIKED) }
    fun dislikeTrack(track: Track) = viewModelScope.launch { apomRepository.setLikeStatus(track, LikeStatus.DISLIKED) }
    fun downloadTrack(track: Track, format: DownloadFormat) = viewModelScope.launch {
        downloadEngine.enqueueDownload(track, formatOverride = format)
    }
    fun addToPlaylist(playlistId: String, track: Track) = viewModelScope.launch { apomRepository.addTrackToPlaylist(playlistId, track) }
    fun createPlaylistAndAdd(name: String, track: Track) = viewModelScope.launch {
        val id = apomRepository.createLocalPlaylist(name)
        apomRepository.addTrackToPlaylist(id, track)
    }
    fun toggleFollowArtist(name: String) = viewModelScope.launch {
        val currentlyFollowed = followedArtists.value.any { it.equals(name, ignoreCase = true) }
        if (currentlyFollowed) preferences.unfollowArtist(name) else preferences.followArtist(name)
    }
    fun toggleBlockArtist(name: String) = viewModelScope.launch {
        val currentlyBlocked = blockedArtists.value.any { it.equals(name, ignoreCase = true) }
        if (currentlyBlocked) preferences.unblockArtist(name) else preferences.blockArtist(name)
    }
    fun blockArtist(name: String) = viewModelScope.launch { preferences.blockArtist(name) }
}

@Composable
fun ArtistScreen(
    artistKey: String,
    isArtistId: Boolean,
    onBack: () -> Unit,
    onOpenArtist: (String, Boolean) -> Unit,
    onOpenPlayer: () -> Unit,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val blockedArtists by viewModel.blockedArtists.collectAsState()
    val followedArtists by viewModel.followedArtists.collectAsState()
    val context = LocalContext.current

    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<Track?>(null) }
    var downloadTargetTrack by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(artistKey, isArtistId) {
        viewModel.load(artistKey, isArtistId)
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
            playlists = playlists,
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

    val profile = state.profile
    val accent = rememberArtworkAccentColor(
        artworkUrl = profile?.artist?.pictureUrl,
        fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
    )

    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Seamless pre-blurred header that fades smoothly to 100% solid bgColor BEFORE ending
        BlurredArtworkBackground(
            artworkUrl = profile?.artist?.pictureUrl,
            fallbackBrush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.72f), bgColor)),
            overlayBrush = Brush.verticalGradient(
                0.0f to Color.Black.copy(alpha = 0.28f),
                0.55f to bgColor.copy(alpha = 0.42f),
                0.85f to bgColor.copy(alpha = 0.88f),
                1.0f to bgColor,
            ),
            blurRadius = 5,
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
            }

            when {
                state.isLoading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 80.dp),
                            contentAlignment = Alignment.Center,
                        ) { ApomWavyLoader(size = 50.dp, contained = true) }
                    }
                }
                profile == null -> {
                    item {
                        Text(
                            text = state.error ?: "Could not load artist.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                else -> {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            TrackArtwork(
                                artworkUrl = profile.artist.pictureUrl,
                                contentDescription = profile.artist.name,
                                isCircular = true,
                                decodeSizePx = 400,
                                modifier = Modifier.size(148.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = profile.artist.name,
                                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            )
                            if (profile.artist.fansCount > 0) {
                                Text(
                                    text = "${formatFans(profile.artist.fansCount)} fans",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    shape = CircleShape,
                                    enabled = profile.topTracks.isNotEmpty(),
                                    onClick = {
                                        viewModel.playTrack(profile.topTracks.first(), profile.topTracks)
                                        onOpenPlayer()
                                    },
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play")
                                }
                                OutlinedButton(
                                    shape = CircleShape,
                                    enabled = profile.topTracks.isNotEmpty(),
                                    onClick = {
                                        viewModel.shufflePlay(profile.topTracks)
                                        onOpenPlayer()
                                    },
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle")
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            val isFollowed = followedArtists.any { it.equals(profile.artist.name, ignoreCase = true) }
                            val isBlocked = blockedArtists.any { it.equals(profile.artist.name, ignoreCase = true) }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.FilterChip(
                                    selected = isFollowed,
                                    onClick = { viewModel.toggleFollowArtist(profile.artist.name) },
                                    label = { Text(if (isFollowed) "Following" else "Follow") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isFollowed) Icons.Rounded.Check else Icons.Rounded.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    shape = CircleShape,
                                )
                                androidx.compose.material3.TextButton(
                                    onClick = { viewModel.toggleBlockArtist(profile.artist.name) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isBlocked) "Blocked" else "Block",
                                        color = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (profile.topTracks.isNotEmpty()) {
                        item { Text("Top Songs", style = MaterialTheme.typography.titleLarge) }
                        items(profile.topTracks, key = { it.id }, contentType = { "track" }) { track ->
                            InteractiveTrackRow(
                                track = track,
                                isPlaying = playback.currentTrack?.id == track.id,
                                modifier = Modifier.animateItem(),
                                onClick = {
                                    viewModel.playTrack(track, profile.topTracks)
                                    onOpenPlayer()
                                },
                                onMoreClick = { actionTrack = track },
                            )
                        }
                    }

                    if (profile.albums.isNotEmpty()) {
                        item { Text("Albums", style = MaterialTheme.typography.titleLarge) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(profile.albums, key = { it.id }, contentType = { "album" }) { album ->
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.width(146.dp).animateItem(),
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            TrackArtwork(
                                                artworkUrl = album.coverUrl,
                                                contentDescription = album.title,
                                                isCircular = false,
                                                cornerRadius = 16.dp,
                                                decodeSizePx = 260,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(126.dp),
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (album.releaseDate.isNotBlank()) {
                                                Text(album.releaseDate, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (profile.relatedArtists.isNotEmpty()) {
                        item { Text("Fans also like", style = MaterialTheme.typography.titleLarge) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(profile.relatedArtists, key = { it.id }, contentType = { "artist" }) { related ->
                                    Column(
                                        modifier = Modifier
                                            .width(104.dp)
                                            .animateItem()
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { onOpenArtist(related.id, true) }
                                            .padding(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        TrackArtwork(
                                            artworkUrl = related.pictureUrl,
                                            contentDescription = related.name,
                                            isCircular = true,
                                            decodeSizePx = 200,
                                            modifier = Modifier.size(90.dp),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = related.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFans(count: Int): String = when {
    count >= 1_000_000 -> "${"%.1f".format(count / 1_000_000f)}M"
    count >= 1_000 -> "${count / 1_000}K"
    else -> count.toString()
}
