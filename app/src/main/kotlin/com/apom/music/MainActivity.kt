package com.apom.music

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.apom.music.core.common.NetworkMonitor
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.designsystem.ApomCopper
import com.apom.music.core.designsystem.ApomTheme
import com.apom.music.core.designsystem.rememberArtworkAccentColor
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.ThemeMode
import com.apom.music.core.model.Track
import com.apom.music.core.player.PlaybackController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var preferences: ApomPreferences
    @Inject lateinit var networkMonitor: NetworkMonitor
    @Inject lateinit var playbackController: PlaybackController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighestRefreshRate()
        handleDeepLink(intent)
        setContent {
            val settings by preferences.settingsFlow.collectAsState(initial = null)
            val isOnline by networkMonitor.isOnline.collectAsState()
            val playback by playbackController.state.collectAsState()
            val loaded = settings
            val songSeedColor = if (loaded != null && !loaded.useDynamicColor) {
                rememberArtworkAccentColor(
                    artworkUrl = playback.currentTrack?.artworkUrl,
                    fallback = ApomCopper,
                )
            } else null

            ApomTheme(
                themeMode = loaded?.themeMode ?: ThemeMode.DARK,
                useDynamicColor = loaded?.useDynamicColor ?: true,
                songSeedColor = songSeedColor,
            ) {
                if (loaded == null) {
                    // Wait for real DataStore state before composing Onboarding/Feed (prevents flash & pop-in).
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {}
                } else {
                    ApomApp(
                        settings = loaded,
                        isOnline = isOnline,
                        playbackController = playbackController,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        requestHighestRefreshRate()
    }

    /**
     * Requests the highest native display refresh rate (e.g. 120Hz on Nothing Phone 2a / LTPO panels)
     * matching the current display resolution so animations and scrolling never drop to 60/90Hz.
     */
    private fun requestHighestRefreshRate() {
        runCatching {
            val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return

            val currentMode = currentDisplay.mode ?: return
            val bestMode = currentDisplay.supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: currentDisplay.supportedModes.maxByOrNull { it.refreshRate }
                ?: return

            val params = window.attributes
            if (params.preferredDisplayModeId != bestMode.modeId || params.preferredRefreshRate != bestMode.refreshRate) {
                params.preferredDisplayModeId = bestMode.modeId
                params.preferredRefreshRate = bestMode.refreshRate
                window.attributes = params
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme != "apom" || uri.host != "track") return
        val id = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return
        val title = uri.getQueryParameter("title").orEmpty().ifBlank { "Shared Track" }
        val artist = uri.getQueryParameter("artist").orEmpty().ifBlank { "Unknown Artist" }
        val art = uri.getQueryParameter("art")?.takeIf { it.startsWith("http") }
        playbackController.playTrack(
            Track(
                id = id,
                title = title,
                artist = artist,
                artworkUrl = art,
                sourceType = SourceType.ONLINE,
            ),
            autoBuildRadio = true,
        )
    }
}
