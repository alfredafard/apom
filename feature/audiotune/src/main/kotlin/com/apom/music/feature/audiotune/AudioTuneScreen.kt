package com.apom.music.feature.audiotune

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apom.music.core.audio.AudioEffectEngine
import com.apom.music.core.audio.BUILT_IN_EQ_PRESETS
import com.apom.music.core.audio.BuiltInEqPreset
import com.apom.music.core.audio.EQ_BAND_LABELS
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.designsystem.ApomHaptics
import com.apom.music.core.model.AudioProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs

@HiltViewModel
class AudioTuneViewModel @Inject constructor(
    private val audioEffectEngine: AudioEffectEngine,
    private val apomRepository: ApomRepository,
) : ViewModel() {
    val currentDevice = audioEffectEngine.currentDevice
    val activeProfile = audioEffectEngine.activeProfile
    val isSpatializerSupported = audioEffectEngine.isSpatializerSupported

    private val allProfiles: StateFlow<List<AudioProfile>> = apomRepository.observeAudioProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val customPresets: StateFlow<List<AudioProfile>> = allProfiles
        .map { list -> list.filter { !it.isAutoMatched } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savedDeviceProfiles: StateFlow<List<AudioProfile>> = allProfiles
        .map { list -> list.filter { it.isAutoMatched } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun updateBandGain(index: Int, gainDb: Float) {
        val current = activeProfile.value
        val updated = current.bandGainsDb.toMutableList().apply {
            while (size < 10) add(0f)
            this[index] = gainDb
        }
        audioEffectEngine.updateProfile(current.copy(bandGainsDb = updated))
    }

    fun updatePreamp(db: Float) {
        audioEffectEngine.updateProfile(activeProfile.value.copy(preampDb = db))
    }

    fun updateBassBoost(strength: Float) {
        audioEffectEngine.updateProfile(activeProfile.value.copy(bassBoost = strength))
    }

    fun toggleLimiter(enabled: Boolean) {
        audioEffectEngine.updateProfile(activeProfile.value.copy(limiterEnabled = enabled))
    }

    fun toggleSpatializer(enabled: Boolean) {
        audioEffectEngine.updateProfile(activeProfile.value.copy(spatializerEnabled = enabled))
    }

    fun resetFlat() {
        audioEffectEngine.updateProfile(
            activeProfile.value.copy(bandGainsDb = List(10) { 0f }, preampDb = 0f, bassBoost = 0f),
        )
    }

    fun resetToDefault() {
        audioEffectEngine.resetCurrentDeviceToDefault()
    }

    fun applyBuiltInPreset(preset: BuiltInEqPreset) {
        val current = activeProfile.value
        audioEffectEngine.updateProfile(
            current.copy(
                bandGainsDb = preset.bandGainsDb.toList(),
                preampDb = preset.preampDb,
                bassBoost = preset.bassBoost,
            ),
        )
    }

    /** Applies a saved preset to the currently connected output device without overwriting the preset itself. */
    fun applyCustomPreset(preset: AudioProfile) {
        val current = activeProfile.value
        audioEffectEngine.updateProfile(
            current.copy(
                bandGainsDb = preset.bandGainsDb.toList(),
                preampDb = preset.preampDb,
                bassBoost = preset.bassBoost,
                limiterEnabled = preset.limiterEnabled,
                spatializerEnabled = preset.spatializerEnabled,
            ),
        )
    }

    fun saveCurrentAsCustomPreset(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val current = activeProfile.value
        val preset = AudioProfile(
            id = "preset_${System.currentTimeMillis()}",
            name = clean,
            deviceKey = "preset:${clean.lowercase()}",
            deviceDisplayName = "Custom preset",
            bandGainsDb = List(10) { i -> current.bandGainsDb.getOrElse(i) { 0f } },
            preampDb = current.preampDb,
            bassBoost = current.bassBoost,
            spatializerEnabled = current.spatializerEnabled,
            limiterEnabled = current.limiterEnabled,
            isAutoMatched = false,
        )
        viewModelScope.launch(Dispatchers.IO) {
            apomRepository.saveAudioProfile(preset)
        }
    }

    fun deleteCustomPreset(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            apomRepository.deleteAudioProfile(id)
        }
    }

    fun applySavedDeviceProfile(profile: AudioProfile) {
        audioEffectEngine.updateProfile(profile)
    }

    fun dolbyIntent() = audioEffectEngine.createDolbyPanelIntent()
}

@Composable
fun AudioTuneScreen(
    onBack: () -> Unit,
    viewModel: AudioTuneViewModel = hiltViewModel(),
) {
    val device by viewModel.currentDevice.collectAsState()
    val profile by viewModel.activeProfile.collectAsState()
    val customPresets by viewModel.customPresets.collectAsState()
    val savedDeviceProfiles by viewModel.savedDeviceProfiles.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current

    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Reset Audio Tune?") },
            text = {
                Text("Restore default EQ curve, preamp, bass boost, limiter, and spatializer for ${device.name}. Your saved custom presets stay safe.")
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    onClick = {
                        ApomHaptics.confirm(view)
                        viewModel.resetToDefault()
                        showResetConfirm = false
                    },
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Save EQ Preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Save your current 10-band curve, preamp, bass boost, and limiter as a reusable preset.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newPresetName,
                        onValueChange = { newPresetName = it },
                        label = { Text("Preset name") },
                        placeholder = { Text("e.g. My LDAC Metal") },
                        singleLine = true,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    enabled = newPresetName.isNotBlank(),
                    onClick = {
                        viewModel.saveCurrentAsCustomPreset(newPresetName)
                        newPresetName = ""
                        showSavePresetDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            },
        )
    }

    val matchingBuiltInId = remember(profile.bandGainsDb, profile.preampDb, profile.bassBoost) {
        BUILT_IN_EQ_PRESETS.firstOrNull { preset ->
            curvesMatch(profile.bandGainsDb, preset.bandGainsDb) &&
                abs(profile.preampDb - preset.preampDb) < 0.15f &&
                abs(profile.bassBoost - preset.bassBoost) < 0.03f
        }?.id
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text("Audio Tune", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Per-device EQ, Presets & Dolby Atmos",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    onClick = {
                        ApomHaptics.softTap(view)
                        showResetConfirm = true
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset to default",
                            modifier = Modifier.size(18.dp),
                        )
                        Text("Reset", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Active output device card
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = when {
                            device.isBluetooth -> Icons.Rounded.BluetoothAudio
                            device.isWired -> Icons.Rounded.Headphones
                            else -> Icons.Rounded.Speaker
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "${device.codecLabel ?: "Standard"} • Auto-profile active",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        // System Dolby Atmos shortcut
        item {
            Button(
                onClick = {
                    runCatching { context.startActivity(viewModel.dolbyIntent()) }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
            ) {
                Icon(Icons.Rounded.SurroundSound, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open System Dolby Atmos / Sound Effects")
            }
        }

        // Live EQ Curve + Built-in Preset Pills + Save Custom Preset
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
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("EQ Curve & Presets", style = MaterialTheme.typography.titleMedium)
                        }
                        TextButton(onClick = { showSavePresetDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }

                    EqCurveCanvas(
                        bandGainsDb = profile.bandGainsDb,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BUILT_IN_EQ_PRESETS.forEach { preset ->
                            val selected = preset.id == matchingBuiltInId
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.applyBuiltInPreset(preset) },
                                label = { Text(preset.name) },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // User Custom Presets section
        if (customPresets.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("My Presets (${customPresets.size})", style = MaterialTheme.typography.titleLarge)
                }
            }
            items(customPresets, key = { it.id }) { preset ->
                val isActiveMatch = curvesMatch(profile.bandGainsDb, preset.bandGainsDb) &&
                    abs(profile.preampDb - preset.preampDb) < 0.15f &&
                    abs(profile.bassBoost - preset.bassBoost) < 0.03f
                Surface(
                    onClick = { viewModel.applyCustomPreset(preset) },
                    shape = RoundedCornerShape(22.dp),
                    color = if (isActiveMatch) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isActiveMatch) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Preamp ${if (preset.preampDb >= 0) "+" else ""}${"%.1f".format(preset.preampDb)} dB • Bass ${(preset.bassBoost * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isActiveMatch) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        IconButton(onClick = { viewModel.deleteCustomPreset(preset.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete preset",
                                tint = if (isActiveMatch) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }

        // Preamp, Bass Boost, Limiter, Spatializer
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Preamp", style = MaterialTheme.typography.titleMedium)
                        Text("${"%.1f".format(profile.preampDb)} dB", style = MaterialTheme.typography.labelLarge)
                    }
                    Slider(
                        value = profile.preampDb,
                        onValueChange = viewModel::updatePreamp,
                        valueRange = -12f..12f,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bass Boost", style = MaterialTheme.typography.titleMedium)
                        Text("${(profile.bassBoost * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                    }
                    Slider(
                        value = profile.bassBoost,
                        onValueChange = viewModel::updateBassBoost,
                        valueRange = 0f..1f,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Limiter (anti-clipping)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Protects LDAC dynamics at high gain",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = profile.limiterEnabled, onCheckedChange = viewModel::toggleLimiter)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spatial Audio Hint", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (viewModel.isSpatializerSupported) "Device Spatializer supported" else "Uses system fallback",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = profile.spatializerEnabled, onCheckedChange = viewModel::toggleSpatializer)
                    }
                }
            }
        }

        // 10-band EQ sliders
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("10-Band Equalizer", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                shape = CircleShape,
                                onClick = viewModel::resetFlat,
                            ) { Text("Flat") }
                            Button(
                                shape = CircleShape,
                                onClick = { showSavePresetDialog = true },
                            ) { Text("Save") }
                        }
                    }
                    EQ_BAND_LABELS.forEachIndexed { index, label ->
                        val gain = profile.bandGainsDb.getOrElse(index) { 0f }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${label}Hz",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.width(50.dp),
                            )
                            Slider(
                                value = gain,
                                onValueChange = { viewModel.updateBandGain(index, it) },
                                valueRange = -12f..12f,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${if (gain >= 0) "+" else ""}${"%.1f".format(gain)}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.width(38.dp),
                            )
                        }
                    }
                }
            }
        }

        if (savedDeviceProfiles.isNotEmpty()) {
            item {
                Text("Saved Device Profiles", style = MaterialTheme.typography.titleLarge)
            }
            items(savedDeviceProfiles, key = { it.id }) { saved ->
                Surface(
                    onClick = { viewModel.applySavedDeviceProfile(saved) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(saved.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = saved.deviceDisplayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun EqCurveCanvas(
    bandGainsDb: List<Float>,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    val nodeBgColor = MaterialTheme.colorScheme.surfaceContainer

    // Animate all 10 bands with crisp spring physics when switching presets
    val animatedGains = List(10) { i ->
        val animated by animateFloatAsState(
            targetValue = bandGainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 280f),
            label = "eq_band_$i",
        )
        animated
    }

    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val w = size.width
            val h = size.height
            val padY = 10.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)
            val midY = h / 2f

            // Subtle reference grid (-6, 0, +6 dB)
            val plus6Y = padY + usableH * 0.25f
            val minus6Y = padY + usableH * 0.75f
            drawLine(gridColor, Offset(0f, plus6Y), Offset(w, plus6Y), strokeWidth = 1.dp.toPx(), pathEffect = dashEffect)
            drawLine(zeroLineColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2.dp.toPx())
            drawLine(gridColor, Offset(0f, minus6Y), Offset(w, minus6Y), strokeWidth = 1.dp.toPx(), pathEffect = dashEffect)

            val padX = 12.dp.toPx()
            val usableW = (w - padX * 2f).coerceAtLeast(1f)
            val points = animatedGains.mapIndexed { idx, gain ->
                val x = padX + usableW * (idx / 9f)
                val normalized = (12f - gain) / 24f // +12 at top, -12 at bottom
                val y = padY + usableH * normalized
                Offset(x, y)
            }

            curvePath.reset()
            fillPath.reset()
            curvePath.moveTo(points.first().x, points.first().y)
            fillPath.moveTo(points.first().x, h)
            fillPath.lineTo(points.first().x, points.first().y)

            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val ctrlX = (p0.x + p1.x) / 2f
                curvePath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                fillPath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
            }
            fillPath.lineTo(points.last().x, h)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.34f),
                        Color.Transparent,
                    ),
                ),
            )
            drawPath(
                path = curvePath,
                color = lineColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            points.forEach { pt ->
                drawCircle(color = nodeBgColor, radius = 5.5.dp.toPx(), center = pt)
                drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = pt)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("31", "125", "500", "2K", "8K", "16K").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun curvesMatch(a: List<Float>, b: List<Float>): Boolean =
    (0 until 10).all { i -> abs(a.getOrElse(i) { 0f } - b.getOrElse(i) { 0f }) < 0.15f }
