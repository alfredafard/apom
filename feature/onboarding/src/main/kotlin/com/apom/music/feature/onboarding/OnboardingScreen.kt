package com.apom.music.feature.onboarding

import com.apom.music.core.designsystem.BlurredArtworkBackground
import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.GenreTag
import com.apom.music.core.model.TranslationLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private val MetalObsidian = Color(0xFF0A0A0D)
private val MetalCrimson = Color(0xFF7D1D2E)
private val MetalEmber = Color(0xFFB33845)
private val MetalCardBg = Color(0xFF16151C)

private data class SetupGenreVisual(
    val tag: GenreTag,
    val tagline: String,
    val start: Color,
    val end: Color,
    val query: String,
)

private val SETUP_GENRES = listOf(
    SetupGenreVisual(GenreTag.METAL, "Doom, riffs & raw weight", Color(0xFF141118), Color(0xFF7D1D2E), "doom metal gothic"),
    SetupGenreVisual(GenreTag.ROCK, "Guitars, grit & anthems", Color(0xFF1A2233), Color(0xFF9C4123), "alternative rock"),
    SetupGenreVisual(GenreTag.PERSIAN, "Poetry, tar & fusion", Color(0xFF0E252B), Color(0xFF167B7E), "persian rock fusion"),
    SetupGenreVisual(GenreTag.HIPHOP, "Beats, bars & flow", Color(0xFF171511), Color(0xFF8C6622), "hip hop"),
    SetupGenreVisual(GenreTag.ELECTRONIC, "Synths & night drives", Color(0xFF0E1B2E), Color(0xFF0E7490), "darkwave synthwave"),
    SetupGenreVisual(GenreTag.LOFI, "Warm late-night haze", Color(0xFF1E2034), Color(0xFF7A4E6E), "lofi beats"),
    SetupGenreVisual(GenreTag.POP, "Hooks & bright pulse", Color(0xFF281642), Color(0xFFA83B73), "indie pop"),
    SetupGenreVisual(GenreTag.JAZZ, "Brass & midnight rooms", Color(0xFF1F1611), Color(0xFF865326), "modern jazz"),
    SetupGenreVisual(GenreTag.CLASSICAL, "Strings & epic drama", Color(0xFF141B2D), Color(0xFF4F607A), "cinematic orchestral"),
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferences: ApomPreferences,
    private val deezerCatalogClient: DeezerCatalogClient,
) : ViewModel() {
    private val _metalCovers = MutableStateFlow<List<String>>(emptyList())
    val metalCovers: StateFlow<List<String>> = _metalCovers.asStateFlow()

    private val _genreCovers = MutableStateFlow<Map<GenreTag, String>>(emptyMap())
    val genreCovers: StateFlow<Map<GenreTag, String>> = _genreCovers.asStateFlow()

    init {
        viewModelScope.launch {
            val metalQueries = listOf("Draconian doom metal", "Korn metal", "Deftones alternative metal", "Linkin Park rock")
            val covers = metalQueries.map { q ->
                async {
                    runCatching {
                        deezerCatalogClient.searchTracks(q).getOrDefault(emptyList())
                            .firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull().distinct()
            _metalCovers.value = covers
        }
        viewModelScope.launch {
            val map = SETUP_GENRES.map { spec ->
                async {
                    val art = runCatching {
                        deezerCatalogClient.searchTracks(spec.query).getOrDefault(emptyList())
                            .firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                    }.getOrNull()
                    if (art != null) spec.tag to art else null
                }
            }.awaitAll().filterNotNull().toMap()
            _genreCovers.value = map
        }
    }

    fun saveDownloadFormat(format: DownloadFormat) {
        viewModelScope.launch { preferences.setDownloadFormat(format) }
    }

    fun saveTranslationLanguage(language: TranslationLanguage) {
        viewModelScope.launch { preferences.setTranslationLanguage(language) }
    }

    fun saveDeezerArl(arl: String) {
        viewModelScope.launch { preferences.setDeezerArl(arl) }
    }

    fun saveFavoriteGenres(genres: Set<GenreTag>) {
        viewModelScope.launch { preferences.setFavoriteGenres(genres) }
    }

    fun completeOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            preferences.setOnboardingCompleted(true)
            onDone()
        }
    }
}

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val metalCovers by viewModel.metalCovers.collectAsState()
    val genreCovers by viewModel.genreCovers.collectAsState()
    val context = LocalContext.current

    var step by remember { mutableIntStateOf(0) }
    var permissionsGranted by remember { mutableStateOf(false) }
    var deezerConnected by remember { mutableStateOf(false) }
    var selectedGenres by remember { mutableStateOf<Set<GenreTag>>(setOf(GenreTag.METAL, GenreTag.ROCK)) }
    var selectedFormat by remember { mutableStateOf(DownloadFormat.MP3_320) }
    var selectedLanguage by remember { mutableStateOf(TranslationLanguage.PERSIAN) }
    var showWebLogin by remember { mutableStateOf(false) }
    var showArlDialog by remember { mutableStateOf(false) }
    var manualArl by remember { mutableStateOf("") }

    BackHandler(enabled = showWebLogin || step > 0) {
        when {
            showWebLogin -> showWebLogin = false
            step > 0 -> step -= 1
        }
    }

    val permissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { map ->
        permissionsGranted = map.values.any { it }
        step = 2
    }

    if (showWebLogin) {
        DeezerSignInWebView(
            onArlCaptured = { arl ->
                viewModel.saveDeezerArl(arl)
                deezerConnected = true
                showWebLogin = false
                step = 3
            },
            onCancel = { showWebLogin = false },
        )
        return
    }

    if (showArlDialog) {
        AlertDialog(
            onDismissRequest = { showArlDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MetalCardBg,
            title = { Text("Deezer ARL", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = manualArl,
                    onValueChange = { manualArl = it },
                    label = { Text("Paste arl cookie") },
                    singleLine = true,
                    shape = CircleShape,
                )
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MetalEmber, contentColor = Color.White),
                    onClick = {
                        if (manualArl.isNotBlank()) {
                            viewModel.saveDeezerArl(manualArl)
                            deezerConnected = true
                            manualArl = ""
                            showArlDialog = false
                            step = 3
                        }
                    },
                ) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = { showArlDialog = false }) { Text("Cancel", color = Color.White.copy(alpha = 0.72f)) }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MetalObsidian),
    ) {
        // Moody metal crimson pre-blurred ambient backdrop (zero per-frame blur shader cost)
        BlurredArtworkBackground(
            artworkUrl = metalCovers.firstOrNull(),
            overlayBrush = Brush.verticalGradient(
                0.0f to MetalCrimson.copy(alpha = 0.45f),
                0.45f to MetalObsidian.copy(alpha = 0.84f),
                1.0f to MetalObsidian.copy(alpha = 0.98f),
            ),
            blurRadius = 6,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 22.dp, vertical = 14.dp),
        ) {
            // Sleek header with back button + animated 5-segment progress bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (step > 0) {
                    IconButton(onClick = { step -= 1 }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MetalEmber,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(5) { idx ->
                        val activeColor by animateColorAsState(
                            targetValue = if (idx <= step) MetalEmber else Color.White.copy(alpha = 0.16f),
                            animationSpec = tween(260),
                            label = "setup_seg_$idx",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(activeColor),
                        )
                    }
                }
                Text(
                    text = "${step + 1}/5",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.68f),
                )
            }

            Spacer(Modifier.height(22.dp))

            AnimatedContent(
                targetState = step,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 320f)) { it / 3 * dir } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(spring(dampingRatio = 0.85f, stiffness = 320f)) { -it / 3 * dir } + fadeOut(tween(140)))
                },
                label = "onboarding_step",
            ) { current ->
                when (current) {
                    0 -> WelcomeMetalStep(
                        covers = metalCovers,
                        onContinue = { step = 1 },
                    )
                    1 -> PermissionsStep(
                        granted = permissionsGranted,
                        onGrant = { permissionLauncher.launch(permissions) },
                        onSkip = { step = 2 },
                    )
                    2 -> SignInStep(
                        connected = deezerConnected,
                        onSignIn = { showWebLogin = true },
                        onPasteArl = { showArlDialog = true },
                        onSkip = { step = 3 },
                    )
                    3 -> GenresStep(
                        selectedGenres = selectedGenres,
                        genreCovers = genreCovers,
                        onToggleGenre = { genre ->
                            val next = if (genre in selectedGenres) selectedGenres - genre else selectedGenres + genre
                            selectedGenres = next
                            viewModel.saveFavoriteGenres(next)
                        },
                        onContinue = {
                            viewModel.saveFavoriteGenres(selectedGenres)
                            step = 4
                        },
                    )
                    else -> AudioFormatStep(
                        selected = selectedFormat,
                        selectedLanguage = selectedLanguage,
                        onSelect = {
                            selectedFormat = it
                            viewModel.saveDownloadFormat(it)
                        },
                        onSelectLanguage = {
                            selectedLanguage = it
                            viewModel.saveTranslationLanguage(it)
                        },
                        onFinish = {
                            viewModel.saveFavoriteGenres(selectedGenres)
                            viewModel.completeOnboarding(onFinished)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeMetalStep(
    covers: List<String>,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Dramatic 2x2 Metal Album Art Collage
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .padding(bottom = 24.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetalCollageTile(covers.getOrNull(0), Color(0xFF3E121B), rotation = -3f, Modifier.weight(1f))
                    MetalCollageTile(covers.getOrNull(1), Color(0xFF1F1B29), rotation = 2.5f, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetalCollageTile(covers.getOrNull(2), Color(0xFF28181A), rotation = 2f, Modifier.weight(1f))
                    MetalCollageTile(covers.getOrNull(3), Color(0xFF151924), rotation = -2.5f, Modifier.weight(1f))
                }
            }

            Surface(
                shape = CircleShape,
                color = MetalEmber.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, MetalEmber.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = "APOM • v1.1.0",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFFFFB3BC),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Alfred's Part of Mind",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Forged for heavy riffs, late-night depth, offline local libraries, synced lyrics, and LDAC audio tuning.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.76f),
            )
        }

        Button(
            onClick = onContinue,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MetalObsidian),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Text("Enter APOM", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun MetalCollageTile(
    url: String?,
    fallbackColor: Color,
    rotation: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = fallbackColor,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer { rotationZ = rotation },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.18f),
                modifier = Modifier.size(36.dp),
            )
            if (!url.isNullOrBlank()) {
                val req = remember(url) {
                    ImageRequest.Builder(context).data(url).size(360).crossfade(280).build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PermissionsStep(
    granted: Boolean,
    onGrant: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = CircleShape,
                color = MetalEmber.copy(alpha = 0.22f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = Color(0xFFFFB3BC), modifier = Modifier.size(32.dp))
                }
            }
            Text("Local Music & Controls", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text(
                text = "Allow audio access so APOM plays your offline files anytime, and notifications for lock-screen & background playback controls.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.76f),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGrant,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MetalObsidian),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(if (granted) "Continue" else "Allow access", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Skip for now", color = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun SignInStep(
    connected: Boolean,
    onSignIn: () -> Unit,
    onPasteArl: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(
                shape = CircleShape,
                color = MetalEmber.copy(alpha = 0.22f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = Color(0xFFFFB3BC), modifier = Modifier.size(34.dp))
                }
            }
            Text("Sign in to Deezer", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text(
                text = "Connect your Deezer account for full MP3 streaming, artist radios, playlists, and offline downloads. SoundCloud fallback stays active even if you skip.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.76f),
            )
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (connected) "Deezer account connected" else "Two easy ways to connect",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (connected) Color(0xFF9EF0A9) else Color.White,
                    )
                    Text(
                        text = "Sign in directly with the in-app browser, or paste your ARL cookie manually.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onSignIn,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = MetalEmber, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text("Sign in to Deezer", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
            OutlinedButton(
                onClick = onPasteArl,
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Paste ARL cookie", color = Color.White)
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Skip and use Local / SoundCloud", color = Color.White.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun GenresStep(
    selectedGenres: Set<GenreTag>,
    genreCovers: Map<GenreTag, String>,
    onToggleGenre: (GenreTag) -> Unit,
    onContinue: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        Text("Pick your sound", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Your Feed and mood filters (Focus, Night, Chill, Hype) tune themselves to your choices.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
        )
        Spacer(Modifier.height(14.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val rows = SETUP_GENRES.chunked(2)
            rows.forEachIndexed { idx, pair ->
                item(key = "sg_$idx") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { spec ->
                            val selected = spec.tag in selectedGenres
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 0.96f else 1f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                label = "sg_scale_${spec.tag.name}",
                            )
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleGenre(spec.tag)
                                },
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) MetalEmber else Color.White.copy(alpha = 0.10f),
                                ),
                                color = spec.start,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(112.dp)
                                    .graphicsLayer { scaleX = scale; scaleY = scale },
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.linearGradient(listOf(spec.start, spec.end))),
                                    )
                                    genreCovers[spec.tag]?.let { url ->
                                        val req = remember(url) { ImageRequest.Builder(context).data(url).size(300).crossfade(220).build() }
                                        AsyncImage(model = req, contentDescription = spec.tag.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.80f)))),
                                    )
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = Color(0xFFFFB3BC),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(22.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(12.dp),
                                    ) {
                                        Text(spec.tag.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(spec.tagline, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onContinue,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MetalObsidian),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Text(
                text = if (selectedGenres.isEmpty()) "Skip for now" else "Continue (${selectedGenres.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Composable
private fun AudioFormatStep(
    selected: DownloadFormat,
    selectedLanguage: TranslationLanguage,
    onSelect: (DownloadFormat) -> Unit,
    onSelectLanguage: (TranslationLanguage) -> Unit,
    onFinish: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = CircleShape,
                color = MetalEmber.copy(alpha = 0.22f),
                modifier = Modifier.size(60.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color(0xFFFFB3BC), modifier = Modifier.size(30.dp))
                }
            }
            Text("Downloads & Lyrics", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
            DownloadFormat.entries.forEach { format ->
                val isSelected = format == selected
                Surface(
                    onClick = { onSelect(format) },
                    shape = RoundedCornerShape(22.dp),
                    color = if (isSelected) MetalEmber.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) MetalEmber else Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(format.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                        Text(
                            text = when (format) {
                                DownloadFormat.MP3_320 -> "Best compatibility across cars, players, and devices."
                                DownloadFormat.MP3_VBR -> "Variable bitrate MP3 with smaller file sizes."
                                DownloadFormat.ORIGINAL -> "Direct audio stream without re-encoding for LDAC headsets."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Lyrics translation language", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TranslationLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = lang == selectedLanguage,
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang.nativeLabel) },
                        shape = CircleShape,
                    )
                }
            }
        }
        Button(
            onClick = onFinish,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MetalObsidian),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Text("Launch APOM", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DeezerSignInWebView(
    onArlCaptured: (String) -> Unit,
    onCancel: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MetalObsidian) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sign in to Deezer", style = MaterialTheme.typography.titleMedium, color = Color.White)
                TextButton(onClick = onCancel) { Text("Close", color = Color(0xFFFFB3BC)) }
            }
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                val cookie = CookieManager.getInstance()
                                    .getCookie("https://www.deezer.com")
                                    .orEmpty()
                                val arl = cookie.split(";")
                                    .map { it.trim() }
                                    .firstOrNull { it.startsWith("arl=") }
                                    ?.substringAfter("=")
                                    ?.takeIf { it.length >= 32 }
                                if (arl != null) {
                                    onArlCaptured(arl)
                                }
                            }
                        }
                        loadUrl("https://www.deezer.com/login")
                    }
                },
            )
        }
    }
}
