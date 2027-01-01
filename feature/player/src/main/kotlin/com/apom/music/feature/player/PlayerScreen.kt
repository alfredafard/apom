package com.apom.music.feature.player

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.apom.music.core.audio.WaveformExtractor
import com.apom.music.core.common.buildTrackShareLink
import com.apom.music.core.common.formatDuration
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.designsystem.ApomHaptics
import com.apom.music.core.designsystem.ApomWavyLoader
import com.apom.music.core.designsystem.BlurredArtworkBackground
import com.apom.music.core.designsystem.DownloadOptionsSheet
import com.apom.music.core.designsystem.InteractiveTrackRow
import com.apom.music.core.designsystem.LocalSharedArtworkFlight
import com.apom.music.core.designsystem.LocalUseDeezerShareLink
import com.apom.music.core.designsystem.PlaylistPickerSheet
import com.apom.music.core.designsystem.TrackActionSheet
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.designsystem.WavySeekBar
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.designsystem.rememberArtworkWaveColor
import com.apom.music.core.designsystem.trackArtworkBounds
import com.apom.music.core.downloader.DownloadEngine
import com.apom.music.core.lyrics.LyricsRepository
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.DownloadState
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.LyricLine
import com.apom.music.core.model.LyricsData
import com.apom.music.core.model.LyricsDisplayMode
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.RepeatMode
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import com.apom.music.core.model.TranslationLanguage
import com.apom.music.core.player.PlaybackController
import com.apom.music.core.player.PlaybackProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LyricsUiState(
    val isLoading: Boolean = false,
    val isTranslating: Boolean = false,
    val data: LyricsData? = null,
    val error: String? = null,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    private val apomRepository: ApomRepository,
    private val lyricsRepository: LyricsRepository,
    private val downloadEngine: DownloadEngine,
    private val preferences: ApomPreferences,
    private val waveformExtractor: WaveformExtractor,
) : ViewModel() {
    val playbackState = playbackController.state
    val progressState: StateFlow<PlaybackProgress> = playbackController.progressState
    val sleepTimerRemainingMs: StateFlow<Long?> = playbackController.sleepTimerRemainingMs
    val sleepTimerEndOfTrack: StateFlow<Boolean> = playbackController.sleepTimerEndOfTrack
    val playbackSpeed: StateFlow<Float> = playbackController.playbackSpeed
    val playbackPitch: StateFlow<Float> = playbackController.playbackPitch
    val loopStartMs: StateFlow<Long?> = playbackController.loopStartMs
    val loopEndMs: StateFlow<Long?> = playbackController.loopEndMs

    // Real waveform envelope extracted off-main for local, saved, and cached online MP3 tracks!
    val waveformAmplitudes: StateFlow<List<Float>?> = playbackState
        .map { state ->
            val track = state.currentTrack
            val uri = state.activeMediaUri?.takeIf { it.isNotBlank() }
                ?: track?.localUri?.takeIf { it.isNotBlank() }
                ?: track?.downloadedPath?.takeIf { it.isNotBlank() }
            track?.id to uri
        }
        .distinctUntilChanged()
        .flatMapLatest { (trackId, uri) ->
            if (trackId == null || uri == null) {
                flowOf<List<Float>?>(null)
            } else {
                kotlinx.coroutines.flow.flow<List<Float>?> {
                    emit(null)
                    emit(waveformExtractor.extractForUri(uri, barCount = 56))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playlists: StateFlow<List<Playlist>> = apomRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val likeStatus: StateFlow<LikeStatus> = playbackState
        .flatMapLatest { state ->
            val id = state.currentTrack?.id ?: return@flatMapLatest flowOf(LikeStatus.NONE)
            apomRepository.observeLikeStatus(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LikeStatus.NONE)

    val downloadState: StateFlow<DownloadState> = playbackState
        .flatMapLatest { state ->
            val id = state.currentTrack?.id ?: return@flatMapLatest flowOf(DownloadState.NOT_DOWNLOADED)
            apomRepository.observeDownloadState(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadState.NOT_DOWNLOADED)

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _lyricsMode = MutableStateFlow(LyricsDisplayMode.BILINGUAL_FA)
    val lyricsMode: StateFlow<LyricsDisplayMode> = _lyricsMode.asStateFlow()

    private val _translationLanguage = MutableStateFlow(TranslationLanguage.PERSIAN)
    val translationLanguage: StateFlow<TranslationLanguage> = _translationLanguage.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collect {
                _lyricsMode.value = it.lyricsDisplayMode
                val prevLang = _translationLanguage.value
                _translationLanguage.value = it.translationLanguage
                val data = _lyricsState.value.data
                if (prevLang != it.translationLanguage && data != null) {
                    ensureTranslation(data, it.translationLanguage)
                }
            }
        }
    }

    fun togglePlayPause() = playbackController.togglePlayPause()
    fun seekTo(fraction: Float) = playbackController.seekTo(fraction)
    fun seekToMs(ms: Long) = playbackController.seekToMs(ms)
    fun skipNext() = playbackController.skipNext()
    fun skipPrevious() = playbackController.skipPrevious()
    fun playQueueIndex(index: Int) = playbackController.playQueueIndex(index)
    fun playNext(track: Track) = playbackController.playNext(track)
    fun addToQueue(track: Track) = playbackController.addToQueue(track)
    fun moveQueueItem(from: Int, to: Int) = playbackController.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = playbackController.removeQueueItem(index)
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun cycleRepeatMode() = playbackController.cycleRepeatMode()
    fun startSleepTimerMinutes(minutes: Int) = playbackController.startSleepTimerMinutes(minutes)
    fun startSleepTimerEndOfTrack() = playbackController.startSleepTimerEndOfTrack()
    fun cancelSleepTimer() = playbackController.cancelSleepTimer()
    fun setPlaybackSpeed(speed: Float) = playbackController.setPlaybackSpeed(speed)
    fun setPlaybackPitch(pitch: Float) = playbackController.setPlaybackPitch(pitch)
    fun resetSpeedAndPitch() = playbackController.resetSpeedAndPitch()
    fun setLoopPointA() = playbackController.setLoopPointA()
    fun setLoopPointB() = playbackController.setLoopPointB()
    fun clearLoop() = playbackController.clearLoop()

    fun toggleLike(target: LikeStatus) {
        val track = playbackState.value.currentTrack ?: return
        val next = if (likeStatus.value == target) LikeStatus.NONE else target
        viewModelScope.launch {
            apomRepository.setLikeStatus(track, next)
        }
    }

    fun blockArtistAndSkip(artistName: String) {
        viewModelScope.launch {
            preferences.blockArtist(artistName)
            if (playbackState.value.currentTrack?.artist.equals(artistName, ignoreCase = true)) {
                playbackController.skipNext()
            }
        }
    }

    fun downloadCurrentTrack(format: DownloadFormat) {
        val track = playbackState.value.currentTrack ?: return
        viewModelScope.launch { downloadEngine.enqueueDownload(track, formatOverride = format) }
    }

    fun addCurrentTrackToPlaylist(playlistId: String) {
        val track = playbackState.value.currentTrack ?: return
        viewModelScope.launch { apomRepository.addTrackToPlaylist(playlistId, track) }
    }

    fun createPlaylistAndAdd(title: String) {
        val track = playbackState.value.currentTrack ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            val id = apomRepository.createLocalPlaylist(title)
            apomRepository.addTrackToPlaylist(id, track)
        }
    }

    fun loadLyricsForCurrentTrack() {
        val track = playbackState.value.currentTrack ?: return
        viewModelScope.launch {
            _lyricsState.value = LyricsUiState(isLoading = true)
            lyricsRepository.getLyrics(track)
                .onSuccess { data ->
                    _lyricsState.value = LyricsUiState(data = data)
                    if (_lyricsMode.value != LyricsDisplayMode.ORIGINAL) {
                        ensureTranslation(data)
                    }
                }
                .onFailure { err ->
                    _lyricsState.value = LyricsUiState(error = err.message ?: "Lyrics unavailable")
                }
        }
    }

    fun cycleLyricsMode() {
        val next = when (_lyricsMode.value) {
            LyricsDisplayMode.ORIGINAL -> LyricsDisplayMode.BILINGUAL_FA
            LyricsDisplayMode.BILINGUAL_FA -> LyricsDisplayMode.PERSIAN_ONLY
            LyricsDisplayMode.PERSIAN_ONLY -> LyricsDisplayMode.ORIGINAL
        }
        _lyricsMode.value = next
        viewModelScope.launch {
            preferences.setLyricsDisplayMode(next)
            val data = _lyricsState.value.data
            if (next != LyricsDisplayMode.ORIGINAL && data != null) {
                ensureTranslation(data)
            }
        }
    }

    private suspend fun ensureTranslation(
        data: LyricsData,
        language: TranslationLanguage = _translationLanguage.value,
    ) {
        if (language == TranslationLanguage.OFF) return
        _lyricsState.update { it.copy(isTranslating = true) }
        lyricsRepository.ensureTranslation(data, targetLanguageOverride = language)
            .onSuccess { translated ->
                _lyricsState.update { it.copy(data = translated, isTranslating = false) }
            }
            .onFailure {
                _lyricsState.update { it.copy(isTranslating = false) }
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onClose: () -> Unit,
    onOpenAudioTune: () -> Unit,
    onOpenArtist: (String) -> Unit,
    playerReveal: Animatable<Float, AnimationVector1D>? = null,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.playbackState.collectAsState()
    val likeStatus by viewModel.likeStatus.collectAsState()
    val downloadState by viewModel.downloadState.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val lyricsMode by viewModel.lyricsMode.collectAsState()
    val translationLanguage by viewModel.translationLanguage.collectAsState()
    val waveformAmplitudes by viewModel.waveformAmplitudes.collectAsState()
    val sleepTimerRemainingMs by viewModel.sleepTimerRemainingMs.collectAsState()
    val sleepTimerEndOfTrack by viewModel.sleepTimerEndOfTrack.collectAsState()
    val playbackSpeed by viewModel.playbackSpeed.collectAsState()
    val playbackPitch by viewModel.playbackPitch.collectAsState()
    val loopStartMs by viewModel.loopStartMs.collectAsState()
    val loopEndMs by viewModel.loopEndMs.collectAsState()

    val track = state.currentTrack
    val context = LocalContext.current
    val view = LocalView.current

    var showLyricsDrawer by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSpeedLoopSheet by remember { mutableStateOf(false) }
    var storyLine by remember { mutableStateOf<LyricLine?>(null) }

    BackHandler(enabled = showLyricsDrawer || showQueueSheet) {
        if (showLyricsDrawer) showLyricsDrawer = false
        else showQueueSheet = false
    }

    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(600f) }
    val dismissThresholdPx = with(density) { 125.dp.toPx() }
    val fallbackReveal = remember { Animatable(1f) }
    val activeReveal = playerReveal ?: fallbackReveal
    // Single source of truth for BOTH drawers (0f = completely closed/unmounted, 1f = fully open at y=0).
    // ZERO duplicate inner drawerDragY -> mathematically IMPOSSIBLE to get stuck offscreen or blink!
    val lyricsReveal = remember { Animatable(0f) }
    val mixReveal = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(showLyricsDrawer) {
        val target = if (showLyricsDrawer) 1f else 0f
        if (kotlin.math.abs(lyricsReveal.value - target) > 0.005f) {
            if (showLyricsDrawer) {
                lyricsReveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 320f))
            } else {
                lyricsReveal.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
            }
        }
    }

    LaunchedEffect(showQueueSheet) {
        val target = if (showQueueSheet) 1f else 0f
        if (kotlin.math.abs(mixReveal.value - target) > 0.005f) {
            if (showQueueSheet) {
                mixReveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 320f))
            } else {
                mixReveal.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
            }
        }
    }

    val extractedColor = rememberArtworkAccentColor(
        artworkUrl = track?.artworkUrl,
        fallback = Color(0xFF1F222A),
    )
    val animatedBgTop by animateColorAsState(
        targetValue = extractedColor,
        animationSpec = tween(550),
        label = "player_bg_top",
    )
    val rawWaveColor = rememberArtworkWaveColor(
        artworkUrl = track?.artworkUrl,
        fallback = Color.White,
    )
    val animatedWaveColor by animateColorAsState(
        targetValue = rawWaveColor,
        animationSpec = tween(550),
        label = "player_wave_color",
    )

    // Smooth circular artwork zoom-in while playing (Apple Music / modern player feel)
    val artworkScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1.0f else 0.88f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 240f),
        label = "artwork_playing_scale",
    )
    val likeScale by animateFloatAsState(
        targetValue = if (likeStatus == LikeStatus.LIKED) 1.2f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 420f),
        label = "like_bounce",
    )

    // Only fetch lyrics when opening for a track whose lyrics are NOT already loaded (prevents reload flash!).
    LaunchedEffect(showLyricsDrawer, track?.id) {
        if (showLyricsDrawer && track != null && lyricsState.data?.trackId != track.id) {
            viewModel.loadLyricsForCurrentTrack()
        }
    }

    if (showMoreMenu && track != null) {
        TrackActionSheet(
            track = track,
            onDismiss = { showMoreMenu = false },
            onPlayNext = { viewModel.playNext(track) },
            onAddToQueue = { viewModel.addToQueue(track) },
            onSaveToPlaylist = { showPlaylistSheet = true },
            onLike = { viewModel.toggleLike(LikeStatus.LIKED) },
            onDislike = { viewModel.toggleLike(LikeStatus.DISLIKED) },
            onDownload = { showDownloadSheet = true },
            onGoToArtist = {
                onClose()
                onOpenArtist(track.artist)
            },
            onBlockArtist = { viewModel.blockArtistAndSkip(track.artist) },
        )
    }

    if (showDownloadSheet && track != null) {
        DownloadOptionsSheet(
            track = track,
            onDismiss = { showDownloadSheet = false },
            onSelectFormat = { viewModel.downloadCurrentTrack(it) },
        )
    }

    if (showPlaylistSheet && track != null) {
        PlaylistPickerSheet(
            playlists = playlists,
            onDismiss = { showPlaylistSheet = false },
            onSelectPlaylist = {
                viewModel.addCurrentTrackToPlaylist(it.id)
                showPlaylistSheet = false
            },
            onCreateNew = { name ->
                viewModel.createPlaylistAndAdd(name)
                showPlaylistSheet = false
            },
        )
    }

    if (storyLine != null && track != null) {
        LyricsStoryCardDialog(
            track = track,
            line = storyLine!!,
            accentColor = animatedBgTop,
            onDismiss = { storyLine = null },
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            remainingMs = sleepTimerRemainingMs,
            endOfTrack = sleepTimerEndOfTrack,
            onSelectMinutes = { mins ->
                ApomHaptics.confirm(view)
                viewModel.startSleepTimerMinutes(mins)
                showSleepSheet = false
            },
            onSelectEndOfTrack = {
                ApomHaptics.confirm(view)
                viewModel.startSleepTimerEndOfTrack()
                showSleepSheet = false
            },
            onCancel = {
                ApomHaptics.lightTick(view)
                viewModel.cancelSleepTimer()
                showSleepSheet = false
            },
            onDismiss = { showSleepSheet = false },
        )
    }

    if (showSpeedLoopSheet) {
        SpeedAndLoopSheet(
            speed = playbackSpeed,
            pitch = playbackPitch,
            loopStartMs = loopStartMs,
            loopEndMs = loopEndMs,
            onSpeedChange = viewModel::setPlaybackSpeed,
            onPitchChange = viewModel::setPlaybackPitch,
            onResetSpeedPitch = {
                ApomHaptics.lightTick(view)
                viewModel.resetSpeedAndPitch()
            },
            onSetA = {
                ApomHaptics.thresholdCross(view)
                viewModel.setLoopPointA()
            },
            onSetB = {
                ApomHaptics.confirm(view)
                viewModel.setLoopPointB()
            },
            onClearLoop = {
                ApomHaptics.lightTick(view)
                viewModel.clearLoop()
            },
            onDismiss = { showSpeedLoopSheet = false },
        )
    }

    val showLyricsOverlay by remember {
        derivedStateOf { showLyricsDrawer || lyricsReveal.value > 0.001f }
    }
    val showQueueOverlay by remember {
        derivedStateOf { showQueueSheet || mixReveal.value > 0.001f }
    }

    // All drag math runs strictly inside graphicsLayer -> ZERO recompositions at 120Hz!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(showLyricsDrawer, showQueueSheet, screenHeightPx) {
                if (!showLyricsDrawer && !showQueueSheet) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                when {
                                    mixReveal.value > 0.18f -> {
                                        showQueueSheet = true
                                        mixReveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 340f))
                                    }
                                    mixReveal.value > 0f -> {
                                        mixReveal.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                                    }
                                    (1f - activeReveal.value) * screenHeightPx > dismissThresholdPx -> {
                                        onClose()
                                    }
                                    activeReveal.value < 1f -> {
                                        activeReveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                if (activeReveal.value < 1f) {
                                    activeReveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                                }
                                if (!showQueueSheet && mixReveal.value > 0f) {
                                    mixReveal.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                                }
                            }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                if (mixReveal.value > 0f || (activeReveal.value >= 0.999f && dragAmount < 0f)) {
                                    // 1:1 finger-tracked Mix drawer reveal!
                                    val next = (mixReveal.value - dragAmount / screenHeightPx).coerceIn(0f, 1f)
                                    mixReveal.snapTo(next)
                                } else {
                                    val next = (activeReveal.value - dragAmount / screenHeightPx).coerceIn(0f, 1f)
                                    activeReveal.snapTo(next)
                                }
                            }
                        },
                    )
                }
            },
    ) {
        // Zero-shader-cost pre-blurred artwork backdrop (rock-solid 120Hz even during drag!)
        BlurredArtworkBackground(
            artworkUrl = track?.artworkUrl,
            fallbackBrush = Brush.verticalGradient(colors = listOf(animatedBgTop, Color(0xFF0A0B0F))),
            overlayBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.35f),
                    Color.Black.copy(alpha = 0.58f),
                    Color(0xFF090A0D).copy(alpha = 0.90f),
                ),
            ),
            blurRadius = 6,
            crossfadeMs = 420,
            animateDrift = state.isPlaying,
            modifier = Modifier.fillMaxSize(),
        )

        // Main player body morphs smoothly upward when Lyrics/Up Next opens, and glides right back IN
        // 1:1 behind the drawer from the EXACT SAME reveal value (ZERO blink, ZERO flash!).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .graphicsLayer {
                    val combinedMorph = maxOf(lyricsReveal.value, mixReveal.value).coerceIn(0f, 1f)
                    translationY = -200f * combinedMorph
                    alpha = (1f - combinedMorph * 1.15f).coerceIn(0f, 1f)
                },
        ) {
            // Top bar: chevron | subtle source label | 3-dot More menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize player",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Text(
                    text = if (state.isRadioLoading) "LOADING MIX..." else state.activeSourceLabel.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
                IconButton(onClick = { showMoreMenu = true }, enabled = track != null) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Track options",
                        tint = Color.White,
                    )
                }
            }

    // Direction of track switch (+1 = Next/slide left, -1 = Previous/slide right)
    var trackSwitchDirection by remember { mutableIntStateOf(1) }

    // Large centered circular album artwork that tracks your finger 1:1 and slides out the OLD cover
    // cleanly while bringing in the NEW cover in the exact direction you swiped/tapped!
    SwipeableCircularArtwork(
        track = track,
        direction = trackSwitchDirection,
        artworkScale = artworkScale,
        onSwipeNext = {
            trackSwitchDirection = 1
            viewModel.skipNext()
        },
        onSwipePrevious = {
            trackSwitchDirection = -1
            viewModel.skipPrevious()
        },
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
    )

    Spacer(Modifier.height(14.dp))

    // Smoothly synchronized Title + Artist transition matching the artwork swipe direction
    AnimatedContent(
        targetState = track,
        contentKey = { it?.id ?: "empty" },
        transitionSpec = {
            val dir = trackSwitchDirection
            (slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { (it / 7) * dir } +
                fadeIn(tween(220, easing = FastOutSlowInEasing))) togetherWith
                (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -(it / 7) * dir } +
                    fadeOut(tween(140)))
        },
        label = "player_title_artist_transition",
    ) { displayTrack ->
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = displayTrack?.title ?: "Nothing playing",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = displayTrack?.artist ?: "Pick a song from Feed or Local",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = displayTrack != null && !displayTrack.artist.equals("Unknown Artist", true)) {
                        if (displayTrack != null) {
                            onClose()
                            onOpenArtist(displayTrack.artist)
                        }
                    },
            )
        }
    }

            Spacer(Modifier.height(18.dp))

            // Scrollable Action Pills Row (matching reference screenshot style!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Combined [Like | Dislike] pill
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.13f),
                ) {
                    Row(
                        modifier = Modifier.height(40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    ApomHaptics.toggle(view, likeStatus != LikeStatus.LIKED)
                                    viewModel.toggleLike(LikeStatus.LIKED)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (likeStatus == LikeStatus.LIKED) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                                contentDescription = "Like",
                                tint = Color.White,
                                modifier = Modifier
                                    .size(18.dp)
                                    .scale(likeScale),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (likeStatus == LikeStatus.LIKED) "Liked" else "Like",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                        VerticalDivider(
                            modifier = Modifier.height(20.dp),
                            color = Color.White.copy(alpha = 0.22f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    ApomHaptics.toggle(view, likeStatus != LikeStatus.DISLIKED)
                                    viewModel.toggleLike(LikeStatus.DISLIKED)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (likeStatus == LikeStatus.DISLIKED) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                                contentDescription = "Dislike",
                                tint = if (likeStatus == LikeStatus.DISLIKED) Color(0xFFFFB4AB) else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                PlayerActionPill(
                    icon = Icons.Rounded.Lyrics,
                    label = "Lyrics",
                    onClick = { showLyricsDrawer = true },
                )

                if (track != null && track.sourceType == SourceType.ONLINE) {
                    PlayerActionPill(
                        icon = if (downloadState == DownloadState.DOWNLOADED) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        label = when (downloadState) {
                            DownloadState.DOWNLOADED -> "Saved"
                            DownloadState.QUEUED, DownloadState.DOWNLOADING -> "Saving..."
                            else -> "Save"
                        },
                        enabled = downloadState == DownloadState.NOT_DOWNLOADED,
                        onClick = { showDownloadSheet = true },
                    )
                }

                PlayerActionPill(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = "Playlist",
                    enabled = track != null,
                    onClick = { showPlaylistSheet = true },
                )

                PlayerActionPill(
                    icon = Icons.Rounded.Tune,
                    label = "Audio",
                    onClick = onOpenAudioTune,
                )

                val sleepActive = sleepTimerRemainingMs != null || sleepTimerEndOfTrack
                val sleepLabel = when {
                    sleepTimerEndOfTrack -> "End"
                    sleepTimerRemainingMs != null -> {
                        val secs = ((sleepTimerRemainingMs ?: 0L) / 1000L).coerceAtLeast(0L)
                        "${secs / 60}:${"%02d".format(secs % 60)}"
                    }
                    else -> "Sleep"
                }
                PlayerActionPill(
                    icon = Icons.Rounded.Bedtime,
                    label = sleepLabel,
                    onClick = {
                        ApomHaptics.softTap(view)
                        showSleepSheet = true
                    },
                    highlighted = sleepActive,
                )

                val speedLoopActive = playbackSpeed != 1.0f || playbackPitch != 1.0f || (loopStartMs != null && loopEndMs != null)
                val speedLoopLabel = when {
                    loopStartMs != null && loopEndMs != null -> "A-B"
                    playbackSpeed != 1.0f -> "${"%.2f".format(playbackSpeed).trimEnd('0').trimEnd('.')}x"
                    else -> "Speed"
                }
                PlayerActionPill(
                    icon = Icons.Rounded.Speed,
                    label = speedLoopLabel,
                    onClick = {
                        ApomHaptics.softTap(view)
                        showSpeedLoopSheet = true
                    },
                    highlighted = speedLoopActive,
                )

                if (track != null && track.sourceType != SourceType.LOCAL) {
                    val useDeezerLink = LocalUseDeezerShareLink.current
                    PlayerActionPill(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        onClick = {
                            val link = buildTrackShareLink(
                                trackId = track.id,
                                title = track.title,
                                artist = track.artist,
                                useDeezerLink = useDeezerLink,
                            )
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "${track.title} • ${track.artist}\n$link")
                            }
                            context.startActivity(Intent.createChooser(share, "Share track link"))
                        },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Our signature WavySeekBar + real audio waveform for local/saved tracks!
            IsolatedPlayerSeekBar(
                progressFlow = viewModel.progressState,
                isPlaying = state.isPlaying,
                waveColor = animatedWaveColor,
                waveformAmplitudes = waveformAmplitudes,
                onSeek = viewModel::seekTo,
            )

            Spacer(Modifier.height(14.dp))

            // Transport row (large solid white Play/Pause circle like reference screenshot!)
            val shuffleTint by animateColorAsState(
                targetValue = if (state.shuffleEnabled) Color.White else Color.White.copy(alpha = 0.55f),
                animationSpec = tween(220),
                label = "shuffle_tint",
            )
            val repeatTint by animateColorAsState(
                targetValue = if (state.repeatMode != RepeatMode.OFF) Color.White else Color.White.copy(alpha = 0.55f),
                animationSpec = tween(220),
                label = "repeat_tint",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::toggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = shuffleTint,
                        modifier = Modifier.size(24.dp),
                    )
                }
                IconButton(
                    onClick = {
                        ApomHaptics.lightTick(view)
                        trackSwitchDirection = -1
                        viewModel.skipPrevious()
                    },
                    modifier = Modifier.size(54.dp),
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
                FilledIconButton(
                    onClick = {
                        ApomHaptics.confirm(view)
                        viewModel.togglePlayPause()
                    },
                    modifier = Modifier.size(76.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF101218),
                    ),
                ) {
                    AnimatedContent(
                        targetState = Pair(state.isBuffering, state.isPlaying),
                        transitionSpec = {
                            (scaleIn(spring(stiffness = 450f), initialScale = 0.7f) + fadeIn(tween(120))) togetherWith
                                (scaleOut(tween(100), targetScale = 0.7f) + fadeOut(tween(100)))
                        },
                        label = "play_pause_morph",
                    ) { (buffering, playing) ->
                        if (buffering) {
                            ApomWavyLoader(
                                color = Color(0xFF101218),
                                trackColor = Color(0xFF101218).copy(alpha = 0.16f),
                                size = 32.dp,
                                strokeWidth = 3.0.dp,
                                waves = 7,
                            )
                        } else {
                            Icon(
                                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playing) "Pause" else "Play",
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        ApomHaptics.lightTick(view)
                        trackSwitchDirection = 1
                        viewModel.skipNext()
                    },
                    modifier = Modifier.size(54.dp),
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = viewModel::cycleRepeatMode) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat mode",
                        tint = repeatTint,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF3A1A1A).copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFFDAD6),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Bottom Swipe-Up handle for Up Next queue
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showQueueSheet = true }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.34f)),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = track?.let { "${it.title} Mix" } ?: "Up Next",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Single-Animatable Full-Screen Lyrics Drawer (0f = unmounted, 1f = fully open -> ZERO stuck blank blur!)
        if (showLyricsOverlay) {
            FullScreenLyricsDrawer(
                track = track,
                isPlaying = state.isPlaying,
                accentBg = animatedBgTop,
                reveal = lyricsReveal,
                progressFlow = viewModel.progressState,
                lyricsState = lyricsState,
                displayMode = lyricsMode,
                targetLanguage = translationLanguage,
                onTogglePlay = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onSeekToLine = viewModel::seekToMs,
                onCycleMode = viewModel::cycleLyricsMode,
                onShareLine = { storyLine = it },
                onClose = { showLyricsDrawer = false },
            )
        }
        // Single-Animatable Full-Screen Up Next Queue Drawer (0f = unmounted, 1f = fully open -> ZERO stuck blur or blink!)
        if (showQueueOverlay) {
            FullScreenUpNextDrawer(
                track = track,
                isPlaying = state.isPlaying,
                accentBg = animatedBgTop,
                reveal = mixReveal,
                queue = state.queue,
                currentIndex = state.currentIndex,
                onTogglePlay = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onSelectIndex = { idx ->
                    viewModel.playQueueIndex(idx)
                    showQueueSheet = false
                },
                onMoveUp = { idx -> viewModel.moveQueueItem(idx, idx - 1) },
                onMoveDown = { idx -> viewModel.moveQueueItem(idx, idx + 1) },
                onRemove = { idx -> viewModel.removeQueueItem(idx) },
                onClose = { showQueueSheet = false },
            )
        }
    }
}

