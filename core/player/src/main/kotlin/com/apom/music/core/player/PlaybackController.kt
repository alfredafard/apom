package com.apom.music.core.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.apom.music.core.audio.AudioEffectEngine
import com.apom.music.core.common.NetworkMonitor
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.innertube.DeezerResolver
import com.apom.music.core.innertube.SoundCloudResolver
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.RepeatMode
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null,
    val isRadioLoading: Boolean = false,
    val activeSourceLabel: String = "OFFLINE",
    val activeMediaUri: String? = null,
)

/**
 * Isolated high-frequency progress stream so scrolling lists and navigation chrome
 * NEVER recompose on playback position ticks (keeps 120Hz silky smooth).
 */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

private data class ResolvedPlaybackSource(
    val uri: Uri,
    val userAgent: String? = null,
    val sourceLabel: String = "OFFLINE",
)

@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioEffectEngine: AudioEffectEngine,
    private val deezerCatalogClient: DeezerCatalogClient,
    private val deezerResolver: DeezerResolver,
    private val soundCloudResolver: SoundCloudResolver,
    private val apomRepository: ApomRepository,
    private val preferences: ApomPreferences,
    private val networkMonitor: NetworkMonitor,
) : Any() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var _exoPlayer: ExoPlayer? = null
    private var currentHttpUserAgent: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    val exoPlayer: ExoPlayer
        get() = _exoPlayer ?: buildPlayer().also { _exoPlayer = it }

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _progressState = MutableStateFlow(PlaybackProgress())
    val progressState: StateFlow<PlaybackProgress> = _progressState.asStateFlow()

    // Sleep timer state (remainingMs != null means countdown active; endOfTrack pauses on track end)
    private val _sleepTimerRemainingMs = MutableStateFlow<Long?>(null)
    val sleepTimerRemainingMs: StateFlow<Long?> = _sleepTimerRemainingMs.asStateFlow()
    private val _sleepTimerEndOfTrack = MutableStateFlow(false)
    val sleepTimerEndOfTrack: StateFlow<Boolean> = _sleepTimerEndOfTrack.asStateFlow()
    private var sleepTimerJob: Job? = null

    // Playback speed & pitch state
    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()
    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    // A-B Loop state (both non-null and loopEndMs > loopStartMs activates seamless looping)
    private val _loopStartMs = MutableStateFlow<Long?>(null)
    val loopStartMs: StateFlow<Long?> = _loopStartMs.asStateFlow()
    private val _loopEndMs = MutableStateFlow<Long?>(null)
    val loopEndMs: StateFlow<Long?> = _loopEndMs.asStateFlow()

    private var positionTickerJob: Job? = null
    private var resolveJob: Job? = null
    private var radioJob: Job? = null
    private var trackStartedAtMs: Long = 0L
    private var retriedTrackId: String? = null
    private var currentLoadToken: Long = 0L
    @Volatile
    var isResolvingNext: Boolean = false
        private set
    private var consecutiveAutoSkips: Int = 0
    private var lastEndedToken: Long = -1L
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingResumeTrackId: String? = null
    private var pendingResumePositionMs: Long = 0L
    private var lastPersistedAtMs: Long = 0L
    @Volatile
    private var localOnlyModeCache: Boolean = false
    private val snapshotFile = java.io.File(context.filesDir, "last_playback.json")

    init {
        scope.launch {
            preferences.settingsFlow
                .map { it.volumeNormalization to it.localOnlyMode }
                .distinctUntilChanged()
                .collect { (normEnabled, localOnly) ->
                    audioEffectEngine.setVolumeNormalization(normEnabled)
                    localOnlyModeCache = localOnly
                }
        }
        restoreLastPlaybackPaused()
        bindMediaController()
    }

    private fun bindMediaController() {
        runCatching {
            val token = SessionToken(context, ComponentName(context, ApomPlaybackService::class.java))
            controllerFuture = MediaController.Builder(context, token).buildAsync()
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildPlayer(): ExoPlayer {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(currentHttpUserAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                addListener(playerListener)
                playbackParameters = PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
                runCatching { audioEffectEngine.attachToSession(audioSessionId) }
            }
    }

    private fun safePlayer(): ExoPlayer = exoPlayer

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            runCatching { audioEffectEngine.attachToSession(audioSessionId) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                if (trackStartedAtMs == 0L) trackStartedAtMs = System.currentTimeMillis()
                retriedTrackId = null
                consecutiveAutoSkips = 0
                startPositionTicker()
            } else {
                stopPositionTicker()
                persistLastPlayback()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val dur = runCatching { safePlayer().duration }.getOrDefault(0L)
                .coerceAtLeast(_state.value.currentTrack?.durationMs ?: 0L)
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = dur,
                )
            }
            _progressState.update { it.copy(durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                // Guard against duplicate STATE_ENDED events or firing while a new track is already loading.
                if (resolveJob?.isActive == true || lastEndedToken == currentLoadToken) return
                lastEndedToken = currentLoadToken
                commitPlayEventIfNeeded()
                if (_sleepTimerEndOfTrack.value) {
                    _sleepTimerEndOfTrack.value = false
                    runCatching {
                        safePlayer().volume = 1f
                        safePlayer().playWhenReady = false
                        safePlayer().pause()
                    }
                    _state.update { it.copy(isPlaying = false, isBuffering = false) }
                    return
                }
                when (_state.value.repeatMode) {
                    RepeatMode.ONE -> {
                        runCatching {
                            lastEndedToken = -1L
                            safePlayer().seekTo(0L)
                            safePlayer().play()
                        }
                    }
                    else -> skipNext()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _state.value.currentTrack
            // Retry once with a fresh stream (and delete any possibly corrupted Deezer cache file).
            if (track != null && track.sourceType == SourceType.ONLINE && !localOnlyModeCache && retriedTrackId != track.id && networkMonitor.isOnline.value) {
                retriedTrackId = track.id
                deleteCorruptDeezerCache(track)
                resolveAndStart(track)
                return
            }
            handlePlaybackFailure(track, "Playback failed. Try another track or switch to Local.")
        }
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track), autoBuildRadio: Boolean = true) {
        commitPlayEventIfNeeded()
        // Cancel any in-flight radio build from the previous track so it never pollutes a playlist queue.
        radioJob?.cancel()
        radioJob = null
        retriedTrackId = null
        consecutiveAutoSkips = 0
        lastEndedToken = -1L
        clearLoop()
        val resolvedQueue = queue.distinctBy { it.id }.ifEmpty { listOf(track) }
        val index = resolvedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        _state.update {
            it.copy(
                currentTrack = track,
                queue = resolvedQueue,
                currentIndex = index,
                durationMs = track.durationMs,
                isBuffering = true,
                isRadioLoading = false,
                errorMessage = null,
                activeMediaUri = track.localUri?.takeIf { it.isNotBlank() }
                    ?: track.downloadedPath?.takeIf { it.isNotBlank() },
            )
        }
        _progressState.value = PlaybackProgress(positionMs = 0L, durationMs = track.durationMs)

        // Immediately cache track row so Listen Again JOIN never drops quickly-played tracks.
        scope.launch(Dispatchers.IO) {
            runCatching { apomRepository.upsertTrack(track) }
        }

        ensureServiceRunning()
        pendingResumeTrackId = null
        pendingResumePositionMs = 0L
        resolveAndStart(track)
        persistLastPlayback(positionOverrideMs = 0L)

        // Delay radio queue build slightly so audio playback gets 100% network & CPU priority first!
        if (autoBuildRadio && track.sourceType == SourceType.ONLINE && resolvedQueue.size == 1) {
            fetchRadioQueue(track, initialDelayMs = 950L)
        }
    }

    @OptIn(UnstableApi::class)
    private fun resolveAndStart(track: Track, startPositionMs: Long = 0L) {
        val token = ++currentLoadToken
        lastEndedToken = -1L
        isResolvingNext = true
        ensureServiceRunning()
        // Silence previous audio immediately WITHOUT flipping playWhenReady=false!
        // Keeping playWhenReady=true prevents MediaSessionService from demoting our foreground service
        // during async track resolution in the background (fixes background playback stopping mid-playlist!).
        runCatching {
            _exoPlayer?.let { p ->
                if (p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE) {
                    p.stop()
                }
                p.playWhenReady = true
            }
        }
        _state.update { it.copy(isPlaying = false, isBuffering = true, errorMessage = null) }
        stopPositionTicker()

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val source = try {
                withContext(Dispatchers.IO) { resolvePlayableSource(track) }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (token != currentLoadToken) return@launch
                isResolvingNext = false
                handlePlaybackFailure(track, t.message ?: "Unable to stream this track right now.")
                return@launch
            }

            if (token != currentLoadToken) return@launch
            if (source == null) {
                isResolvingNext = false
                val msg = if (!networkMonitor.isOnline.value) {
                    "Offline. Switch to Local or Downloads to keep listening."
                } else {
                    "Stream unavailable for this song."
                }
                handlePlaybackFailure(track, msg)
                return@launch
            }

            runCatching {
                val player = safePlayer()
                val metadata = MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setDisplayTitle(track.title)
                    .setArtist(track.artist)
                    .setSubtitle(track.artist)
                    .setAlbumArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setDescription(track.album)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .apply {
                        if (track.durationMs > 0L) setDurationMs(track.durationMs)
                        track.artworkUrl?.let { raw -> runCatching { Uri.parse(raw) }.getOrNull() }?.let(::setArtworkUri)
                    }
                    .build()

                val item = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(source.uri)
                    .setMediaMetadata(metadata)
                    .build()

                if (startPositionMs > 0L) {
                    player.setMediaItem(item, startPositionMs)
                } else {
                    player.setMediaItem(item, /* resetPosition = */ true)
                }
                player.playbackParameters = PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
                if (_sleepTimerRemainingMs.value == null) {
                    player.volume = 1f
                }
                player.playWhenReady = true
                player.prepare()
                isResolvingNext = false
                trackStartedAtMs = System.currentTimeMillis()
                _state.update {
                    it.copy(
                        activeSourceLabel = source.sourceLabel,
                        activeMediaUri = source.uri.toString(),
                    )
                }
                persistLastPlayback(positionOverrideMs = startPositionMs)
            }.onFailure {
                if (token == currentLoadToken) {
                    isResolvingNext = false
                    handlePlaybackFailure(track, "Could not start playback. Try again.")
                }
            }
        }
    }

    private fun deleteCorruptDeezerCache(track: Track) {
        runCatching {
            val cleanId = track.id.removePrefix("dz_")
            if (cleanId.all(Char::isDigit)) {
                val file = java.io.File(context.cacheDir, "deezer_streams/dz_${cleanId}.mp3")
                if (file.exists()) file.delete()
            }
        }
    }

    /**
     * When a track inside a playlist/queue fails (e.g., unavailable track or transient network drop),
     * automatically skip to the next playable song up to 3 times instead of pausing dead.
     */
    private fun handlePlaybackFailure(failedTrack: Track?, message: String) {
        val current = _state.value
        val hasMoreInQueue = current.queue.size > 1 &&
            (current.currentIndex < current.queue.lastIndex || current.repeatMode == RepeatMode.ALL)
        if (failedTrack != null && hasMoreInQueue && consecutiveAutoSkips < 3) {
            consecutiveAutoSkips += 1
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = true,
                    errorMessage = "Skipping unavailable track...",
                )
            }
            scope.launch {
                delay(350L)
                if (_state.value.currentTrack?.id == failedTrack.id) {
                    skipNext()
                }
            }
            return
        }
        runCatching {
            _exoPlayer?.playWhenReady = false
            _exoPlayer?.stop()
            _exoPlayer?.clearMediaItems()
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                errorMessage = message,
            )
        }
    }

    private suspend fun resolvePlayableSource(track: Track): ResolvedPlaybackSource? {
        if (!track.localUri.isNullOrBlank()) {
            return ResolvedPlaybackSource(Uri.parse(track.localUri), sourceLabel = "LOCAL")
        }
        if (!track.downloadedPath.isNullOrBlank()) {
            return ResolvedPlaybackSource(Uri.parse(track.downloadedPath), sourceLabel = "SAVED MP3")
        }

        // Check if this online track has already been downloaded locally.
        val savedPath = apomRepository.getTrackById(track.id)?.downloadedPath
        if (!savedPath.isNullOrBlank()) {
            return ResolvedPlaybackSource(Uri.parse(savedPath), sourceLabel = "SAVED MP3")
        }

        val prefs = preferences.currentSettings()
        if (prefs.localOnlyMode) {
            error("Local-only mode is enabled. Disable it in Settings to stream online tracks.")
        }

        if (!networkMonitor.isOnline.value) return null

        val notes = mutableListOf<String>()

        // 1. Deezer (user's own ARL -> full official MP3 128/320 decrypted locally)
        if (prefs.isDeezerSignedIn) {
            val dz = deezerResolver.resolveByTrack(track)
            dz.getOrNull()?.let {
                return ResolvedPlaybackSource(Uri.parse(it.url), it.userAgent, it.providerLabel)
            }
            dz.exceptionOrNull()?.message?.let { notes.add("Deezer: $it") }
        }

        // 2. SoundCloud (zero login fallback for tracks without Deezer ARL or rare uploads)
        val sc = soundCloudResolver.resolveByTrack(track)
        sc.getOrNull()?.let {
            return ResolvedPlaybackSource(Uri.parse(it.url), it.userAgent, it.providerLabel)
        }
        sc.exceptionOrNull()?.message?.let { notes.add("SoundCloud: $it") }

        error(
            if (prefs.isDeezerSignedIn) {
                notes.firstOrNull() ?: "No playable source found"
            } else {
                "Sign in to Deezer in Settings for full MP3 playback. (${notes.firstOrNull().orEmpty()})"
            },
        )
    }

    private fun fetchRadioQueue(seed: Track, initialDelayMs: Long = 0L) {
        radioJob?.cancel()
        radioJob = scope.launch(Dispatchers.IO) {
            if (initialDelayMs > 0L) delay(initialDelayMs)
            val prefs = preferences.currentSettings()
            if (prefs.localOnlyMode || !prefs.autoRadioQueue || !networkMonitor.isOnline.value) return@launch
            val blockedArtistsLower = prefs.blockedArtists.map { it.lowercase() }.toSet()
            _state.update { it.copy(isRadioLoading = true) }
            val result = deezerCatalogClient.getRadioQueue(seed)
            _state.update { current ->
                if (current.currentTrack?.id != seed.id) {
                    current.copy(isRadioLoading = false)
                } else {
                    val additions = result.getOrDefault(emptyList())
                        .filter { candidate ->
                            current.queue.none { it.id == candidate.id } &&
                                candidate.artist.trim().lowercase() !in blockedArtistsLower
                        }
                    current.copy(queue = current.queue + additions, isRadioLoading = false)
                }
            }
        }
    }

    fun togglePlayPause() {
        runCatching {
            val player = safePlayer()
            val currentTrack = _state.value.currentTrack
            if (player.isPlaying) {
                player.pause()
                persistLastPlayback()
            } else if (player.mediaItemCount > 0 && player.currentMediaItem?.mediaId == currentTrack?.id) {
                player.play()
            } else if (currentTrack != null) {
                val resumePos = if (pendingResumeTrackId == currentTrack.id) pendingResumePositionMs else 0L
                pendingResumeTrackId = null
                pendingResumePositionMs = 0L
                ensureServiceRunning()
                resolveAndStart(currentTrack, startPositionMs = resumePos)
            }
        }
    }

    fun playQueueIndex(index: Int) {
        val current = _state.value
        val target = current.queue.getOrNull(index) ?: return
        clearLoop()
        _state.update { it.copy(currentTrack = target, currentIndex = index, errorMessage = null, isBuffering = true) }
        _progressState.value = PlaybackProgress(0L, target.durationMs)
        resolveAndStart(target)
    }

    fun playNext(track: Track) {
        val current = _state.value
        if (current.currentTrack == null || current.queue.isEmpty()) {
            playTrack(track)
            return
        }
        val mutable = current.queue.toMutableList()
        val insertAt = (current.currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        _state.update { it.copy(queue = mutable) }
    }

    fun addToQueue(track: Track) {
        val current = _state.value
        if (current.currentTrack == null || current.queue.isEmpty()) {
            playTrack(track)
            return
        }
        _state.update { it.copy(queue = it.queue + track) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val current = _state.value
        if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) return
        val mutable = current.queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val newCurrentIdx = when {
            current.currentIndex == fromIndex -> toIndex
            fromIndex < current.currentIndex && toIndex >= current.currentIndex -> current.currentIndex - 1
            fromIndex > current.currentIndex && toIndex <= current.currentIndex -> current.currentIndex + 1
            else -> current.currentIndex
        }
        _state.update { it.copy(queue = mutable, currentIndex = newCurrentIdx) }
        persistLastPlayback()
    }

    fun removeQueueItem(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices || current.queue.size <= 1) return
        val mutable = current.queue.toMutableList()
        mutable.removeAt(index)
        when {
            index < current.currentIndex -> _state.update { it.copy(queue = mutable, currentIndex = it.currentIndex - 1) }
            index == current.currentIndex -> {
                val nextIdx = index.coerceAtMost(mutable.lastIndex)
                val nextTrack = mutable[nextIdx]
                _state.update { it.copy(queue = mutable, currentIndex = nextIdx, currentTrack = nextTrack, isBuffering = true) }
                _progressState.value = PlaybackProgress(0L, nextTrack.durationMs)
                resolveAndStart(nextTrack)
            }
            else -> _state.update { it.copy(queue = mutable) }
        }
        persistLastPlayback()
    }

    fun seekTo(fraction: Float) {
        val duration = _progressState.value.durationMs
        if (duration <= 0L) return
        val target = (fraction.coerceIn(0f, 1f) * duration).toLong()
        seekToMs(target)
    }

    fun seekToMs(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        if (pendingResumeTrackId == _state.value.currentTrack?.id) {
            pendingResumePositionMs = target
        }
        runCatching { safePlayer().seekTo(target) }
        _progressState.update { it.copy(positionMs = target) }
        persistLastPlayback(positionOverrideMs = target)
    }

    fun skipNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val online = networkMonitor.isOnline.value

        val candidates = if (current.shuffleEnabled && current.queue.size > 1) {
            current.queue.indices.filter { it != current.currentIndex }.shuffled()
        } else {
            ((current.currentIndex + 1) until current.queue.size).toList() +
                if (current.repeatMode == RepeatMode.ALL) (0 until current.currentIndex.coerceAtLeast(0)).toList() else emptyList()
        }

        val nextIdx = candidates.firstOrNull { idx ->
            online || current.queue[idx].isPlayableOffline
        }
        if (nextIdx == null) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = if (!online) "Offline — reached end of cached tracks." else null,
                )
            }
            return
        }

        val nextTrack = current.queue[nextIdx]
        clearLoop()
        _state.update { it.copy(currentTrack = nextTrack, currentIndex = nextIdx, errorMessage = null, isBuffering = true) }
        _progressState.value = PlaybackProgress(0L, nextTrack.durationMs)
        resolveAndStart(nextTrack)
    }

    fun skipPrevious() {
        if (_progressState.value.positionMs > 4_000L) {
            seekToMs(0L)
            return
        }
        val current = _state.value
        val prevIdx = (current.currentIndex - 1).coerceAtLeast(0)
        val prevTrack = current.queue.getOrNull(prevIdx) ?: return
        clearLoop()
        _state.update { it.copy(currentTrack = prevTrack, currentIndex = prevIdx, errorMessage = null, isBuffering = true) }
        _progressState.value = PlaybackProgress(0L, prevTrack.durationMs)
        resolveAndStart(prevTrack)
    }

    fun hasNextTrack(): Boolean {
        val current = _state.value
        return current.queue.size > 1 &&
            (current.currentIndex < current.queue.lastIndex ||
                current.repeatMode == RepeatMode.ALL ||
                current.shuffleEnabled)
    }

    @kotlinx.coroutines.ExperimentalCoroutinesApi
    fun observeCurrentTrackLiked(): Flow<Boolean> = state
        .map { it.currentTrack?.id }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(false)
            else apomRepository.observeLikeStatus(id).map { it == LikeStatus.LIKED }
        }
        .distinctUntilChanged()

    fun toggleLikeCurrentTrack() {
        val track = _state.value.currentTrack ?: return
        scope.launch(Dispatchers.IO) {
            val current = apomRepository.observeLikeStatus(track.id).first()
            val next = if (current == LikeStatus.LIKED) LikeStatus.NONE else LikeStatus.LIKED
            apomRepository.setLikeStatus(track, next)
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
        persistLastPlayback()
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
        persistLastPlayback()
    }

    fun startSleepTimerMinutes(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        val totalMs = minutes * 60_000L
        _sleepTimerEndOfTrack.value = false
        _sleepTimerRemainingMs.value = totalMs
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            val fadeWindowMs = 15_000L
            while (remaining > 0L && isActive) {
                delay(500L)
                remaining = (remaining - 500L).coerceAtLeast(0L)
                _sleepTimerRemainingMs.value = remaining
                if (remaining in 1L..fadeWindowMs) {
                    val vol = (remaining.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
                    runCatching { _exoPlayer?.volume = vol }
                }
            }
            if (isActive) {
                runCatching {
                    _exoPlayer?.pause()
                    _exoPlayer?.volume = 1f
                }
                _sleepTimerRemainingMs.value = null
            }
        }
    }

    fun startSleepTimerEndOfTrack() {
        cancelSleepTimer()
        _sleepTimerEndOfTrack.value = true
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerRemainingMs.value = null
        _sleepTimerEndOfTrack.value = false
        runCatching { _exoPlayer?.volume = 1f }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        runCatching {
            _exoPlayer?.playbackParameters = PlaybackParameters(clamped, _playbackPitch.value)
        }
    }

    fun setPlaybackPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.75f, 1.5f)
        _playbackPitch.value = clamped
        runCatching {
            _exoPlayer?.playbackParameters = PlaybackParameters(_playbackSpeed.value, clamped)
        }
    }

    fun resetSpeedAndPitch() {
        _playbackSpeed.value = 1.0f
        _playbackPitch.value = 1.0f
        runCatching {
            _exoPlayer?.playbackParameters = PlaybackParameters(1.0f, 1.0f)
        }
    }

    fun setLoopPointA() {
        val pos = _progressState.value.positionMs.coerceAtLeast(0L)
        _loopStartMs.value = pos
        val end = _loopEndMs.value
        if (end != null && end <= pos + 500L) {
            _loopEndMs.value = null
        }
    }

    fun setLoopPointB() {
        val pos = _progressState.value.positionMs.coerceAtLeast(0L)
        val start = _loopStartMs.value ?: 0L
        if (pos > start + 500L) {
            _loopStartMs.value = start
            _loopEndMs.value = pos
        }
    }

    fun clearLoop() {
        _loopStartMs.value = null
        _loopEndMs.value = null
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                val player = _exoPlayer ?: break
                val pos = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
                val dur = runCatching { player.duration }.getOrDefault(0L)
                    .takeIf { it > 0L } ?: _state.value.durationMs
                val loopA = _loopStartMs.value
                val loopB = _loopEndMs.value
                if (loopA != null && loopB != null && loopB > loopA + 500L && pos >= loopB) {
                    runCatching { player.seekTo(loopA) }
                    _progressState.value = PlaybackProgress(positionMs = loopA, durationMs = dur)
                    delay(120L)
                    continue
                }
                _progressState.value = PlaybackProgress(positionMs = pos, durationMs = dur)
                val now = System.currentTimeMillis()
                if (now - lastPersistedAtMs >= 5_000L) {
                    lastPersistedAtMs = now
                    persistLastPlayback(positionOverrideMs = pos)
                }
                delay(180L)
            }
        }
    }

    private fun restoreLastPlaybackPaused() {
        scope.launch(Dispatchers.IO) {
            val restored = runCatching {
                if (!snapshotFile.exists()) return@runCatching null
                val json = org.json.JSONObject(snapshotFile.readText())
                val trackObj = json.optJSONObject("currentTrack") ?: return@runCatching null
                val currentTrack = trackFromJson(trackObj) ?: return@runCatching null
                val arr = json.optJSONArray("queue")
                val queue = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { trackFromJson(it) }?.let(::add)
                        }
                    }
                }.distinctBy { it.id }.ifEmpty { listOf(currentTrack) }
                val savedIdx = json.optInt("currentIndex", 0)
                    .coerceIn(0, queue.lastIndex)
                    .let { if (queue[it].id == currentTrack.id) it else queue.indexOfFirst { t -> t.id == currentTrack.id }.coerceAtLeast(0) }
                val posMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
                val label = json.optString("activeSourceLabel", if (currentTrack.isPlayableOffline) "LOCAL" else "PAUSED")
                val shuffle = json.optBoolean("shuffleEnabled", false)
                val repeat = runCatching { RepeatMode.valueOf(json.optString("repeatMode", RepeatMode.OFF.name)) }
                    .getOrDefault(RepeatMode.OFF)
                val restoredTrack = queue[savedIdx]
                val restoredUri = restoredTrack.localUri?.takeIf { it.isNotBlank() }
                    ?: restoredTrack.downloadedPath?.takeIf { it.isNotBlank() }
                    ?: restoredTrack.id.removePrefix("dz_")
                        .takeIf { restoredTrack.id.startsWith("dz_") && it.all(Char::isDigit) }
                        ?.let { dzId ->
                            val cached = java.io.File(context.cacheDir, "deezer_streams/dz_${dzId}.mp3")
                            if (cached.exists() && cached.length() >= 16_384L) Uri.fromFile(cached).toString() else null
                        }
                Triple(
                    PlaybackUiState(
                        currentTrack = restoredTrack,
                        queue = queue,
                        currentIndex = savedIdx,
                        isPlaying = false,
                        isBuffering = false,
                        durationMs = restoredTrack.durationMs,
                        shuffleEnabled = shuffle,
                        repeatMode = repeat,
                        activeSourceLabel = label,
                        activeMediaUri = restoredUri,
                    ),
                    posMs,
                    queue[savedIdx].id,
                )
            }.getOrNull() ?: return@launch

            kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                // Only restore if nothing started playing in the meantime (e.g. deep link launch).
                if (_state.value.currentTrack == null) {
                    val (restoredState, posMs, trackId) = restored
                    _state.value = restoredState
                    _progressState.value = PlaybackProgress(
                        positionMs = posMs.coerceAtMost(restoredState.durationMs.takeIf { it > 0L } ?: posMs),
                        durationMs = restoredState.durationMs,
                    )
                    pendingResumeTrackId = trackId
                    pendingResumePositionMs = posMs
                }
            }
        }
    }

    private fun persistLastPlayback(positionOverrideMs: Long? = null) {
        val st = _state.value
        val track = st.currentTrack ?: return
        val posMs = (positionOverrideMs ?: _progressState.value.positionMs).coerceAtLeast(0L)
        val queueSnapshot = if (st.queue.size <= 60) {
            st.queue to st.currentIndex.coerceIn(0, (st.queue.size - 1).coerceAtLeast(0))
        } else {
            val start = (st.currentIndex - 20).coerceIn(0, st.queue.size - 60)
            st.queue.subList(start, start + 60) to (st.currentIndex - start)
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val (windowQueue, windowIdx) = queueSnapshot
                val root = org.json.JSONObject().apply {
                    put("currentTrack", trackToJson(track))
                    put("currentIndex", windowIdx)
                    put("positionMs", posMs)
                    put("activeSourceLabel", st.activeSourceLabel)
                    put("shuffleEnabled", st.shuffleEnabled)
                    put("repeatMode", st.repeatMode.name)
                    put("queue", org.json.JSONArray().apply {
                        windowQueue.forEach { put(trackToJson(it)) }
                    })
                }
                val tmp = java.io.File(snapshotFile.parentFile, "last_playback.json.tmp")
                tmp.writeText(root.toString())
                tmp.renameTo(snapshotFile)
            }
        }
    }

    private fun trackToJson(t: Track): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("album", t.album)
        put("durationMs", t.durationMs)
        put("artworkUrl", t.artworkUrl ?: "")
        put("sourceType", t.sourceType.name)
        put("localUri", t.localUri ?: "")
        put("downloadedPath", t.downloadedPath ?: "")
        put("folderName", t.folderName ?: "")
        put("dateAddedMs", t.dateAddedMs)
    }

    private fun trackFromJson(o: org.json.JSONObject): Track? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val title = o.optString("title").takeIf { it.isNotBlank() } ?: return null
        val source = runCatching { SourceType.valueOf(o.optString("sourceType", SourceType.ONLINE.name)) }
            .getOrDefault(SourceType.ONLINE)
        return Track(
            id = id,
            title = title,
            artist = o.optString("artist", "Unknown Artist"),
            album = o.optString("album", ""),
            durationMs = o.optLong("durationMs", 0L),
            artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() },
            sourceType = source,
            localUri = o.optString("localUri").takeIf { it.isNotBlank() },
            downloadedPath = o.optString("downloadedPath").takeIf { it.isNotBlank() },
            folderName = o.optString("folderName").takeIf { it.isNotBlank() },
            dateAddedMs = o.optLong("dateAddedMs", 0L),
        )
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun commitPlayEventIfNeeded() {
        val track = _state.value.currentTrack ?: return
        val started = trackStartedAtMs
        if (started == 0L) return
        val listened = (System.currentTimeMillis() - started).coerceAtLeast(0L)
        trackStartedAtMs = 0L
        scope.launch(Dispatchers.IO) {
            apomRepository.recordPlayEvent(track, listened)
        }
    }

    private fun ensureServiceRunning() {
        // Check isForegroundStarted (NOT isRunning!) because MediaController.bindService() triggers
        // onCreate() and sets isRunning=true WITHOUT calling startForegroundService()!
        // Without startForegroundService(), Android 14/15 treats playback as a bound service and
        // freezes/kills it shortly after leaving the app.
        if (ApomPlaybackService.isForegroundStarted) return
        runCatching {
            val intent = Intent(context, ApomPlaybackService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

@AndroidEntryPoint
class ApomPlaybackService : MediaSessionService() {
    @Inject lateinit var playbackController: PlaybackController
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var hasPromotedForeground = false
    private var artworkLoadJob: Job? = null
    private var cachedArtworkUrl: String? = null
    private var cachedArtworkBitmap: android.graphics.Bitmap? = null
    @Volatile private var currentTrackLiked = false

    @OptIn(UnstableApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        isRunning = true
        ensureNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "apom:playback")?.apply {
            setReferenceCounted(false)
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiMode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(wifiMode, "apom:wifi_stream")?.apply {
            setReferenceCounted(false)
        }

        // Same channel + notification ID so Media3 replaces our initial MediaStyle notification in-place cleanly.
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setNotificationId(NOTIFICATION_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_stat_apom)
            }
        setMediaNotificationProvider(provider)

        // Wrap ExoPlayer in a ForwardingPlayer so Lock Screen & Quick Settings:
        // 1. ALWAYS see Next / Previous / Play-Pause / Seek / Shuffle wired to APOM's full queue.
        // 2. Stay visible in STATE_BUFFERING with the incoming song's metadata while Deezer downloads/loads
        //    (NEVER dropping to STATE_IDLE and disappearing from Lock Screen / Quick Settings!).
        val sessionListeners = java.util.concurrent.CopyOnWriteArrayList<Player.Listener>()
        val wrappedListeners = java.util.concurrent.ConcurrentHashMap<Player.Listener, Player.Listener>()
        fun buildTrackMetadata(track: Track): MediaMetadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setDisplayTitle(track.title)
            .setArtist(track.artist)
            .setSubtitle(track.artist)
            .setAlbumArtist(track.artist)
            .setAlbumTitle(track.album)
            .setDescription(track.album)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply {
                if (track.durationMs > 0L) setDurationMs(track.durationMs)
                track.artworkUrl?.let { raw -> runCatching { Uri.parse(raw) }.getOrNull() }?.let(::setArtworkUri)
            }
            .build()

        fun buildPlaceholderItem(track: Track): MediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setMediaMetadata(buildTrackMetadata(track))
            .build()

        val sessionPlayer = object : ForwardingPlayer(playbackController.exoPlayer) {
            override fun addListener(listener: Player.Listener) {
                sessionListeners.addIfAbsent(listener)
                val proxy = wrappedListeners.getOrPut(listener) {
                    val selfPlayer = this
                    object : Player.Listener by listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            val effective = if (
                                playbackController.state.value.currentTrack != null &&
                                playbackController.isResolvingNext &&
                                playbackState == Player.STATE_IDLE
                            ) {
                                Player.STATE_BUFFERING
                            } else {
                                playbackState
                            }
                            listener.onPlaybackStateChanged(effective)
                        }

                        override fun onIsLoadingChanged(isLoading: Boolean) {
                            if (playbackController.isResolvingNext && !isLoading) {
                                listener.onIsLoadingChanged(true)
                            } else {
                                listener.onIsLoadingChanged(isLoading)
                            }
                        }

                        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                            if (playbackController.isResolvingNext && !playWhenReady) {
                                return
                            }
                            listener.onPlayWhenReadyChanged(playWhenReady, reason)
                        }

                        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                            // Always expose current APOM track metadata so stale ExoPlayer tags
                            // never overwrite Lock Screen / Control Center with the previous song.
                            val current = playbackController.state.value.currentTrack
                            listener.onMediaMetadataChanged(current?.let(::buildTrackMetadata) ?: mediaMetadata)
                        }

                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            val current = playbackController.state.value.currentTrack
                            val effective = if (current != null && mediaItem?.mediaId != current.id) {
                                buildPlaceholderItem(current)
                            } else {
                                mediaItem
                            }
                            listener.onMediaItemTransition(effective, reason)
                        }

                        override fun onEvents(player: Player, events: Player.Events) {
                            listener.onEvents(selfPlayer, events)
                        }
                    }
                }
                super.addListener(proxy)
            }

            override fun removeListener(listener: Player.Listener) {
                sessionListeners.remove(listener)
                val proxy = wrappedListeners.remove(listener) ?: listener
                super.removeListener(proxy)
            }

            override fun getMediaItemCount(): Int {
                val base = super.getMediaItemCount()
                return if (base == 0 && playbackController.state.value.currentTrack != null && playbackController.isResolvingNext) {
                    1
                } else {
                    base
                }
            }

            override fun getPlaybackState(): Int {
                val base = super.getPlaybackState()
                val hasTrack = playbackController.state.value.currentTrack != null
                return if (hasTrack && (playbackController.isResolvingNext || (playbackController.state.value.isBuffering && base == Player.STATE_IDLE))) {
                    Player.STATE_BUFFERING
                } else {
                    base
                }
            }

            override fun getPlayWhenReady(): Boolean {
                return if (playbackController.isResolvingNext) true else super.getPlayWhenReady()
            }

            override fun isLoading(): Boolean {
                return playbackController.isResolvingNext || super.isLoading()
            }

            override fun getCurrentMediaItem(): MediaItem? {
                val track = playbackController.state.value.currentTrack
                val raw = super.getCurrentMediaItem()
                if (track != null) {
                    val meta = buildTrackMetadata(track)
                    return if (playbackController.isResolvingNext || raw == null || raw.mediaId != track.id) {
                        MediaItem.Builder().setMediaId(track.id).setMediaMetadata(meta).build()
                    } else {
                        raw.buildUpon().setMediaMetadata(meta).build()
                    }
                }
                return raw
            }

            override fun getMediaMetadata(): MediaMetadata {
                val track = playbackController.state.value.currentTrack
                if (track != null) {
                    return buildTrackMetadata(track)
                }
                return super.getMediaMetadata()
            }

            override fun getPlaylistMetadata(): MediaMetadata {
                val track = playbackController.state.value.currentTrack
                if (track != null) {
                    return buildTrackMetadata(track)
                }
                return super.getPlaylistMetadata()
            }

            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_PLAY_PAUSE)
                    .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SET_SHUFFLE_MODE)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SET_SHUFFLE_MODE -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = playbackController.hasNextTrack() || true
            override fun hasPreviousMediaItem(): Boolean = playbackController.state.value.currentTrack != null
            override fun seekToNext() = playbackController.skipNext()
            override fun seekToNextMediaItem() = playbackController.skipNext()
            override fun seekToPrevious() = playbackController.skipPrevious()
            override fun seekToPreviousMediaItem() = playbackController.skipPrevious()
            override fun getShuffleModeEnabled(): Boolean = playbackController.state.value.shuffleEnabled
            override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
                if (playbackController.state.value.shuffleEnabled != shuffleModeEnabled) {
                    playbackController.toggleShuffle()
                }
            }
        }

        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands.buildUpon()
                    .add(CMD_TOGGLE_LIKE)
                    .add(CMD_TOGGLE_SHUFFLE)
                    .build()
                val playerCommands = base.availablePlayerCommands.buildUpon()
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SET_SHUFFLE_MODE)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .setCustomLayout(buildCustomLayout(currentTrackLiked, playbackController.state.value.shuffleEnabled))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_TOGGLE_LIKE -> playbackController.toggleLikeCurrentTrack()
                    ACTION_TOGGLE_SHUFFLE -> playbackController.toggleShuffle()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        runCatching {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            val sessionActivity = launchIntent?.let {
                PendingIntent.getActivity(
                    this,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val builder = MediaSession.Builder(this, sessionPlayer)
                .setCallback(sessionCallback)
                .setCustomLayout(buildCustomLayout(false, playbackController.state.value.shuffleEnabled))
            if (sessionActivity != null) {
                builder.setSessionActivity(sessionActivity)
            }
            mediaSession = builder.build()
        }

        // Observe Like status so the Lock Screen heart icon toggles instantly!
        serviceScope.launch {
            playbackController.observeCurrentTrackLiked().collect { liked ->
                currentTrackLiked = liked
                mediaSession?.setCustomLayout(
                    buildCustomLayout(liked, playbackController.state.value.shuffleEnabled),
                )
            }
        }

        // Observe Shuffle status so the Lock Screen shuffle icon updates instantly!
        serviceScope.launch {
            playbackController.state
                .map { it.shuffleEnabled }
                .distinctUntilChanged()
                .collect { shuffled ->
                    mediaSession?.setCustomLayout(buildCustomLayout(currentTrackLiked, shuffled))
                }
        }

        // Keep partial CPU + Wi-Fi wake locks held while playing, buffering, OR resolving next track
        // (prevents Doze / OEM battery throttling from killing background track transitions!).
        // NOTE: Do NOT call onUpdateNotification(session, true) inside onStartCommand — that triggers an
        // infinite startForegroundService <-> onStartCommand loop (56x/sec Binder storm on Main thread!).
        serviceScope.launch {
            var lastPushedTrackId: String? = null
            playbackController.state
                .map { Triple(it.currentTrack?.id, it.isPlaying, it.isBuffering) }
                .distinctUntilChanged()
                .collect { (trackId, isPlaying, isBuffering) ->
                    val keepAwake = isPlaying || isBuffering || playbackController.isResolvingNext
                    runCatching {
                        if (keepAwake) {
                            wakeLock?.acquire(3 * 60 * 60 * 1000L)
                            if (wifiLock?.isHeld == false) wifiLock?.acquire()
                        } else {
                            if (wakeLock?.isHeld == true) wakeLock?.release()
                            if (wifiLock?.isHeld == true) wifiLock?.release()
                        }
                    }
                    // Always push metadata + onEvents() to MediaSession AND refresh Notification 1001 directly
                    // so Lock Screen & Control Center ALWAYS update title, artist, album, and cover art immediately!
                    val current = playbackController.state.value.currentTrack
                    val trackChanged = trackId != lastPushedTrackId
                    if (current != null) {
                        if (trackChanged || playbackController.isResolvingNext || isBuffering) {
                            lastPushedTrackId = trackId
                            val meta = buildTrackMetadata(current)
                            val placeholder = buildPlaceholderItem(current)
                            val flags = FlagSet.Builder()
                                .addAll(
                                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                                    Player.EVENT_MEDIA_METADATA_CHANGED,
                                    Player.EVENT_TIMELINE_CHANGED,
                                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                                    Player.EVENT_IS_LOADING_CHANGED,
                                )
                                .build()
                            val events = Player.Events(flags)
                            sessionListeners.forEach { listener ->
                                runCatching {
                                    listener.onMediaItemTransition(placeholder, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
                                    listener.onMediaMetadataChanged(meta)
                                    if (playbackController.isResolvingNext || isBuffering) {
                                        listener.onPlaybackStateChanged(Player.STATE_BUFFERING)
                                        listener.onIsLoadingChanged(true)
                                    }
                                    listener.onEvents(sessionPlayer, events)
                                }
                            }
                        }
                        refreshNotificationForTrack(current, forceStartForeground = keepAwake)
                    }
                }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        // Own Notification 1001 directly instead of letting DefaultMediaNotificationProvider
        // cancel it on pause/buffer or overwrite it with stale metadata!
        val st = playbackController.state.value
        val stayForeground = startInForegroundRequired ||
            st.isPlaying ||
            st.isBuffering ||
            playbackController.isResolvingNext
        val current = st.currentTrack
        if (current != null) {
            refreshNotificationForTrack(current, forceStartForeground = stayForeground)
        } else if (stayForeground) {
            promoteToForeground(session)
        }
    }

    private fun refreshNotificationForTrack(track: Track, forceStartForeground: Boolean) {
        val artUrl = track.artworkUrl
        if (artUrl.isNullOrBlank()) {
            cachedArtworkUrl = null
            cachedArtworkBitmap = null
            postNotification(mediaSession, track, null, forceStartForeground)
            return
        }
        val cachedBmp = cachedArtworkBitmap
        if (artUrl == cachedArtworkUrl && cachedBmp != null && !cachedBmp.isRecycled) {
            postNotification(mediaSession, track, cachedBmp, forceStartForeground)
            return
        }
        // Post immediately with text so Lock Screen / Control Center never waits on network art,
        // then update largeIcon seamlessly as soon as Coil returns the cover Bitmap!
        postNotification(mediaSession, track, null, forceStartForeground)
        artworkLoadJob?.cancel()
        artworkLoadJob = serviceScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val req = coil.request.ImageRequest.Builder(this@ApomPlaybackService)
                        .data(artUrl)
                        .size(256)
                        .allowHardware(false)
                        .build()
                    val result = coil.Coil.imageLoader(this@ApomPlaybackService).execute(req)
                    ((result as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                }.getOrNull()
            }
            if (playbackController.state.value.currentTrack?.id == track.id) {
                cachedArtworkUrl = artUrl
                cachedArtworkBitmap = bmp
                val st = playbackController.state.value
                val keepFg = st.isPlaying || st.isBuffering || playbackController.isResolvingNext
                postNotification(mediaSession, track, bmp, keepFg)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildCustomLayout(isLiked: Boolean, isShuffled: Boolean): List<CommandButton> = listOf(
        CommandButton.Builder(
            if (isLiked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setDisplayName(if (isLiked) "Liked" else "Like")
            .setIconResId(if (isLiked) R.drawable.ic_media_heart_filled else R.drawable.ic_media_heart_outline)
            .setSessionCommand(CMD_TOGGLE_LIKE)
            .build(),
        CommandButton.Builder(
            if (isShuffled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setDisplayName(if (isShuffled) "Shuffle on" else "Shuffle")
            .setIconResId(if (isShuffled) R.drawable.ic_media_shuffle_on else R.drawable.ic_media_shuffle)
            .setSessionCommand(CMD_TOGGLE_SHUFFLE)
            .build(),
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 14/15 requires EVERY startForegroundService() call to be answered by
        // startForeground() unconditionally inside onStartCommand() — otherwise the OS triggers
        // a fatal ForegroundServiceDidNotStartInTimeException / ANR!
        // (Still NEVER call onUpdateNotification(true) here so there is zero loop risk.)
        isForegroundStarted = true
        promoteToForeground(mediaSession)
        return super.onStartCommand(intent, flags, startId)
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "APOM Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Media playback controls on Lock Screen & Quick Settings"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    @OptIn(UnstableApi::class)
    private fun promoteToForeground(session: MediaSession?) {
        val current = playbackController.state.value.currentTrack
        val art = if (current?.artworkUrl != null && current.artworkUrl == cachedArtworkUrl) cachedArtworkBitmap else null
        postNotification(session, current, art, forceStartForeground = true)
    }

    @OptIn(UnstableApi::class)
    private fun postNotification(
        session: MediaSession?,
        current: Track?,
        largeIcon: android.graphics.Bitmap?,
        forceStartForeground: Boolean,
    ) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_apom)
            .setContentTitle(current?.title ?: "APOM")
            .setContentText(current?.artist ?: "Alfred's Part of Mind")
            .apply {
                current?.album?.takeIf { it.isNotBlank() }?.let(::setSubText)
                if (largeIcon != null && !largeIcon.isRecycled) {
                    setLargeIcon(largeIcon)
                }
            }
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(forceStartForeground)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)

        if (session != null) {
            builder.setStyle(MediaStyleNotificationHelper.MediaStyle(session))
        }

        val notification: Notification = builder.build()
        if (forceStartForeground) {
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    } else {
                        0
                    },
                )
                hasPromotedForeground = true
            }
        } else {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            isForegroundStarted = false
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        isRunning = false
        isForegroundStarted = false
        hasPromotedForeground = false
        artworkLoadJob?.cancel()
        serviceScope.cancel()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "apom_playback"
        const val NOTIFICATION_ID = 1001
        const val ACTION_TOGGLE_LIKE = "com.apom.music.ACTION_TOGGLE_LIKE"
        const val ACTION_TOGGLE_SHUFFLE = "com.apom.music.ACTION_TOGGLE_SHUFFLE"
        val CMD_TOGGLE_LIKE = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)
        val CMD_TOGGLE_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
        @Volatile
        var isRunning: Boolean = false
        @Volatile
        var isForegroundStarted: Boolean = false
    }
}
