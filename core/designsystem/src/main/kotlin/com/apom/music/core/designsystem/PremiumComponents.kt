package com.apom.music.core.designsystem

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/**
 * Tactile micro-haptics tuned for 120Hz Android devices (zero extra permissions required).
 */
object ApomHaptics {
    fun lightTick(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    fun confirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(code)
    }

    fun thresholdCross(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }

    fun toggle(view: View, enabled: Boolean) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (enabled) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }

    fun softTap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
}

/**
 * Lightweight shared-artwork flight registry compatible with single-Animatable playerReveal.
 * Stores the tapped tile's cover bounds so opening/closing the Player morphs the artwork seamlessly.
 */
@Stable
class SharedArtworkFlightState {
    var sourceRect by mutableStateOf<Rect?>(null)
    var targetRect by mutableStateOf<Rect?>(null)
    var sourceCornerRadiusDp by mutableStateOf(14f)
    var artworkUrl by mutableStateOf<String?>(null)
    var sourceTrackId by mutableStateOf<String?>(null)
    var isCircularSource by mutableStateOf(false)

    fun captureSource(
        url: String?,
        rect: Rect?,
        cornerRadiusDp: Float = 14f,
        isCircular: Boolean = false,
        trackId: String? = null,
    ) {
        artworkUrl = url
        sourceRect = rect
        sourceCornerRadiusDp = cornerRadiusDp
        isCircularSource = isCircular
        sourceTrackId = trackId
    }

    fun registerTarget(rect: Rect) {
        targetRect = rect
    }

    fun clearSource() {
        sourceRect = null
        sourceTrackId = null
        artworkUrl = null
    }
}

val LocalSharedArtworkFlight = compositionLocalOf { SharedArtworkFlightState() }

@Composable
fun rememberSharedArtworkFlightState(): SharedArtworkFlightState = remember {
    SharedArtworkFlightState()
}

/**
 * Smoothly flies the cover artwork between the tapped tile and the full-screen Player circle
 * strictly driven by playerReveal (0f..1f) — ZERO extra Animatables, ZERO blinks!
 */
@Composable
fun SharedArtworkFlightOverlay(
    state: SharedArtworkFlightState,
    revealProgress: Float,
    modifier: Modifier = Modifier,
    currentTrackId: String? = null,
) {
    val src = state.sourceRect ?: return
    val dst = state.targetRect ?: return
    if (state.artworkUrl.isNullOrBlank()) return
    // If the user switched to a different track while Player was open, skip the stale flight cover!
    if (state.sourceTrackId != null && currentTrackId != null && state.sourceTrackId != currentTrackId) return
    // Visible only mid-flight so resting tiles and resting player show their crisp native layers.
    if (revealProgress <= 0.01f || revealProgress >= 0.985f) return

    val density = LocalDensity.current
    val eased = revealProgress.coerceIn(0f, 1f)
    val left = lerp(src.left, dst.left, eased)
    val top = lerp(src.top, dst.top, eased)
    val widthPx = lerp(src.width, dst.width, eased).coerceAtLeast(1f)
    val heightPx = lerp(src.height, dst.height, eased).coerceAtLeast(1f)
    val startRadius = if (state.isCircularSource) minOf(src.width, src.height) / 2f else with(density) { state.sourceCornerRadiusDp.dp.toPx() }
    val endRadius = minOf(dst.width, dst.height) / 2f
    val cornerDp = with(density) { lerp(startRadius, endRadius, eased).toDp() }
    val widthDp = with(density) { widthPx.toDp() }
    val heightDp = with(density) { heightPx.toDp() }
    val flightAlpha = when {
        eased < 0.08f -> eased / 0.08f
        eased > 0.88f -> (1f - eased) / 0.12f
        else -> 1f
    }.coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxSize()) {
        TrackArtwork(
            artworkUrl = state.artworkUrl,
            contentDescription = "",
            isCircular = false,
            cornerRadius = cornerDp,
            decodeSizePx = 512,
            modifier = Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .size(width = widthDp, height = heightDp)
                .graphicsLayer { alpha = flightAlpha },
        )
    }
}

/**
 * Helper modifier to record a tile artwork's position for smooth hero flight to Player.
 */
fun Modifier.trackArtworkBounds(
    onBoundsChanged: (Rect) -> Unit,
): Modifier = this.onGloballyPositioned { coords ->
    val bounds = coords.boundsInRoot()
    if (bounds.width > 10f && bounds.height > 10f) {
        onBoundsChanged(bounds)
    }
}

/**
 * Auto-generated 2x2 collage cover for playlists (uses up to 4 distinct track artworks).
 * Falls back gracefully to split layout for 2–3 tracks or single rounded cover for 0–1 tracks.
 */
@Composable
fun PlaylistCollageArtwork(
    artworkUrls: List<String>,
    fallbackArtworkUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    decodeSizePx: Int = 180,
) {
    val distinct = remember(artworkUrls, fallbackArtworkUrl) {
        val clean = artworkUrls.filter { it.isNotBlank() }.distinct()
        if (clean.isNotEmpty()) clean.take(4)
        else listOfNotNull(fallbackArtworkUrl?.takeIf { it.isNotBlank() })
    }

    val shape = RoundedCornerShape(cornerRadius)
    if (distinct.size < 2) {
        TrackArtwork(
            artworkUrl = distinct.firstOrNull(),
            contentDescription = contentDescription,
            isCircular = false,
            cornerRadius = cornerRadius,
            decodeSizePx = decodeSizePx,
            modifier = modifier,
        )
        return
    }

    val gap = 1.5.dp
    Box(modifier = modifier.clip(shape)) {
        when (distinct.size) {
            2 -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    distinct.forEach { url ->
                        TrackArtwork(
                            artworkUrl = url,
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
            3 -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    TrackArtwork(
                        artworkUrl = distinct[0],
                        contentDescription = contentDescription,
                        isCircular = false,
                        cornerRadius = 0.dp,
                        decodeSizePx = decodeSizePx,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        TrackArtwork(
                            artworkUrl = distinct[1],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                        TrackArtwork(
                            artworkUrl = distinct[2],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        TrackArtwork(
                            artworkUrl = distinct[0],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        TrackArtwork(
                            artworkUrl = distinct[1],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        TrackArtwork(
                            artworkUrl = distinct[2],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        TrackArtwork(
                            artworkUrl = distinct[3],
                            contentDescription = contentDescription,
                            isCircular = false,
                            cornerRadius = 0.dp,
                            decodeSizePx = decodeSizePx,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}
