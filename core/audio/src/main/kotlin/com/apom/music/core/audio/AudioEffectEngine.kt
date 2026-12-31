package com.apom.music.core.audio

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Spatializer
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.model.AudioProfile
import com.apom.music.core.model.OutputDeviceInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

val EQ_BAND_FREQUENCIES_HZ = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
val EQ_BAND_LABELS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

data class BuiltInEqPreset(
    val id: String,
    val name: String,
    val bandGainsDb: List<Float>,
    val preampDb: Float,
    val bassBoost: Float,
)

val BUILT_IN_EQ_PRESETS: List<BuiltInEqPreset> = listOf(
    BuiltInEqPreset(
        id = "builtin_flat",
        name = "Flat",
        bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        preampDb = 0f,
        bassBoost = 0f,
    ),
    BuiltInEqPreset(
        id = "builtin_metal_rock",
        name = "Metal / Rock",
        bandGainsDb = listOf(4.0f, 3.0f, 1.0f, -1.5f, -2.0f, 0.0f, 2.0f, 3.5f, 4.0f, 3.0f),
        preampDb = -1.5f,
        bassBoost = 0.25f,
    ),
    BuiltInEqPreset(
        id = "builtin_bass_head",
        name = "Bass Head",
        bandGainsDb = listOf(6.0f, 5.0f, 3.5f, 1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 1.0f),
        preampDb = -2.5f,
        bassBoost = 0.55f,
    ),
    BuiltInEqPreset(
        id = "builtin_ldac_ref",
        name = "LDAC Reference",
        bandGainsDb = listOf(1.5f, 1.0f, 0.5f, 0.0f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f),
        preampDb = -1.0f,
        bassBoost = 0.12f,
    ),
    BuiltInEqPreset(
        id = "builtin_vocal",
        name = "Vocal",
        bandGainsDb = listOf(-1.5f, -1.0f, 0.0f, 1.5f, 3.5f, 4.0f, 3.0f, 1.5f, 0.5f, 0.0f),
        preampDb = -1.0f,
        bassBoost = 0.05f,
    ),
    BuiltInEqPreset(
        id = "builtin_late_night",
        name = "Late Night",
        bandGainsDb = listOf(2.5f, 2.0f, 1.0f, 0.0f, 0.5f, 0.0f, -1.0f, -2.0f, -3.0f, -3.5f),
        preampDb = 0f,
        bassBoost = 0.20f,
    ),
    BuiltInEqPreset(
        id = "builtin_electronic",
        name = "Electronic",
        bandGainsDb = listOf(4.5f, 3.5f, 1.5f, 0.0f, -1.0f, 0.5f, 1.5f, 3.0f, 3.5f, 2.5f),
        preampDb = -2.0f,
        bassBoost = 0.40f,
    ),
    BuiltInEqPreset(
        id = "builtin_acoustic",
        name = "Acoustic",
        bandGainsDb = listOf(1.5f, 1.5f, 1.0f, 0.5f, 1.0f, 1.5f, 2.0f, 2.0f, 1.5f, 1.0f),
        preampDb = -0.5f,
        bassBoost = 0.10f,
    ),
)

