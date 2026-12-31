package com.apom.music.feature.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.designsystem.EmptyStatePanel
import com.apom.music.core.model.ListeningStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val apomRepository: ApomRepository,
) : ViewModel() {
    val stats: StateFlow<ListeningStats> = apomRepository.observeStats()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ListeningStats(0, 0, 0, 0, emptyList(), emptyList()),
        )

    fun clearHistory() {
        viewModelScope.launch { apomRepository.clearStats() }
    }
}

@Composable
fun StatsScreen(
    onBack: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val stats by viewModel.stats.collectAsState()
    val localRatio = if (stats.totalPlays > 0) stats.localPlays.toFloat() / stats.totalPlays.toFloat() else 0f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text("APOM Recap", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "100% local listening history",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (stats.totalPlays > 0) {
                    TextButton(onClick = viewModel::clearHistory) { Text("Clear") }
                }
            }
        }

        if (stats.totalPlays == 0) {
            item {
                EmptyStatePanel(
                    title = "No stats yet",
                    subtitle = "Play tracks on APOM and your private listening summary will appear here.",
                    icon = { Icon(Icons.Rounded.BarChart, contentDescription = null) },
                )
            }
        } else {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val animatedMinutes by animateIntAsState(
                        targetValue = stats.totalMinutes.toInt(),
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 180f),
                        label = "stats_minutes",
                    )
                    val animatedPlays by animateIntAsState(
                        targetValue = stats.totalPlays,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 180f),
                        label = "stats_plays",
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("$animatedMinutes", style = MaterialTheme.typography.displaySmall)
                            Text("Minutes listened", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("$animatedPlays", style = MaterialTheme.typography.displaySmall)
                            Text("Tracks played", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Local vs Online", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        val animatedRatio by animateFloatAsState(
                            targetValue = localRatio,
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 180f),
                            label = "stats_local_ratio",
                        )
                        LinearProgressIndicator(
                            progress = { animatedRatio },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Local / Saved: ${stats.localPlays}", style = MaterialTheme.typography.bodyMedium)
                            Text("Online: ${stats.onlinePlays}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (stats.topTracks.isNotEmpty()) {
                item { Text("Top Tracks", style = MaterialTheme.typography.titleLarge) }
                items(stats.topTracks, key = { it.key }) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.titleMedium)
                                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${item.count} plays", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (stats.topArtists.isNotEmpty()) {
                item { Text("Top Artists", style = MaterialTheme.typography.titleLarge) }
                items(stats.topArtists, key = { "art_${it.key}" }) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item.label, style = MaterialTheme.typography.titleMedium)
                            Text("${item.minutes} min", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
