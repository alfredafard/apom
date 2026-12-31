package com.apom.music.feature.settings

import com.apom.music.core.designsystem.BlurredArtworkBackground
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.datastore.UserSettings
import com.apom.music.core.innertube.DeezerCatalogClient
import com.apom.music.core.model.GenreTag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class GenreVisualSpec(
    val tag: GenreTag,
    val subtitle: String,
    val startColor: Color,
    val endColor: Color,
    val artworkQuery: String,
)

val GENRE_VISUAL_SPECS: List<GenreVisualSpec> = listOf(
    GenreVisualSpec(
        tag = GenreTag.METAL,
        subtitle = "Doom, riffs & raw weight",
        startColor = Color(0xFF151218),
        endColor = Color(0xFF7B1E2E),
        artworkQuery = "doom metal gothic",
    ),
    GenreVisualSpec(
        tag = GenreTag.ROCK,
        subtitle = "Guitars, anthems & grit",
        startColor = Color(0xFF1B2438),
        endColor = Color(0xFFA04324),
        artworkQuery = "alternative rock classic",
    ),
    GenreVisualSpec(
        tag = GenreTag.PERSIAN,
        subtitle = "Poetry, tar & modern fusion",
        startColor = Color(0xFF0E252B),
        endColor = Color(0xFF167B7E),
        artworkQuery = "persian rock fusion",
    ),
    GenreVisualSpec(
        tag = GenreTag.HIPHOP,
        subtitle = "Beats, bars & heavy groove",
        startColor = Color(0xFF181612),
        endColor = Color(0xFF8C6622),
        artworkQuery = "hip hop boom bap",
    ),
    GenreVisualSpec(
        tag = GenreTag.ELECTRONIC,
        subtitle = "Synths, pulse & night drives",
        startColor = Color(0xFF0F1C2E),
        endColor = Color(0xFF0E7490),
        artworkQuery = "synthwave darkwave",
    ),
    GenreVisualSpec(
        tag = GenreTag.LOFI,
        subtitle = "Warm textures to drift by",
        startColor = Color(0xFF1E2034),
        endColor = Color(0xFF7A4E6E),
        artworkQuery = "lofi beats chillhop",
    ),
    GenreVisualSpec(
        tag = GenreTag.POP,
        subtitle = "Hooks, shine & bright energy",
        startColor = Color(0xFF281642),
        endColor = Color(0xFFA83B73),
        artworkQuery = "indie synth pop",
    ),
    GenreVisualSpec(
        tag = GenreTag.JAZZ,
        subtitle = "Brass, warmth & late rooms",
        startColor = Color(0xFF1F1611),
        endColor = Color(0xFF865326),
        artworkQuery = "nu jazz saxophone",
    ),
    GenreVisualSpec(
        tag = GenreTag.CLASSICAL,
        subtitle = "Strings, drama & timeless air",
        startColor = Color(0xFF141B2D),
        endColor = Color(0xFF4F607A),
        artworkQuery = "cinematic orchestral",
    ),
)

