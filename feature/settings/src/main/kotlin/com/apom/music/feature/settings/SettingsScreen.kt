package com.apom.music.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apom.music.core.audio.WaveformExtractor
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.datastore.UserSettings
import com.apom.music.core.designsystem.ApomLogoMark
import com.apom.music.core.model.AudioProfile
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.GenreTag
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.LyricsDisplayMode
import com.apom.music.core.model.ShareLinkFormat
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.ThemeMode
import com.apom.music.core.model.Track
import com.apom.music.core.model.TranslationLanguage
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.ui.platform.LocalContext
import com.apom.music.feature.onboarding.DeezerSignInWebView
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: ApomPreferences,
    private val apomRepository: ApomRepository,
    private val waveformExtractor: WaveformExtractor,
    private val updateChecker: GitHubUpdateChecker,
) : ViewModel() {
    val settings: StateFlow<UserSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _cacheSizeMb = MutableStateFlow(0f)
    val cacheSizeMb: StateFlow<Float> = _cacheSizeMb.asStateFlow()

    private val _artworkCacheSizeMb = MutableStateFlow(0f)
    val artworkCacheSizeMb: StateFlow<Float> = _artworkCacheSizeMb.asStateFlow()

    private val _waveformCacheSizeMb = MutableStateFlow(0f)
    val waveformCacheSizeMb: StateFlow<Float> = _waveformCacheSizeMb.asStateFlow()

    private val _statusNotice = MutableStateFlow<String?>(null)
    val statusNotice: StateFlow<String?> = _statusNotice.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    fun checkForUpdates() {
        if (_updateState.value is UpdateCheckState.Checking) return
        viewModelScope.launch {
            _updateState.value = UpdateCheckState.Checking
            _updateState.value = updateChecker.checkLatestRelease()
        }
    }

    fun dismissUpdateDialog() {
        _updateState.value = UpdateCheckState.Idle
    }

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val (streamBytes, artBytes, waveBytes) = withContext(Dispatchers.IO) {
                Triple(
                    dirSizeBytes(File(context.cacheDir, "deezer_streams")),
                    dirSizeBytes(File(context.cacheDir, "coil_artwork_cache")),
                    waveformExtractor.diskCacheSizeBytes(),
                )
            }
            _cacheSizeMb.value = streamBytes / (1024f * 1024f)
            _artworkCacheSizeMb.value = artBytes / (1024f * 1024f)
            _waveformCacheSizeMb.value = waveBytes / (1024f * 1024f)
        }
    }

    private fun dirSizeBytes(dir: File): Long =
        if (!dir.exists()) 0L else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clearStreamCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "deezer_streams")
                if (dir.exists()) dir.deleteRecursively()
            }
            refreshCacheSize()
            _statusNotice.value = "Stream cache cleared."
        }
    }

    fun clearArtworkCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "coil_artwork_cache")
                if (dir.exists()) dir.deleteRecursively()
            }
            refreshCacheSize()
            _statusNotice.value = "Artwork cache cleared."
        }
    }

    fun clearWaveformCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { waveformExtractor.clearDiskCache() }
            refreshCacheSize()
            _statusNotice.value = "Waveform cache cleared."
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) { buildBackupJson() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toString(2).toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open destination file")
                }
            }.onSuccess {
                _statusNotice.value = "Backup exported successfully."
            }.onFailure { err ->
                _statusNotice.value = "Export failed: ${err.message ?: "unknown error"}"
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read backup file")
                }
                withContext(Dispatchers.IO) { restoreBackupJson(JSONObject(raw)) }
            }.onSuccess { countMsg ->
                _statusNotice.value = "Backup restored ($countMsg)."
            }.onFailure { err ->
                _statusNotice.value = "Import failed: ${err.message ?: "invalid JSON"}"
            }
        }
    }

    private suspend fun buildBackupJson(): JSONObject {
        val st = preferences.currentSettings()
        val playlists = apomRepository.observePlaylists().first().filterNot { it.isRemote }
        val likedTracks = apomRepository.observeLikedTracks().first()
        val eqProfiles = apomRepository.observeAudioProfiles().first()

        val prefsObj = JSONObject().apply {
            put("themeMode", st.themeMode.name)
            put("useDynamicColor", st.useDynamicColor)
            put("downloadFormat", st.downloadFormat.name)
            put("downloadFolder", st.downloadFolder)
            put("lyricsDisplayMode", st.lyricsDisplayMode.name)
            put("translationLanguage", st.translationLanguage.name)
            put("autoOpenLocalWhenOffline", st.autoOpenLocalWhenOffline)
            put("autoRadioQueue", st.autoRadioQueue)
            put("volumeNormalization", st.volumeNormalization)
            put("useLocalInFeed", st.useLocalInFeed)
            put("smartRecommendations", st.smartRecommendations)
            put("shareLinkFormat", st.shareLinkFormat.name)
            put("localOnlyMode", st.localOnlyMode)
            put("favoriteGenres", JSONArray(st.favoriteGenres.map { it.name }))
            put("blockedArtists", JSONArray(st.blockedArtists.toList()))
            put("followedArtists", JSONArray(st.followedArtists.toList()))
        }

        val likedArr = JSONArray().apply {
            likedTracks.forEach { put(trackToJson(it)) }
        }

        val plArr = JSONArray().apply {
            for (pl in playlists) {
                val tracks = apomRepository.observePlaylistTracks(pl.id).first()
                put(
                    JSONObject().apply {
                        put("title", pl.title)
                        put("description", pl.description)
                        put("tracks", JSONArray().apply { tracks.forEach { put(trackToJson(it)) } })
                    },
                )
            }
        }

        val eqArr = JSONArray().apply {
            eqProfiles.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("deviceKey", p.deviceKey)
                        put("deviceDisplayName", p.deviceDisplayName)
                        put("bandGainsDb", JSONArray(p.bandGainsDb.map { it.toDouble() }))
                        put("preampDb", p.preampDb.toDouble())
                        put("bassBoost", p.bassBoost.toDouble())
                        put("spatializerEnabled", p.spatializerEnabled)
                        put("limiterEnabled", p.limiterEnabled)
                    },
                )
            }
        }

        return JSONObject().apply {
            put("app", "APOM")
            put("version", 1)
            put("exportedAtMs", System.currentTimeMillis())
            put("preferences", prefsObj)
            put("likedTracks", likedArr)
            put("playlists", plArr)
            put("eqProfiles", eqArr)
        }
    }

    private suspend fun restoreBackupJson(root: JSONObject): String {
        var restoredPlaylists = 0
        var restoredLikes = 0
        var restoredEq = 0

        root.optJSONObject("preferences")?.let { p ->
            p.optString("themeMode").takeIf { it.isNotBlank() }?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()?.let { m -> preferences.setThemeMode(m) }
            }
            if (p.has("useDynamicColor")) preferences.setUseDynamicColor(p.optBoolean("useDynamicColor", true))
            p.optString("downloadFormat").takeIf { it.isNotBlank() }?.let {
                runCatching { DownloadFormat.valueOf(it) }.getOrNull()?.let { f -> preferences.setDownloadFormat(f) }
            }
            p.optString("downloadFolder").takeIf { it.isNotBlank() }?.let { preferences.setDownloadFolder(it) }
            p.optString("lyricsDisplayMode").takeIf { it.isNotBlank() }?.let {
                runCatching { LyricsDisplayMode.valueOf(it) }.getOrNull()?.let { m -> preferences.setLyricsDisplayMode(m) }
            }
            p.optString("translationLanguage").takeIf { it.isNotBlank() }?.let {
                runCatching { TranslationLanguage.valueOf(it) }.getOrNull()?.let { l -> preferences.setTranslationLanguage(l) }
            }
            if (p.has("autoOpenLocalWhenOffline")) preferences.setAutoOpenLocalWhenOffline(p.optBoolean("autoOpenLocalWhenOffline", true))
            if (p.has("autoRadioQueue")) preferences.setAutoRadioQueue(p.optBoolean("autoRadioQueue", true))
            if (p.has("volumeNormalization")) preferences.setVolumeNormalization(p.optBoolean("volumeNormalization", false))
            if (p.has("useLocalInFeed")) preferences.setUseLocalInFeed(p.optBoolean("useLocalInFeed", true))
            if (p.has("smartRecommendations")) preferences.setSmartRecommendations(p.optBoolean("smartRecommendations", true))
            if (p.has("localOnlyMode")) preferences.setLocalOnlyMode(p.optBoolean("localOnlyMode", false))
            p.optString("shareLinkFormat").takeIf { it.isNotBlank() }?.let {
                runCatching { ShareLinkFormat.valueOf(it) }.getOrNull()?.let { s -> preferences.setShareLinkFormat(s) }
            }
            p.optJSONArray("favoriteGenres")?.let { arr ->
                val genres = buildSet {
                    for (i in 0 until arr.length()) {
                        runCatching { GenreTag.valueOf(arr.optString(i)) }.getOrNull()?.let(::add)
                    }
                }
                if (genres.isNotEmpty()) preferences.setFavoriteGenres(genres)
            }
            p.optJSONArray("blockedArtists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { preferences.blockArtist(it) }
                }
            }
            p.optJSONArray("followedArtists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { preferences.followArtist(it) }
                }
            }
        }

        root.optJSONArray("likedTracks")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let(::trackFromJson)?.let { tr ->
                    apomRepository.setLikeStatus(tr, LikeStatus.LIKED)
                    restoredLikes++
                }
            }
        }

        root.optJSONArray("playlists")?.let { arr ->
            val existingTitles = apomRepository.observePlaylists().first().map { it.title.lowercase() }.toSet()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isBlank() || title.lowercase() in existingTitles) continue
                val id = apomRepository.createLocalPlaylist(title, obj.optString("description", ""))
                val trArr = obj.optJSONArray("tracks")
                val tracks = buildList {
                    if (trArr != null) {
                        for (j in 0 until trArr.length()) {
                            trArr.optJSONObject(j)?.let(::trackFromJson)?.let(::add)
                        }
                    }
                }
                if (tracks.isNotEmpty()) apomRepository.addTracksToPlaylist(id, tracks)
                restoredPlaylists++
            }
        }

        root.optJSONArray("eqProfiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val gainsArr = obj.optJSONArray("bandGainsDb") ?: continue
                val gains = List(gainsArr.length()) { idx -> gainsArr.optDouble(idx, 0.0).toFloat() }
                apomRepository.saveAudioProfile(
                    AudioProfile(
                        id = obj.optString("id").ifBlank { "restored_$i" },
                        name = obj.optString("name", "Restored Preset"),
                        deviceKey = obj.optString("deviceKey", "custom"),
                        deviceDisplayName = obj.optString("deviceDisplayName", "Custom"),
                        bandGainsDb = gains,
                        preampDb = obj.optDouble("preampDb", 0.0).toFloat(),
                        bassBoost = obj.optDouble("bassBoost", 0.0).toFloat(),
                        spatializerEnabled = obj.optBoolean("spatializerEnabled", false),
                        limiterEnabled = obj.optBoolean("limiterEnabled", true),
                    ),
                )
                restoredEq++
            }
        }

        return "$restoredPlaylists playlists, $restoredLikes likes, $restoredEq EQ presets"
    }

    private fun trackToJson(t: Track): JSONObject = JSONObject().apply {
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
    }

    private fun trackFromJson(o: JSONObject): Track? {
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
        )
    }

    fun clearNotice() {
        _statusNotice.value = null
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { preferences.setUseDynamicColor(enabled) }
    fun setDownloadFormat(format: DownloadFormat) = viewModelScope.launch { preferences.setDownloadFormat(format) }
    fun setDownloadFolder(folder: String) = viewModelScope.launch { preferences.setDownloadFolder(folder) }
    fun setLyricsDisplayMode(mode: LyricsDisplayMode) = viewModelScope.launch { preferences.setLyricsDisplayMode(mode) }
    fun setTranslationLanguage(language: TranslationLanguage) = viewModelScope.launch {
        preferences.setTranslationLanguage(language)
    }
    fun setAutoLocalOffline(enabled: Boolean) = viewModelScope.launch { preferences.setAutoOpenLocalWhenOffline(enabled) }
    fun setAutoRadio(enabled: Boolean) = viewModelScope.launch { preferences.setAutoRadioQueue(enabled) }
    fun setVolumeNormalization(enabled: Boolean) = viewModelScope.launch { preferences.setVolumeNormalization(enabled) }
    fun setShareLinkFormat(format: ShareLinkFormat) = viewModelScope.launch { preferences.setShareLinkFormat(format) }
    fun setUseLocalInFeed(enabled: Boolean) = viewModelScope.launch { preferences.setUseLocalInFeed(enabled) }
    fun setSmartRecommendations(enabled: Boolean) = viewModelScope.launch { preferences.setSmartRecommendations(enabled) }
    fun setLocalOnlyMode(enabled: Boolean) = viewModelScope.launch { preferences.setLocalOnlyMode(enabled) }
    fun toggleFavoriteGenre(genre: GenreTag) = viewModelScope.launch {
        val current = settings.value.favoriteGenres
        val next = if (genre in current) current - genre else current + genre
        preferences.setFavoriteGenres(next)
    }
    fun clearSearchHistory() = viewModelScope.launch {
        preferences.clearSearchHistory()
        _statusNotice.value = "Search history cleared."
    }
    fun clearHiddenTracks() = viewModelScope.launch {
        preferences.clearHiddenTracks()
        _statusNotice.value = "Hidden tracks reset."
    }
    fun saveDeezerArl(arl: String) = viewModelScope.launch { preferences.setDeezerArl(arl) }
    fun signOutDeezer() = viewModelScope.launch { preferences.clearDeezerArl() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onOpenAudioTune: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenTaste: () -> Unit,
    onOpenAbout: () -> Unit,
    bottomPadding: PaddingValues,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val cacheSizeMb by viewModel.cacheSizeMb.collectAsState()
    val artworkCacheSizeMb by viewModel.artworkCacheSizeMb.collectAsState()
    val waveformCacheSizeMb by viewModel.waveformCacheSizeMb.collectAsState()
    val statusNotice by viewModel.statusNotice.collectAsState()
    val updateState by viewModel.updateState.collectAsState()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importBackupFromUri(uri)
    }
    val context = LocalContext.current
    val appVersion = remember(context) { getAppVersionName(context) }

    UpdateCheckDialog(
        state = updateState,
        onRetry = viewModel::checkForUpdates,
        onDismiss = viewModel::dismissUpdateDialog,
    )

    var showDeezerLogin by remember { mutableStateOf(false) }
    BackHandler(enabled = showDeezerLogin) { showDeezerLogin = false }
    var showArlDialog by remember { mutableStateOf(false) }
    var manualArl by remember { mutableStateOf("") }
    var showFolderDialog by remember { mutableStateOf(false) }
    var customFolder by remember { mutableStateOf(settings.downloadFolder) }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Save Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose a subfolder under Music or Download:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = customFolder,
                        onValueChange = { customFolder = it },
                        label = { Text("Folder path") },
                        singleLine = true,
                        shape = CircleShape,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Music/APOM", "Music/Favorites", "Download/APOM").forEach { preset ->
                            FilterChip(
                                selected = customFolder == preset,
                                onClick = { customFolder = preset },
                                label = { Text(preset) },
                                shape = CircleShape,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    onClick = {
                        viewModel.setDownloadFolder(customFolder)
                        showFolderDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeezerLogin) {
        DeezerSignInWebView(
            onArlCaptured = { arl ->
                viewModel.saveDeezerArl(arl)
                showDeezerLogin = false
            },
            onCancel = { showDeezerLogin = false },
        )
        return
    }

    if (showArlDialog) {
        AlertDialog(
            onDismissRequest = { showArlDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Deezer ARL") },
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
                    onClick = {
                        if (manualArl.isNotBlank()) viewModel.saveDeezerArl(manualArl)
                        manualArl = ""
                        showArlDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showArlDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (statusNotice != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearNotice,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Done") },
            text = { Text(statusNotice!!) },
            confirmButton = {
                Button(shape = CircleShape, onClick = viewModel::clearNotice) { Text("OK") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomPadding.calculateBottomPadding() + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "APOM • Alfred's Part of Mind",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Quick tools row
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    onClick = onOpenAudioTune,
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(8.dp))
                        Text("Audio Tune", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("LDAC EQ & Dolby", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
                Surface(
                    onClick = onOpenStats,
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Icon(Icons.Rounded.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("APOM Recap", style = MaterialTheme.typography.titleMedium)
                        Text("Local listening stats", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Local-only mode (disables Feed & all online features)
        item { SettingsSectionHeader("Library Mode", Icons.Rounded.CloudOff) }
        item {
            SettingsCard {
                SettingsToggleRow(
                    title = "Local-only mode",
                    subtitle = "Hide Feed and disable online streaming, search, radio & lyric lookups",
                    checked = settings.localOnlyMode,
                    onCheckedChange = viewModel::setLocalOnlyMode,
                )
            }
        }

        if (!settings.localOnlyMode) {
        // 1. Account
        item { SettingsSectionHeader("Account", Icons.Rounded.AccountCircle) }
        item {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.isDeezerSignedIn) "Deezer connected" else "Deezer Account",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (settings.isDeezerSignedIn) {
                                "Full MP3 streaming & downloads active"
                            } else {
                                "Sign in for full tracks & downloads (SoundCloud fallback stays on)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (settings.isDeezerSignedIn) {
                        OutlinedButton(shape = CircleShape, onClick = viewModel::signOutDeezer) { Text("Sign out") }
                        TextButton(onClick = { showArlDialog = true }) { Text("Update ARL") }
                    } else {
                        Button(shape = CircleShape, onClick = { showDeezerLogin = true }) { Text("Login") }
                        OutlinedButton(shape = CircleShape, onClick = { showArlDialog = true }) { Text("Paste ARL") }
                    }
                }
            }
        }

        // 2. Taste & Feed (Sleek hero entry card opening full-screen visual Taste Studio)
        item { SettingsSectionHeader("Taste & Feed", Icons.Rounded.AutoAwesome) }
        item {
            Surface(
                onClick = onOpenTaste,
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Taste Studio",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        val genresSummary = if (settings.favoriteGenres.isEmpty()) {
                            "Pick your favorite genres with cover art"
                        } else {
                            settings.favoriteGenres.take(3).joinToString(", ") { it.label } +
                                if (settings.favoriteGenres.size > 3) " +${settings.favoriteGenres.size - 3}" else ""
                        }
                        Text(
                            text = genresSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = buildString {
                                append(if (settings.useLocalInFeed) "Local taste on" else "Local taste off")
                                append(" • ")
                                append(if (settings.smartRecommendations) "Smart learning on" else "Smart learning off")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Taste Studio",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        } // end if (!settings.localOnlyMode)

        // 3. Audio & Playback
        item { SettingsSectionHeader("Audio & Playback", Icons.Rounded.GraphicEq) }
        item {
            SettingsCard {
                SettingsToggleRow(
                    title = "Volume leveling",
                    subtitle = "Balance perceived loudness between local tracks and streams",
                    checked = settings.volumeNormalization,
                    onCheckedChange = viewModel::setVolumeNormalization,
                )
                SettingsToggleRow(
                    title = "Autoplay Radio Queue",
                    subtitle = "Build Up Next from artist radio when playing a single track",
                    checked = settings.autoRadioQueue,
                    onCheckedChange = viewModel::setAutoRadio,
                )
                SettingsToggleRow(
                    title = "Auto-open Local when offline",
                    subtitle = "Start directly on Local library if there is no connection",
                    checked = settings.autoOpenLocalWhenOffline,
                    onCheckedChange = viewModel::setAutoLocalOffline,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Shared track link format", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ShareLinkFormat.entries.forEachIndexed { idx, format ->
                        SegmentedButton(
                            selected = settings.shareLinkFormat == format,
                            onClick = { viewModel.setShareLinkFormat(format) },
                            shape = SegmentedButtonDefaults.itemShape(idx, ShareLinkFormat.entries.size),
                        ) { Text(format.label) }
                    }
                }
                Text(
                    text = "Local device songs never include a share link. Shared links contain only the clean track URL without artwork.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 4. Downloads
        item { SettingsSectionHeader("Downloads", Icons.Rounded.Download) }
        item {
            SettingsCard {
                Surface(
                    onClick = {
                        customFolder = settings.downloadFolder
                        showFolderDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save folder", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = settings.downloadFolder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text("Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text("Default format", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DownloadFormat.entries.forEach { format ->
                    val selected = format == settings.downloadFormat
                    val bg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        animationSpec = tween(200),
                        label = "dl_fmt_$format",
                    )
                    Surface(
                        onClick = { viewModel.setDownloadFormat(format) },
                        shape = RoundedCornerShape(16.dp),
                        color = bg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = format.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        }

        // 5. Lyrics & Translation
        item { SettingsSectionHeader("Lyrics & Translation", Icons.Rounded.Lyrics) }
        item {
            SettingsCard {
                Text("Default display mode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    LyricsDisplayMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = settings.lyricsDisplayMode == mode,
                            onClick = { viewModel.setLyricsDisplayMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(idx, LyricsDisplayMode.entries.size),
                        ) { Text(mode.label) }
                    }
                }
                Text(
                    text = "Songs already in your chosen language skip translation automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TranslationLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = lang == settings.translationLanguage,
                            onClick = { viewModel.setTranslationLanguage(lang) },
                            label = { Text(lang.nativeLabel) },
                            shape = CircleShape,
                        )
                    }
                }
            }
        }

        // 6. Appearance
        item { SettingsSectionHeader("Appearance", Icons.Rounded.Palette) }
        item {
            SettingsCard {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                        ) { Text(mode.label) }
                    }
                }
                SettingsToggleRow(
                    title = "Dynamic Material You colors",
                    subtitle = "On: wallpaper palette • Off: match playing song artwork",
                    checked = settings.useDynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                )
            }
        }

        // 7. Storage & Backup
        item { SettingsSectionHeader("Storage & Backup", Icons.Rounded.Backup) }
        item {
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Stream cache",
                    subtitle = String.format("%.1f MB of decrypted temporary streams", cacheSizeMb),
                    actionLabel = "Clear",
                    enabled = cacheSizeMb > 0.05f,
                    onClick = viewModel::clearStreamCache,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Artwork cache",
                    subtitle = String.format("%.1f MB of cached album covers", artworkCacheSizeMb),
                    actionLabel = "Clear",
                    enabled = artworkCacheSizeMb > 0.05f,
                    onClick = viewModel::clearArtworkCache,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Waveform cache",
                    subtitle = String.format("%.2f MB of analyzed audio waveforms", waveformCacheSizeMb),
                    actionLabel = "Clear",
                    enabled = waveformCacheSizeMb > 0.01f,
                    onClick = viewModel::clearWaveformCache,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = Icons.Rounded.UploadFile,
                    title = "Export backup (JSON)",
                    subtitle = "Save playlists, likes, EQ presets & preferences (no tokens)",
                    actionLabel = "Export",
                    enabled = true,
                    onClick = { exportLauncher.launch("apom-backup.json") },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = Icons.Rounded.DownloadForOffline,
                    title = "Import backup (JSON)",
                    subtitle = "Restore playlists, likes, EQ presets & taste settings",
                    actionLabel = "Import",
                    enabled = true,
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                )
            }
        }

        // 8. Check for updates + Dedicated About entry at the bottom of Settings
        item { SettingsSectionHeader("Updates & About", Icons.Rounded.Update) }
        item {
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.Update,
                    title = "Check for updates",
                    subtitle = "Current version: v$appVersion • GitHub Releases",
                    actionLabel = "Check",
                    enabled = updateState !is UpdateCheckState.Checking,
                    onClick = viewModel::checkForUpdates,
                )
            }
        }
        item {
            Surface(
                onClick = onOpenAbout,
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ApomLogoMark(
                        modifier = Modifier.size(44.dp),
                        cornerShape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "About APOM",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = "Alfred's Part of Mind • v$appVersion • GPL-3.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open About",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String, icon: ImageVector) {
    Row(
        modifier = Modifier.padding(start = 6.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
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
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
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
