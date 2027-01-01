package com.apom.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.apom.music.core.datastore.UserSettings
import com.apom.music.core.designsystem.ApomHaptics
import com.apom.music.core.designsystem.LocalSharedArtworkFlight
import com.apom.music.core.designsystem.LocalUseDeezerShareLink
import com.apom.music.core.designsystem.MiniWavyProgress
import com.apom.music.core.designsystem.SharedArtworkFlightOverlay
import com.apom.music.core.designsystem.TrackArtwork
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.designsystem.rememberArtworkWaveColor
import com.apom.music.core.designsystem.rememberSharedArtworkFlightState
import com.apom.music.core.designsystem.trackArtworkBounds
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.ShareLinkFormat
import com.apom.music.core.player.PlaybackController
import com.apom.music.core.player.PlaybackProgress
import com.apom.music.core.player.PlaybackUiState
import com.apom.music.feature.audiotune.AudioTuneScreen
import com.apom.music.feature.feed.ArtistScreen
import com.apom.music.feature.feed.FeedScreen
import com.apom.music.feature.feed.PlaylistScreen
import com.apom.music.feature.local.LocalScreen
import com.apom.music.feature.local.PlaylistsScreen
import com.apom.music.feature.onboarding.OnboardingScreen
import com.apom.music.feature.player.PlayerScreen
import com.apom.music.feature.search.SearchScreen
import com.apom.music.feature.settings.AboutScreen
import com.apom.music.feature.settings.SettingsScreen
import com.apom.music.feature.settings.TasteScreen
import com.apom.music.feature.stats.StatsScreen
import kotlinx.coroutines.flow.StateFlow
import android.os.Build
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    FEED("Feed", Icons.Rounded.Explore, Icons.Outlined.Explore),
    LOCAL("Local", Icons.Rounded.Headphones, Icons.Outlined.Headphones),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
}

private enum class OverlayScreen {
    NONE,
    AUDIO_TUNE,
    STATS,
    ARTIST,
    PLAYLISTS,
    PLAYLIST,
    TASTE,
    ABOUT,
}