@Singleton
class AudioEffectEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apomRepository: ApomRepository,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val dspDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + dspDispatcher)

    @Volatile
    private var currentSessionId: Int = 0
    @Volatile
    private var volumeNormalizationEnabled: Boolean = false
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var persistJob: Job? = null

    private val _currentDevice = MutableStateFlow(detectActiveOutputDevice())
    val currentDevice: StateFlow<OutputDeviceInfo> = _currentDevice.asStateFlow()

    private val _activeProfile = MutableStateFlow(defaultProfileFor(_currentDevice.value))
    val activeProfile: StateFlow<AudioProfile> = _activeProfile.asStateFlow()

    val isSpatializerSupported: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            runCatching {
                audioManager.spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
            }.getOrDefault(false)
        } else {
            false
        }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            onOutputDeviceChanged()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            onOutputDeviceChanged()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        onOutputDeviceChanged()
    }

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == currentSessionId) return
        currentSessionId = audioSessionId
        // Run all AudioFlinger Binder IPC (DynamicsProcessing, BassBoost, broadcast) off the Main thread!
        scope.launch {
            if (currentSessionId != audioSessionId) return@launch
            releaseEffectsInternal()

            runCatching {
                val openIntent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
                context.sendBroadcast(openIntent)
            }

            runCatching {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1,
                    true, EQ_BAND_FREQUENCIES_HZ.size,
                    false, 0,
                    true, EQ_BAND_FREQUENCIES_HZ.size,
                    true,
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, config).apply {
                    enabled = true
                }
            }

            runCatching {
                bassBoost = BassBoost(0, audioSessionId).apply {
                    enabled = true
                }
            }

            runCatching {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                    enabled = volumeNormalizationEnabled
                    setTargetGain(if (volumeNormalizationEnabled) 180 else 0)
                }
            }

            applyProfileToEffects(_activeProfile.value)
        }
    }

    fun setVolumeNormalization(enabled: Boolean) {
        volumeNormalizationEnabled = enabled
        scope.launch {
            runCatching {
                loudnessEnhancer?.apply {
                    this.enabled = enabled
                    setTargetGain(if (enabled) 180 else 0)
                }
            }
            applyProfileToEffects(_activeProfile.value)
        }
    }

    fun updateProfile(profile: AudioProfile, persist: Boolean = true) {
        _activeProfile.value = profile
        scope.launch { applyProfileToEffects(profile) }
        if (persist) {
            persistJob?.cancel()
            persistJob = scope.launch(Dispatchers.IO) {
                delay(250L)
                apomRepository.saveAudioProfile(profile)
            }
        }
    }

    fun resetCurrentDeviceToDefault() {
        val default = defaultProfileFor(_currentDevice.value)
        _activeProfile.value = default
        persistJob?.cancel()
        scope.launch {
            applyProfileToEffects(default)
        }
        scope.launch(Dispatchers.IO) {
            apomRepository.deleteAudioProfile(default.id)
        }
    }

    fun createDolbyPanelIntent(): Intent =
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentSessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        }

    private fun onOutputDeviceChanged() {
        val device = detectActiveOutputDevice()
        _currentDevice.value = device
        scope.launch(Dispatchers.IO) {
            val saved = apomRepository.getAudioProfileForDevice(device.key)
            val resolved = saved ?: defaultProfileFor(device)
            _activeProfile.value = resolved
            scope.launch { applyProfileToEffects(resolved) }
        }
    }

    private fun applyProfileToEffects(profile: AudioProfile) {
        runCatching {
            dynamicsProcessing?.let { dp ->
                dp.setInputGainAllChannelsTo(profile.preampDb.coerceIn(-12f, 12f))
                val eq = DynamicsProcessing.Eq(true, true, EQ_BAND_FREQUENCIES_HZ.size)
                EQ_BAND_FREQUENCIES_HZ.forEachIndexed { index, cutoff ->
                    val band = eq.getBand(index)
                    band.isEnabled = true
                    band.cutoffFrequency = cutoff
                    band.gain = profile.bandGainsDb.getOrElse(index) { 0f }.coerceIn(-12f, 12f)
                }
                dp.setPreEqAllChannelsTo(eq)
                val enableLimiter = profile.limiterEnabled || volumeNormalizationEnabled
                dp.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        enableLimiter,
                        enableLimiter,
                        0,
                        if (volumeNormalizationEnabled) 2f else 1f,
                        if (volumeNormalizationEnabled) 120f else 60f,
                        if (volumeNormalizationEnabled) 6f else 4f,
                        if (volumeNormalizationEnabled) -1.5f else -1.0f,
                        0f,
                    ),
                )
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength((profile.bassBoost.coerceIn(0f, 1f) * 1000f).toInt().toShort())
                }
            }
        }
    }

    private fun detectActiveOutputDevice(): OutputDeviceInfo {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bt = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }
        if (bt != null) {
            val rawName = bt.productName?.toString()?.trim().orEmpty().ifBlank { "Bluetooth Headset" }
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { bt.address.orEmpty() }.getOrDefault("")
            } else ""
            val key = if (address.isNotBlank()) "bt:$address" else "bt_name:$rawName"
            val codecHint = if (rawName.contains("LDAC", ignoreCase = true) ||
                rawName.contains("WH-", ignoreCase = true) ||
                rawName.contains("WF-", ignoreCase = true)
            ) {
                "LDAC-ready"
            } else {
                "Bluetooth A2DP"
            }
            return OutputDeviceInfo(
                key = key,
                name = rawName,
                isBluetooth = true,
                isWired = false,
                codecLabel = codecHint,
            )
        }
        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            val rawName = wired.productName?.toString()?.trim().orEmpty().ifBlank { "Wired / USB DAC" }
            return OutputDeviceInfo(
                key = "wired:$rawName",
                name = rawName,
                isBluetooth = false,
                isWired = true,
                codecLabel = "Direct PCM",
            )
        }
        return OutputDeviceInfo(
            key = "default_speaker",
            name = "Phone Speaker",
            isBluetooth = false,
            isWired = false,
            codecLabel = "Built-in",
        )
    }

    private fun defaultProfileFor(device: OutputDeviceInfo): AudioProfile = AudioProfile(
        id = "profile_${device.key}",
        name = "${device.name} Preset",
        deviceKey = device.key,
        deviceDisplayName = device.name,
        bandGainsDb = if (device.isBluetooth) {
            listOf(1.5f, 1.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f, 1.0f)
        } else {
            List(10) { 0f }
        },
        preampDb = 0f,
        bassBoost = if (device.isBluetooth) 0.15f else 0f,
        spatializerEnabled = false,
        limiterEnabled = true,
    )

    fun releaseEffects() {
        scope.launch { releaseEffectsInternal() }
    }

    private fun releaseEffectsInternal() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        dynamicsProcessing = null
        bassBoost = null
        loudnessEnhancer = null
    }
}