@Composable
private fun PlayerActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (highlighted) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.13f),
    ) {
        Row(
            modifier = Modifier
                .height(40.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
            )
        }
    }
}

@Composable
private fun SwipeableCircularArtwork(
    track: Track?,
    direction: Int,
    artworkScale: Float,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swipeOffsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val flightState = LocalSharedArtworkFlight.current
    var crossedThreshold by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .zIndex(2f)
            .pointerInput(track?.id) {
                detectHorizontalDragGestures(
                    onDragStart = { crossedThreshold = false },
                    onDragEnd = {
                        scope.launch {
                            when {
                                swipeOffsetX.value < -110f -> {
                                    ApomHaptics.confirm(view)
                                    onSwipeNext()
                                    swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 360f))
                                }
                                swipeOffsetX.value > 110f -> {
                                    ApomHaptics.confirm(view)
                                    onSwipePrevious()
                                    swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 360f))
                                }
                                else -> swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.80f, stiffness = 420f))
                            }
                            crossedThreshold = false
                        }
                    },
                    onDragCancel = {
                        crossedThreshold = false
                        scope.launch { swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.80f, stiffness = 420f)) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            // Subtle physical resistance as you drag left/right
                            val next = (swipeOffsetX.value + dragAmount * 0.9f).coerceIn(-360f, 360f)
                            val nowCrossed = kotlin.math.abs(next) >= 110f
                            if (nowCrossed && !crossedThreshold) {
                                crossedThreshold = true
                                ApomHaptics.thresholdCross(view)
                            } else if (!nowCrossed && crossedThreshold) {
                                crossedThreshold = false
                            }
                            swipeOffsetX.snapTo(next)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = track,
            contentKey = { it?.id ?: "empty" },
            contentAlignment = Alignment.Center,
            transitionSpec = {
                val dir = direction
                ((slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 340f)) { (it * 0.55f).toInt() * dir } +
                    scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.92f) +
                    fadeIn(tween(220, easing = FastOutSlowInEasing))) togetherWith
                    (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -(it * 0.55f).toInt() * dir } +
                        scaleOut(tween(200, easing = FastOutSlowInEasing), targetScale = 0.90f) +
                        fadeOut(tween(180, easing = FastOutSlowInEasing))))
                    .using(SizeTransform(clip = false))
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val ox = swipeOffsetX.value
                    translationX = ox
                    rotationZ = (ox / 1200f) * 5.5f
                    scaleX = artworkScale
                    scaleY = artworkScale
                },
            label = "track_artwork_swipe",
        ) { displayTrack ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                TrackArtwork(
                    artworkUrl = displayTrack?.artworkUrl,
                    contentDescription = displayTrack?.title ?: "Album art",
                    isCircular = true,
                    decodeSizePx = 512,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .aspectRatio(1f)
                        .trackArtworkBounds { rect ->
                            if (displayTrack?.id == track?.id) {
                                flightState.registerTarget(rect)
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun IsolatedPlayerSeekBar(
    progressFlow: StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    waveColor: Color,
    waveformAmplitudes: List<Float>? = null,
    onSeek: (Float) -> Unit,
) {
    val progress by progressFlow.collectAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        WavySeekBar(
            progress = progress.progress,
            isPlaying = isPlaying,
            onSeek = onSeek,
            activeColor = waveColor,
            trackColor = waveColor.copy(alpha = 0.24f),
            waveformAmplitudes = waveformAmplitudes,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(progress.positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
            )
            Text(
                text = formatDuration(progress.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun FullScreenLyricsDrawer(
    track: Track?,
    isPlaying: Boolean,
    accentBg: Color,
    reveal: Animatable<Float, AnimationVector1D>,
    progressFlow: StateFlow<PlaybackProgress>,
    lyricsState: LyricsUiState,
    displayMode: LyricsDisplayMode,
    targetLanguage: TranslationLanguage,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToLine: (Long) -> Unit,
    onCycleMode: () -> Unit,
    onShareLine: (LyricLine) -> Unit,
    onClose: () -> Unit,
) {
    val progress by progressFlow.collectAsState()
    val context = LocalContext.current
    val hasAnyTranslation = remember(lyricsState.data) {
        lyricsState.data?.lines?.any { !it.persianTranslation.isNullOrBlank() } == true
    }
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(600f) }
    val dismissThresholdPx = with(density) { 110.dp.toPx() }
    val scope = rememberCoroutineScope()

    val dragModifier = Modifier.pointerInput(screenHeightPx) {
        detectVerticalDragGestures(
            onDragEnd = {
                scope.launch {
                    if ((1f - reveal.value) * screenHeightPx > dismissThresholdPx) {
                        onClose()
                    } else {
                        reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                    }
                }
            },
            onDragCancel = {
                scope.launch {
                    reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                }
            },
            onVerticalDrag = { change, dragAmount ->
                change.consume()
                scope.launch {
                    val next = (reveal.value - dragAmount / screenHeightPx).coerceIn(0f, 1f)
                    reveal.snapTo(next)
                }
            },
        )
    }

    val drawerNestedScroll = remember(scope, dismissThresholdPx, screenHeightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val pulledPx = (1f - reveal.value) * screenHeightPx
                if (available.y < 0f && pulledPx > 0f) {
                    val newPulled = (pulledPx + available.y).coerceAtLeast(0f)
                    val consumedY = newPulled - pulledPx
                    scope.launch { reveal.snapTo((1f - newPulled / screenHeightPx).coerceIn(0f, 1f)) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val next = (reveal.value - available.y / screenHeightPx).coerceIn(0f, 1f)
                    scope.launch { reveal.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val pulledPx = (1f - reveal.value) * screenHeightPx
                if (pulledPx > 0f) {
                    if (pulledPx > dismissThresholdPx || available.y > 1400f) {
                        onClose()
                    } else {
                        reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Solid blurred backdrop lives INSIDE the sliding card itself — driven 1:1 by the single reveal Animatable!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val y = screenHeightPx * (1f - reveal.value)
                translationY = y
                val cornerFrac = (y / (dismissThresholdPx * 0.8f)).coerceIn(0f, 1f)
                val cornerPx = 28f * cornerFrac * density.density
                shape = RoundedCornerShape(
                    topStart = (cornerPx / density.density).dp,
                    topEnd = (cornerPx / density.density).dp,
                )
                clip = y > 0.5f
            },
    ) {
        BlurredArtworkBackground(
            artworkUrl = track?.artworkUrl,
            fallbackBrush = Brush.verticalGradient(listOf(accentBg, Color(0xFF0B0C10))),
            overlayBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.45f),
                    Color.Black.copy(alpha = 0.62f),
                    Color(0xFF0B0C10).copy(alpha = 0.90f),
                ),
            ),
            blurRadius = 6,
            crossfadeMs = 360,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Compact mini-player attached directly above the rounded sheet (moves down with the sheet!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(dragModifier)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    artworkUrl = track?.artworkUrl,
                    contentDescription = track?.title ?: "Art",
                    isCircular = true,
                    decodeSizePx = 120,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onSkipPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White)
                }
                IconButton(onClick = onTogglePlay) {
                    Crossfade(targetState = isPlaying, animationSpec = tween(150), label = "lyrics_mini_play") { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onSkipNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
                }
            }

            // Rounded Lyrics sheet attached flush underneath the mini-player header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds(),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = Color.Black.copy(alpha = 0.30f),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(drawerNestedScroll),
                ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Generous draggable top handle + title bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(dragModifier),
                        ) {
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .width(44.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.42f)),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Lyrics",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (targetLanguage != TranslationLanguage.OFF && hasAnyTranslation) {
                                        Surface(
                                            onClick = onCycleMode,
                                            shape = CircleShape,
                                            color = Color.White.copy(alpha = 0.14f),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.Translate, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = when (displayMode) {
                                                        LyricsDisplayMode.ORIGINAL -> "Original"
                                                        LyricsDisplayMode.BILINGUAL_FA -> "Both"
                                                        LyricsDisplayMode.PERSIAN_ONLY -> targetLanguage.nativeLabel
                                                    },
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = onClose) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close lyrics", tint = Color.White)
                                    }
                                }
                            }
                        }

                        when {
                            lyricsState.isLoading -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    ApomWavyLoader(color = Color.White, size = 48.dp)
                                }
                            }
                            lyricsState.data == null || lyricsState.data.lines.isEmpty() -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = lyricsState.error ?: "No lyrics found for this song yet.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.72f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(32.dp),
                                    )
                                }
                            }
                            else -> {
                                val lines = lyricsState.data.lines
                                val activeIndex = if (lyricsState.data.isSynced) {
                                    lines.indexOfLast { it.timeMs <= progress.positionMs + 250L }.coerceAtLeast(0)
                                } else -1
                                val listState = rememberLazyListState()
                                val haptics = LocalHapticFeedback.current
                                // Detect ONLY real finger drags (programmatic animateScrollBy NEVER triggers DragInteraction!).
                                var userDragging by remember { mutableStateOf(false) }
                                var dragResumeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                                // Start immediately visible (alpha = 1f) so lyrics NEVER get stuck blank/black!
                                var hasPositionedOnOpen by remember(track?.id, lyricsState.data.trackId) { mutableStateOf(false) }
                                var lyricsContentAlpha by remember(track?.id, lyricsState.data.trackId) { mutableFloatStateOf(1f) }
                                val animatedContentAlpha by animateFloatAsState(
                                    targetValue = lyricsContentAlpha,
                                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                    label = "lyrics_open_fade",
                                )

                                LaunchedEffect(listState) {
                                    listState.interactionSource.interactions.collect { interaction ->
                                        when (interaction) {
                                            is DragInteraction.Start -> {
                                                dragResumeJob?.cancel()
                                                userDragging = true
                                            }
                                            is DragInteraction.Stop, is DragInteraction.Cancel -> {
                                                dragResumeJob?.cancel()
                                                dragResumeJob = scope.launch {
                                                    delay(2600L)
                                                    userDragging = false
                                                }
                                            }
                                        }
                                    }
                                }

                                // 1. On open (once viewport is actually measured!), land IMMEDIATELY on the active line and fade in smoothly.
                                LaunchedEffect(track?.id, lyricsState.data.trackId, lines.size) {
                                    if (!hasPositionedOnOpen && activeIndex >= 0) {
                                        val viewportHeight = snapshotFlow {
                                            listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
                                        }.first { it > 0 }
                                        runCatching {
                                            listState.scrollToItem(
                                                index = activeIndex,
                                                scrollOffset = -(viewportHeight * 0.34f).toInt(),
                                            )
                                        }
                                        hasPositionedOnOpen = true
                                        lyricsContentAlpha = 1f
                                    } else {
                                        lyricsContentAlpha = 1f
                                    }
                                }

                                // 2. After initial positioning, smoothly glide to each newly active line unless the user is dragging.
                                LaunchedEffect(activeIndex, userDragging, hasPositionedOnOpen) {
                                    if (!hasPositionedOnOpen || activeIndex < 0 || userDragging) return@LaunchedEffect
                                    val layout = listState.layoutInfo
                                    val viewportHeight = (layout.viewportEndOffset - layout.viewportStartOffset)
                                    if (viewportHeight <= 0) return@LaunchedEffect
                                    val targetY = layout.viewportStartOffset + viewportHeight * 0.38f
                                    val visibleItem = layout.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                                    if (visibleItem != null) {
                                        val itemCenter = visibleItem.offset + visibleItem.size / 2f
                                        val delta = itemCenter - targetY
                                        if (kotlin.math.abs(delta) > 6f) {
                                            listState.animateScrollBy(
                                                value = delta,
                                                animationSpec = tween(
                                                    durationMillis = 650,
                                                    easing = FastOutSlowInEasing,
                                                ),
                                            )
                                        }
                                    } else {
                                        runCatching {
                                            listState.animateScrollToItem(
                                                index = activeIndex,
                                                scrollOffset = -(viewportHeight * 0.34f).toInt(),
                                            )
                                        }
                                    }
                                }

                                // Seamless alpha fade mask (zero dark band or sharp horizontal line!)
                                val fadeMaskBrush = remember {
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.10f to Color.Black,
                                        0.82f to Color.Black,
                                        1.0f to Color.Transparent,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = animatedContentAlpha
                                            compositingStrategy = CompositingStrategy.Offscreen
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(brush = fadeMaskBrush, blendMode = BlendMode.DstIn)
                                        },
                                ) {
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 160.dp),
                                        verticalArrangement = Arrangement.spacedBy(24.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .navigationBarsPadding(),
                                    ) {
                                        itemsIndexed(lines) { index, line ->
                                            val isActive = index == activeIndex
                                            val distance = kotlin.math.abs(index - activeIndex)
                                            val targetAlpha = when {
                                                isActive -> 1.0f
                                                distance == 1 -> 0.56f
                                                distance == 2 -> 0.38f
                                                else -> 0.26f
                                            }
                                            val animatedTextColor by animateColorAsState(
                                                targetValue = Color.White.copy(alpha = targetAlpha),
                                                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                                                label = "lyric_color_$index",
                                            )
                                            val animatedScale by animateFloatAsState(
                                                targetValue = if (isActive) 1.03f else 0.96f,
                                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f),
                                                label = "lyric_scale_$index",
                                            )
                                            val animatedShiftY by animateFloatAsState(
                                                targetValue = if (isActive) -4f else 0f,
                                                animationSpec = spring(dampingRatio = 0.80f, stiffness = 240f),
                                                label = "lyric_shift_$index",
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                                        scaleX = animatedScale
                                                        scaleY = animatedScale
                                                        translationY = animatedShiftY
                                                    }
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        if (lyricsState.data.isSynced) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            dragResumeJob?.cancel()
                                                            userDragging = false
                                                            onSeekToLine(line.timeMs)
                                                        }
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                            ) {
                                                if (displayMode != LyricsDisplayMode.PERSIAN_ONLY || !hasAnyTranslation) {
                                                    Text(
                                                        text = line.text,
                                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = animatedTextColor,
                                                    )
                                                }
                                                if (targetLanguage != TranslationLanguage.OFF &&
                                                    displayMode != LyricsDisplayMode.ORIGINAL &&
                                                    !line.persianTranslation.isNullOrBlank()
                                                ) {
                                                    val dir = if (targetLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                                                        Text(
                                                            text = line.persianTranslation!!,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = animatedTextColor.copy(alpha = (animatedTextColor.alpha * 0.90f).coerceIn(0f, 1f)),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(top = 6.dp),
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

                    // Floating Share Story Card button on bottom-right
                    val activeLine = lyricsState.data?.lines?.let { lines ->
                        val idx = if (lyricsState.data.isSynced) {
                            lines.indexOfLast { it.timeMs <= progress.positionMs + 250L }.coerceAtLeast(0)
                        } else 0
                        lines.getOrNull(idx)
                    }
                    if (activeLine != null) {
                        FilledIconButton(
                            onClick = { onShareLine(activeLine) },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.White.copy(alpha = 0.18f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(20.dp)
                                .size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share lyric card")
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenUpNextDrawer(
    track: Track?,
    isPlaying: Boolean,
    accentBg: Color,
    reveal: Animatable<Float, AnimationVector1D>,
    queue: List<Track>,
    currentIndex: Int,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(600f) }
    val dismissThresholdPx = with(density) { 110.dp.toPx() }
    val scope = rememberCoroutineScope()

    val dragModifier = Modifier.pointerInput(screenHeightPx) {
        detectVerticalDragGestures(
            onDragEnd = {
                scope.launch {
                    if ((1f - reveal.value) * screenHeightPx > dismissThresholdPx) {
                        onClose()
                    } else {
                        reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                    }
                }
            },
            onDragCancel = {
                scope.launch {
                    reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                }
            },
            onVerticalDrag = { change, dragAmount ->
                change.consume()
                scope.launch {
                    val next = (reveal.value - dragAmount / screenHeightPx).coerceIn(0f, 1f)
                    reveal.snapTo(next)
                }
            },
        )
    }

    val drawerNestedScroll = remember(scope, dismissThresholdPx, screenHeightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val pulledPx = (1f - reveal.value) * screenHeightPx
                if (available.y < 0f && pulledPx > 0f) {
                    val newPulled = (pulledPx + available.y).coerceAtLeast(0f)
                    val consumedY = newPulled - pulledPx
                    scope.launch { reveal.snapTo((1f - newPulled / screenHeightPx).coerceIn(0f, 1f)) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val next = (reveal.value - available.y / screenHeightPx).coerceIn(0f, 1f)
                    scope.launch { reveal.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val pulledPx = (1f - reveal.value) * screenHeightPx
                if (pulledPx > 0f) {
                    if (pulledPx > dismissThresholdPx || available.y > 1400f) {
                        onClose()
                    } else {
                        reveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Solid blurred backdrop lives INSIDE the sliding card itself — driven 1:1 by the single reveal Animatable!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val y = screenHeightPx * (1f - reveal.value)
                translationY = y
                val cornerFrac = (y / (dismissThresholdPx * 0.8f)).coerceIn(0f, 1f)
                val cornerPx = 28f * cornerFrac * density.density
                shape = RoundedCornerShape(
                    topStart = (cornerPx / density.density).dp,
                    topEnd = (cornerPx / density.density).dp,
                )
                clip = y > 0.5f
            },
    ) {
        BlurredArtworkBackground(
            artworkUrl = track?.artworkUrl,
            fallbackBrush = Brush.verticalGradient(listOf(accentBg, Color(0xFF0B0C10))),
            overlayBrush = Brush.verticalGradient(
                listOf(
                    Color.Black.copy(alpha = 0.45f),
                    Color.Black.copy(alpha = 0.62f),
                    Color(0xFF0B0C10).copy(alpha = 0.90f),
                ),
            ),
            blurRadius = 6,
            crossfadeMs = 360,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Compact mini-player attached directly above the rounded sheet (moves down with the sheet!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(dragModifier)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    artworkUrl = track?.artworkUrl,
                    contentDescription = track?.title ?: "Art",
                    isCircular = true,
                    decodeSizePx = 120,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onSkipPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White)
                }
                IconButton(onClick = onTogglePlay) {
                    Crossfade(targetState = isPlaying, animationSpec = tween(150), label = "queue_mini_play") { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onSkipNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
                }
            }

            // Rounded Up Next sheet attached flush underneath the mini-player header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds(),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = Color.Black.copy(alpha = 0.30f),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(drawerNestedScroll),
                ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Draggable top handle & header bar (drag down to dismiss like YouTube Music)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(dragModifier),
                    ) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(44.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.42f)),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Up Next (${queue.size})",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                            IconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close queue", tint = Color.White)
                            }
                        }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                        itemsIndexed(queue, key = { idx, t -> "${t.id}_$idx" }, contentType = { _, _ -> "queue_track" }) { idx, item ->
                            val isCurrent = idx == currentIndex
                            val itemBg by animateColorAsState(
                                targetValue = if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                animationSpec = tween(220),
                                label = "queue_item_bg",
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(itemBg)
                                    .clickable { onSelectIndex(idx) }
                                    .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TrackArtwork(
                                    artworkUrl = item.artworkUrl,
                                    contentDescription = item.title,
                                    isCircular = true,
                                    decodeSizePx = 120,
                                    modifier = Modifier.size(46.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = item.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        ApomHaptics.lightTick(view)
                                        onMoveUp(idx)
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Move up",
                                        tint = Color.White.copy(alpha = if (idx > 0) 0.85f else 0.25f),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        ApomHaptics.lightTick(view)
                                        onMoveDown(idx)
                                    },
                                    enabled = idx < queue.lastIndex,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Move down",
                                        tint = Color.White.copy(alpha = if (idx < queue.lastIndex) 0.85f else 0.25f),
                                    )
                                }
                                if (queue.size > 1) {
                                    IconButton(
                                        onClick = {
                                            ApomHaptics.softTap(view)
                                            onRemove(idx)
                                        },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove from mix",
                                            tint = Color.White.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp),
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(
    remainingMs: Long?,
    endOfTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge)
            Text(
                text = if (endOfTrack) {
                    "Playback will pause softly when this song ends."
                } else if (remainingMs != null) {
                    val secs = (remainingMs / 1000L).coerceAtLeast(0L)
                    "Fading out in ${secs / 60}:${"%02d".format(secs % 60)} (15s fade-out)."
                } else {
                    "Automatically fade out volume over the last 15 seconds and pause."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(15, 30, 45, 60).forEach { mins ->
                Surface(
                    onClick = { onSelectMinutes(mins) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("$mins minutes", style = MaterialTheme.typography.titleMedium)
                        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Surface(
                onClick = onSelectEndOfTrack,
                shape = RoundedCornerShape(18.dp),
                color = if (endOfTrack) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "End of current track",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (endOfTrack) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            if (remainingMs != null || endOfTrack) {
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Turn off timer")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedAndLoopSheet(
    speed: Float,
    pitch: Float,
    loopStartMs: Long?,
    loopEndMs: Long?,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onResetSpeedPitch: () -> Unit,
    onSetA: () -> Unit,
    onSetB: () -> Unit,
    onClearLoop: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Speed & A-B Loop", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onResetSpeedPitch) { Text("Reset") }
            }
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Playback speed", style = MaterialTheme.typography.titleMedium)
                    Text("${"%.2f".format(speed)}x", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = speed, onValueChange = onSpeedChange, valueRange = 0.5f..2.0f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { preset ->
                        Surface(
                            onClick = { onSpeedChange(preset) },
                            shape = CircleShape,
                            color = if (kotlin.math.abs(speed - preset) < 0.03f) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        ) {
                            Text(
                                text = "${preset}x",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Pitch", style = MaterialTheme.typography.titleMedium)
                    Text("${"%.2f".format(pitch)}x", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = pitch, onValueChange = onPitchChange, valueRange = 0.75f..1.5f)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A-B Loop", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(shape = CircleShape, onClick = onSetA, modifier = Modifier.weight(1f)) {
                        Text(loopStartMs?.let { "A: ${formatDuration(it)}" } ?: "Set A")
                    }
                    Button(shape = CircleShape, onClick = onSetB, modifier = Modifier.weight(1f)) {
                        Text(loopEndMs?.let { "B: ${formatDuration(it)}" } ?: "Set B")
                    }
                    if (loopStartMs != null || loopEndMs != null) {
                        TextButton(onClick = onClearLoop) { Text("Clear") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsStoryCardDialog(
    track: Track,
    line: LyricLine,
    accentColor: Color,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isExporting by remember { mutableStateOf(false) }
    val shareText = buildString {
        append("\"${line.text}\"\n")
        if (!line.persianTranslation.isNullOrBlank()) {
            append("${line.persianTranslation}\n")
        }
        append("\n${track.title} • ${track.artist} (APOM)")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Lyrics Story Card") },
        text = {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = accentColor.copy(alpha = 0.92f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(
                            artworkUrl = track.artworkUrl,
                            contentDescription = track.title,
                            isCircular = true,
                            modifier = Modifier.size(46.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(track.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                            Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                        }
                    }
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    if (!line.persianTranslation.isNullOrBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = line.persianTranslation!!,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Text(
                        text = "apom • Alfred's Part of Mind",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                shape = CircleShape,
                enabled = !isExporting,
                onClick = {
                    isExporting = true
                    scope.launch {
                        runCatching {
                            shareLyricStoryCardAsImage(context, track, line, accentColor)
                        }
                        isExporting = false
                        onDismiss()
                    }
                },
            ) { Text(if (isExporting) "Rendering..." else "Share Image") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share lyric text"))
                    onDismiss()
                }) { Text("Text") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