@Composable
fun ApomApp(
    settings: UserSettings,
    isOnline: Boolean,
    playbackController: PlaybackController,
) {
    if (!settings.onboardingCompleted) {
        OnboardingScreen(onFinished = {})
        return
    }

    val visibleTabs = remember(settings.localOnlyMode) {
        if (settings.localOnlyMode) {
            listOf(MainTab.LOCAL, MainTab.SETTINGS)
        } else {
            MainTab.entries
        }
    }
    val defaultTab = remember(settings.localOnlyMode) {
        if (settings.localOnlyMode || (!isOnline && settings.autoOpenLocalWhenOffline)) MainTab.LOCAL else MainTab.FEED
    }
    var activeTab by rememberSaveable { mutableStateOf(defaultTab) }
    LaunchedEffect(settings.localOnlyMode) {
        if (settings.localOnlyMode && activeTab == MainTab.FEED) {
            activeTab = MainTab.LOCAL
        }
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    val playerReveal = remember { Animatable(if (playerExpanded) 1f else 0f) }
    val showPlayerOverlay by remember {
        derivedStateOf { playerExpanded || playerReveal.value > 0.001f }
    }
    val sharedFlight = rememberSharedArtworkFlightState()
    LaunchedEffect(playerExpanded) {
        val target = if (playerExpanded) 1f else 0f
        if (kotlin.math.abs(playerReveal.value - target) > 0.005f) {
            if (playerExpanded) {
                playerReveal.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            } else {
                playerReveal.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
            }
        }
        // Clear the launch flight source once the open animation lands (or closes),
        // so dragging the Player down NEVER shows a second overlapping/ghost cover circle!
        if (playerExpanded && playerReveal.value >= 0.98f) {
            sharedFlight.clearSource()
        }
    }
    val openPlayer: () -> Unit = { playerExpanded = true }
    var overlayStackCsv by rememberSaveable { mutableStateOf("") }
    var artistKey by rememberSaveable { mutableStateOf("") }
    var artistIsId by rememberSaveable { mutableStateOf(false) }

    var playlistId by rememberSaveable { mutableStateOf("") }
    var playlistTitle by rememberSaveable { mutableStateOf("") }
    var playlistDesc by rememberSaveable { mutableStateOf("") }
    var playlistArt by rememberSaveable { mutableStateOf("") }
    var playlistCount by rememberSaveable { mutableStateOf(0) }
    var playlistIsRemote by rememberSaveable { mutableStateOf(false) }

    val overlayStack = remember(overlayStackCsv) {
        overlayStackCsv.split(",")
            .mapNotNull { raw -> runCatching { OverlayScreen.valueOf(raw) }.getOrNull() }
            .filter { it != OverlayScreen.NONE }
    }
    val overlay = overlayStack.lastOrNull() ?: OverlayScreen.NONE

    val pushOverlay: (OverlayScreen) -> Unit = { target ->
        if (target != OverlayScreen.NONE && overlayStack.lastOrNull() != target) {
            overlayStackCsv = (overlayStack + target).joinToString(",") { it.name }
        }
    }
    val popOverlay: () -> Unit = {
        if (overlayStack.isNotEmpty()) {
            overlayStackCsv = overlayStack.dropLast(1).joinToString(",") { it.name }
        }
    }

    val selectedPlaylist: Playlist? = if (playlistId.isNotBlank()) {
        Playlist(
            id = playlistId,
            title = playlistTitle,
            description = playlistDesc,
            artworkUrl = playlistArt.takeIf { it.isNotBlank() },
            trackCount = playlistCount,
            isRemote = playlistIsRemote,
        )
    } else null

    val openArtist: (String, Boolean) -> Unit = { key, isId ->
        artistKey = key
        artistIsId = isId
        pushOverlay(OverlayScreen.ARTIST)
    }
    val openPlaylist: (Playlist) -> Unit = { playlist ->
        playlistId = playlist.id
        playlistTitle = playlist.title
        playlistDesc = playlist.description
        playlistArt = playlist.artworkUrl.orEmpty()
        playlistCount = playlist.trackCount
        playlistIsRemote = playlist.isRemote
        pushOverlay(OverlayScreen.PLAYLIST)
    }

    // Intercept system Back properly at EVERY layer instead of exiting the app!
    BackHandler(enabled = playerExpanded || overlayStack.isNotEmpty() || searchOpen || activeTab != defaultTab) {
        when {
            playerExpanded -> playerExpanded = false
            overlayStack.isNotEmpty() -> popOverlay()
            searchOpen -> searchOpen = false
            activeTab != defaultTab -> activeTab = defaultTab
        }
    }

    val playback by playbackController.state.collectAsState()
    val hasMiniPlayer = playback.currentTrack != null
    val bottomInset = if (hasMiniPlayer) 160.dp else 90.dp
    val contentBottomPadding = PaddingValues(bottom = bottomInset)

    // Subtle YouTube-Music-style ambient color wash isolated in a leaf drawBehind composable
    // so color transitions NEVER recompose ApomApp or scrolling tabs!
    val bgColor = MaterialTheme.colorScheme.background
    val ambientTarget = rememberArtworkAccentColor(
        artworkUrl = playback.currentTrack?.artworkUrl,
        fallback = bgColor,
    )

    LaunchedEffect(showPlayerOverlay) {
        if (!showPlayerOverlay) sharedFlight.clearSource()
    }
    LaunchedEffect(playback.currentTrack?.id) {
        if (playerExpanded && sharedFlight.sourceTrackId != null && sharedFlight.sourceTrackId != playback.currentTrack?.id) {
            sharedFlight.clearSource()
        }
    }

    CompositionLocalProvider(
        LocalUseDeezerShareLink provides (settings.shareLinkFormat == ShareLinkFormat.DEEZER),
        LocalSharedArtworkFlight provides sharedFlight,
    ) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bgColor,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientWashLayer(
                targetColor = ambientTarget,
                backgroundColor = bgColor,
                enabled = hasMiniPlayer,
            )
            AnimatedContent(
                targetState = overlay,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    when {
                        targetState != OverlayScreen.NONE && initialState == OverlayScreen.NONE -> {
                            (slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { it / 4 } +
                                fadeIn(tween(220, easing = FastOutSlowInEasing))) togetherWith
                                (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 10 } +
                                    fadeOut(tween(170)))
                        }
                        targetState == OverlayScreen.NONE && initialState != OverlayScreen.NONE -> {
                            (slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it / 10 } +
                                fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 3 } +
                                    fadeOut(tween(180)))
                        }
                        else -> {
                            (slideInHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { it / 5 } +
                                fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(tween(190, easing = FastOutSlowInEasing)) { -it / 6 } +
                                    fadeOut(tween(160)))
                        }
                    }
                },
                label = "overlay_screen_transition",
            ) { currentOverlay ->
                when (currentOverlay) {
                    OverlayScreen.AUDIO_TUNE -> AudioTuneScreen(onBack = popOverlay)
                    OverlayScreen.STATS -> StatsScreen(onBack = popOverlay)
                    OverlayScreen.TASTE -> TasteScreen(onBack = popOverlay)
                    OverlayScreen.ABOUT -> AboutScreen(onBack = popOverlay)
                    OverlayScreen.ARTIST -> ArtistScreen(
                        artistKey = artistKey,
                        isArtistId = artistIsId,
                        onBack = popOverlay,
                        onOpenArtist = openArtist,
                        onOpenPlayer = openPlayer,
                    )
                    OverlayScreen.PLAYLISTS -> PlaylistsScreen(
                        onBack = popOverlay,
                        onOpenPlaylist = openPlaylist,
                    )
                    OverlayScreen.PLAYLIST -> {
                        val pl = selectedPlaylist
                        if (pl != null) {
                            PlaylistScreen(
                                playlist = pl,
                                onBack = popOverlay,
                                onOpenArtist = openArtist,
                                onOpenPlayer = openPlayer,
                            )
                        } else {
                            androidx.compose.runtime.LaunchedEffect(Unit) {
                                popOverlay()
                            }
                        }
                    }
                    OverlayScreen.NONE -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                    val destinationKey = if (searchOpen) -1 else activeTab.ordinal
                    AnimatedContent(
                        targetState = destinationKey,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (targetState == -1 || initialState == -1) {
                                (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith
                                    (fadeOut(tween(170)) + scaleOut(targetScale = 0.96f))
                            } else {
                                val direction = if (targetState > initialState) 1 else -1
                                (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 360f)) { it / 6 * direction } +
                                    fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(spring(dampingRatio = 0.86f, stiffness = 360f)) { -it / 6 * direction } +
                                        fadeOut(tween(150)))
                            }
                        },
                        label = "tab_content_transition",
                    ) { key ->
                        when (key) {
                            -1 -> SearchScreen(
                                onOpenLocal = {
                                    searchOpen = false
                                    activeTab = MainTab.LOCAL
                                },
                                onOpenArtist = openArtist,
                                onOpenPlaylist = openPlaylist,
                                onOpenPlayer = openPlayer,
                                bottomPadding = contentBottomPadding,
                            )
                            MainTab.FEED.ordinal -> FeedScreen(
                                onOpenLocal = { activeTab = MainTab.LOCAL },
                                onOpenArtist = openArtist,
                                onOpenPlaylist = openPlaylist,
                                onOpenTaste = { pushOverlay(OverlayScreen.TASTE) },
                                onOpenPlayer = openPlayer,
                                bottomPadding = contentBottomPadding,
                            )
                            MainTab.LOCAL.ordinal -> LocalScreen(
                                onOpenPlaylists = { pushOverlay(OverlayScreen.PLAYLISTS) },
                                onOpenPlaylist = openPlaylist,
                                onOpenArtist = openArtist,
                                onOpenPlayer = openPlayer,
                                bottomPadding = contentBottomPadding,
                            )
                            else -> SettingsScreen(
                                onOpenAudioTune = { pushOverlay(OverlayScreen.AUDIO_TUNE) },
                                onOpenStats = { pushOverlay(OverlayScreen.STATS) },
                                onOpenTaste = { pushOverlay(OverlayScreen.TASTE) },
                                onOpenAbout = { pushOverlay(OverlayScreen.ABOUT) },
                                bottomPadding = contentBottomPadding,
                            )
                        }
                    }

                    // Floating Mini-Player + 3-Tab Pill Capsule + Detached Circular Search Button
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (hasMiniPlayer) {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    // Smoothly reveals MiniPlayer right behind the Player as you drag it down (ZERO jump!)
                                    alpha = (1f - playerReveal.value * 1.3f).coerceIn(0f, 1f)
                                },
                            ) {
                                FloatingMiniPlayer(
                                    playback = playback,
                                    progressFlow = playbackController.progressState,
                                    onExpand = { if (!playerExpanded) openPlayer() },
                                    onTogglePlay = playbackController::togglePlayPause,
                                    onSkipNext = playbackController::skipNext,
                                    onSkipPrevious = playbackController::skipPrevious,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FloatingNavCapsule(
                                tabs = visibleTabs,
                                activeTab = activeTab,
                                isSearchActive = searchOpen,
                                onSelectTab = { tab ->
                                    searchOpen = false
                                    activeTab = tab
                                },
                                modifier = Modifier.weight(1f),
                            )

                            // Detached circular Search button (matches capsule height)
                            Surface(
                                onClick = { searchOpen = !searchOpen },
                                shape = CircleShape,
                                color = if (searchOpen) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                tonalElevation = 6.dp,
                                modifier = Modifier.size(58.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = if (settings.localOnlyMode) "Search Local music" else "Search Deezer and Local",
                                        tint = if (searchOpen) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(23.dp),
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
            }

            // Single-Animatable Player overlay + scrim: 100% solid opaque card, ZERO flash, ZERO blink!
            if (showPlayerOverlay) {
                val density = LocalDensity.current
                val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(600f) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(Color.Black.copy(alpha = (0.56f * playerReveal.value).coerceIn(0f, 0.56f)))
                        },
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val r = playerReveal.value.coerceIn(0f, 1f)
                            val y = screenHeightPx * (1f - r)
                            val cornerPx = 28f * (1f - r) * density.density
                            translationY = y
                            scaleX = 0.97f + 0.03f * r
                            scaleY = 0.97f + 0.03f * r
                            alpha = 1f
                            shape = RoundedCornerShape(
                                topStart = (cornerPx / density.density).dp,
                                topEnd = (cornerPx / density.density).dp,
                            )
                            clip = r < 0.999f
                        },
                ) {
                    PlayerScreen(
                        onClose = { playerExpanded = false },
                        onOpenAudioTune = {
                            playerExpanded = false
                            pushOverlay(OverlayScreen.AUDIO_TUNE)
                        },
                        onOpenArtist = { name ->
                            playerExpanded = false
                            openArtist(name, false)
                        },
                        playerReveal = playerReveal,
                    )
                }
                SharedArtworkFlightOverlay(
                    state = sharedFlight,
                    revealProgress = playerReveal.value,
                    currentTrackId = playback.currentTrack?.id,
                )
            }
        }
    }
    }
}