@HiltViewModel
class TasteViewModel @Inject constructor(
    private val preferences: ApomPreferences,
    private val deezerCatalogClient: DeezerCatalogClient,
) : ViewModel() {
    val settings: StateFlow<UserSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _genreCovers = MutableStateFlow<Map<GenreTag, String>>(cachedCovers.toMap())
    val genreCovers: StateFlow<Map<GenreTag, String>> = _genreCovers.asStateFlow()

    init {
        loadMissingCovers()
    }

    private fun loadMissingCovers() {
        val missing = GENRE_VISUAL_SPECS.filter { !cachedCovers.containsKey(it.tag) }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val fetched = missing.map { spec ->
                async {
                    val cover = runCatching {
                        deezerCatalogClient.searchTracks(spec.artworkQuery).getOrDefault(emptyList())
                            .firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                    }.getOrNull()
                    if (cover != null) {
                        cachedCovers[spec.tag] = cover
                        spec.tag to cover
                    } else null
                }
            }.awaitAll().filterNotNull()
            if (fetched.isNotEmpty()) {
                _genreCovers.value = cachedCovers.toMap()
            }
        }
    }

    fun toggleGenre(genre: GenreTag) = viewModelScope.launch {
        val current = settings.value.favoriteGenres
        val next = if (genre in current) current - genre else current + genre
        preferences.setFavoriteGenres(next)
    }

    fun clearGenres() = viewModelScope.launch {
        preferences.setFavoriteGenres(emptySet())
    }

    fun setUseLocalInFeed(enabled: Boolean) = viewModelScope.launch {
        preferences.setUseLocalInFeed(enabled)
    }

    fun setSmartRecommendations(enabled: Boolean) = viewModelScope.launch {
        preferences.setSmartRecommendations(enabled)
    }

    fun clearSearchHistory() = viewModelScope.launch {
        preferences.clearSearchHistory()
    }

    fun clearHiddenTracks() = viewModelScope.launch {
        preferences.clearHiddenTracks()
    }

    fun unblockArtist(name: String) = viewModelScope.launch {
        preferences.unblockArtist(name)
    }

    fun clearBlockedArtists() = viewModelScope.launch {
        preferences.clearBlockedArtists()
    }

    fun unfollowArtist(name: String) = viewModelScope.launch {
        preferences.unfollowArtist(name)
    }

    fun clearFollowedArtists() = viewModelScope.launch {
        preferences.clearFollowedArtists()
    }

    companion object {
        private val cachedCovers = ConcurrentHashMap<GenreTag, String>()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasteScreen(
    onBack: () -> Unit,
    viewModel: TasteViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val genreCovers by viewModel.genreCovers.collectAsState()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val bgColor = MaterialTheme.colorScheme.background

    // Use the first selected genre's cover as a subtle ambient blurred header backdrop
    val heroArt = remember(settings.favoriteGenres, genreCovers) {
        settings.favoriteGenres.firstNotNullOfOrNull { genreCovers[it] }
            ?: genreCovers.values.firstOrNull()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Soft pre-blurred atmospheric header wash (zero per-frame blur shader cost)
        BlurredArtworkBackground(
            artworkUrl = heroArt,
            overlayBrush = Brush.verticalGradient(
                0.0f to MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                0.55f to bgColor.copy(alpha = 0.72f),
                1.0f to bgColor,
            ),
            blurRadius = 6,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 10.dp,
                bottom = 112.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    if (settings.favoriteGenres.isNotEmpty()) {
                        TextButton(onClick = viewModel::clearGenres) {
                            Text("Clear (${settings.favoriteGenres.size})")
                        }
                    }
                }
            }

            // Editorial Hero copy
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "TASTE STUDIO",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Text(
                        text = "Shape your sound",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "Pick the worlds you live in. Your For You feed, playlists, and mood mixes (Focus, Night, Chill, Hype) tune themselves around these choices and your local music.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Sleek 2-column visual genre grid with fetched album art + signature gradients
            val rows = GENRE_VISUAL_SPECS.chunked(2)
            rows.forEachIndexed { rowIdx, pair ->
                item(key = "genre_row_$rowIdx") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { spec ->
                            val selected = spec.tag in settings.favoriteGenres
                            GenreVisualCard(
                                spec = spec,
                                artworkUrl = genreCovers[spec.tag],
                                isSelected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleGenre(spec.tag)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            // Recommendation Engine controls
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Feed Intelligence",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        TasteSwitchRow(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Use local music taste",
                            subtitle = "Blend artists from your device storage into online mixes and mood filters",
                            checked = settings.useLocalInFeed,
                            onCheckedChange = viewModel::setUseLocalInFeed,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        TasteSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Smart Like / Dislike learning",
                            subtitle = "Boost artists you like and automatically pull back disliked tracks",
                            checked = settings.smartRecommendations,
                            onCheckedChange = viewModel::setSmartRecommendations,
                        )
                    }
                }
            }

            // History & Signal hygiene
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TasteSignalRow(
                            icon = Icons.Rounded.History,
                            title = "Search history",
                            subtitle = if (settings.recentSearches.isEmpty()) "No saved queries" else "${settings.recentSearches.size} searches shaping your feed",
                            actionLabel = "Clear",
                            enabled = settings.recentSearches.isNotEmpty(),
                            onClick = viewModel::clearSearchHistory,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        TasteSignalRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = "Hidden tracks",
                            subtitle = if (settings.hiddenTrackIds.isEmpty()) "Nothing hidden" else "${settings.hiddenTrackIds.size} marked \"Not interested\"",
                            actionLabel = "Reset",
                            enabled = settings.hiddenTrackIds.isNotEmpty(),
                            onClick = viewModel::clearHiddenTracks,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        TasteSignalRow(
                            icon = Icons.Rounded.Person,
                            title = "Followed artists",
                            subtitle = if (settings.followedArtists.isEmpty()) "Follow bands from any artist page" else "${settings.followedArtists.size} prioritized in your feed",
                            actionLabel = "Clear all",
                            enabled = settings.followedArtists.isNotEmpty(),
                            onClick = viewModel::clearFollowedArtists,
                        )
                        if (settings.followedArtists.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                settings.followedArtists.sorted().forEach { artistName ->
                                    Surface(
                                        onClick = { viewModel.unfollowArtist(artistName) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = artistName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Unfollow $artistName",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        TasteSignalRow(
                            icon = Icons.Rounded.Block,
                            title = "Blocked artists",
                            subtitle = if (settings.blockedArtists.isEmpty()) "No artists blocked" else "${settings.blockedArtists.size} hidden everywhere",
                            actionLabel = "Clear all",
                            enabled = settings.blockedArtists.isNotEmpty(),
                            onClick = viewModel::clearBlockedArtists,
                        )
                        if (settings.blockedArtists.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                settings.blockedArtists.sorted().forEach { artistName ->
                                    Surface(
                                        onClick = { viewModel.unblockArtist(artistName) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = artistName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Unblock $artistName",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(15.dp),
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

        // Floating pill CTA docked cleanly at the bottom
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, bgColor.copy(alpha = 0.92f), bgColor),
                    ),
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Button(
                onClick = onBack,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(
                    text = if (settings.favoriteGenres.isEmpty()) {
                        "Save & Update Feed"
                    } else {
                        "Save & Update Feed (${settings.favoriteGenres.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun GenreVisualCard(
    spec: GenreVisualSpec,
    artworkUrl: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "genre_scale_${spec.tag.name}",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(220),
        label = "genre_border_${spec.tag.name}",
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (isSelected) 0.42f else 0.58f,
        animationSpec = tween(220),
        label = "genre_scrim_${spec.tag.name}",
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(if (isSelected) 2.5.dp else 1.dp, borderColor),
        color = spec.startColor,
        modifier = modifier
            .height(152.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Signature atmospheric gradient always visible instantly (zero blank flash offline)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(spec.startColor, spec.endColor),
                        ),
                    ),
            )
            // Real fetched cover photo blended behind rich genre typography
            if (!artworkUrl.isNullOrBlank()) {
                val req = remember(artworkUrl) {
                    ImageRequest.Builder(context)
                        .data(artworkUrl)
                        .size(420)
                        .crossfade(280)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = spec.tag.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp)
                        .size(48.dp),
                )
            }

            // Smooth readability scrim tinted by genre palette
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to spec.startColor.copy(alpha = scrimAlpha * 0.6f),
                            0.55f to spec.endColor.copy(alpha = scrimAlpha * 0.85f),
                            1.0f to Color.Black.copy(alpha = 0.86f),
                        ),
                    ),
            )

            // Top-right selection badge
            if (isSelected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Bottom editorial title & evocative description
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = spec.tag.label,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TasteSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TasteSignalRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick, enabled = enabled) {
            Text(actionLabel)
        }
    }
}