@Composable
private fun AmbientWashLayer(
    targetColor: Color,
    backgroundColor: Color,
    enabled: Boolean,
) {
    val ambientState = animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(650),
        label = "app_ambient_wash",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                if (enabled) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                ambientState.value.copy(alpha = 0.28f),
                                backgroundColor,
                                backgroundColor,
                            ),
                        ),
                    )
                }
            },
    )
}

@Composable
private fun FloatingNavCapsule(
    tabs: List<MainTab>,
    activeTab: MainTab,
    isSearchActive: Boolean,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(58.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEach { tab ->
                val selected = !isSearchActive && activeTab == tab
                val tabWeight by animateFloatAsState(
                    targetValue = when {
                        isSearchActive -> 1f
                        selected -> 1.85f
                        else -> 0.9f
                    },
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
                    label = "nav_tab_weight_${tab.name}",
                )
                val pillColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(220),
                    label = "nav_pill_color_${tab.name}",
                )
                val tint by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(200),
                    label = "nav_tint_${tab.name}",
                )
                Box(
                    modifier = Modifier
                        .weight(tabWeight)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(pillColor)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        AnimatedVisibility(
                            visible = selected,
                            enter = expandHorizontally(
                                animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
                                expandFrom = Alignment.Start,
                            ) + fadeIn(tween(180)),
                            exit = shrinkHorizontally(
                                animationSpec = tween(140),
                                shrinkTowards = Alignment.Start,
                            ) + fadeOut(tween(110)),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = tint,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingMiniPlayer(
    playback: PlaybackUiState,
    progressFlow: StateFlow<PlaybackProgress>,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
) {
    val track = playback.currentTrack ?: return
    val view = androidx.compose.ui.platform.LocalView.current
    val flightState = LocalSharedArtworkFlight.current
    var miniArtBounds by remember(track.id) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    val extracted = rememberArtworkAccentColor(
        artworkUrl = track.artworkUrl,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    val animatedBg by animateColorAsState(
        targetValue = extracted,
        animationSpec = tween(550),
        label = "mini_player_tint",
    )
    val extractedWave = rememberArtworkWaveColor(
        artworkUrl = track.artworkUrl,
        fallback = Color.White,
    )
    val animatedWave by animateColorAsState(
        targetValue = extractedWave,
        animationSpec = tween(550),
        label = "mini_wave_color",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .clickable {
                flightState.captureSource(
                    url = track.artworkUrl,
                    rect = miniArtBounds,
                    cornerRadiusDp = 23f,
                    isCircular = true,
                    trackId = track.id,
                )
                ApomHaptics.softTap(view)
                onExpand()
            }
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onDragEnd = {
                        when {
                            dragAccum < -90f -> {
                                ApomHaptics.confirm(view)
                                onSkipNext()
                            }
                            dragAccum > 90f -> {
                                ApomHaptics.confirm(view)
                                onSkipPrevious()
                            }
                        }
                        dragAccum = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                )
            },
        shape = CircleShape,
        color = animatedBg,
        tonalElevation = 6.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    isCircular = true,
                    modifier = Modifier
                        .size(46.dp)
                        .trackArtworkBounds { miniArtBounds = it },
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        ApomHaptics.lightTick(view)
                        onSkipPrevious()
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                FilledIconButton(
                    onClick = {
                        ApomHaptics.confirm(view)
                        onTogglePlay()
                    },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.22f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = {
                        ApomHaptics.lightTick(view)
                        onSkipNext()
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            IsolatedMiniProgress(
                progressFlow = progressFlow,
                isPlaying = playback.isPlaying,
                waveColor = animatedWave,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun IsolatedMiniProgress(
    progressFlow: StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    waveColor: Color,
    modifier: Modifier = Modifier,
) {
    val progress by progressFlow.collectAsState()
    MiniWavyProgress(
        progress = progress.progress,
        isPlaying = isPlaying,
        activeColor = waveColor,
        trackColor = waveColor.copy(alpha = 0.24f),
        modifier = modifier,
    )
}
