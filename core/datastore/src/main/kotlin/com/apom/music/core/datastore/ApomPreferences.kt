package com.apom.music.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.GenreTag
import com.apom.music.core.model.LyricsDisplayMode
import com.apom.music.core.model.ShareLinkFormat
import com.apom.music.core.model.ThemeMode
import com.apom.music.core.model.TranslationLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.apomDataStore: DataStore<Preferences> by preferencesDataStore(name = "apom_preferences")

data class UserSettings(
    val onboardingCompleted: Boolean = false,
    val downloadFormat: DownloadFormat = DownloadFormat.MP3_320,
    val downloadFolder: String = "Music/APOM",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val useDynamicColor: Boolean = true,
    val autoOpenLocalWhenOffline: Boolean = true,
    val lyricsDisplayMode: LyricsDisplayMode = LyricsDisplayMode.BILINGUAL_FA,
    val translationLanguage: TranslationLanguage = TranslationLanguage.PERSIAN,
    val deezerArl: String = "",
    val hiddenTrackIds: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList(),
    val favoriteGenres: Set<GenreTag> = emptySet(),
    val useLocalInFeed: Boolean = true,
    val smartRecommendations: Boolean = true,
    val volumeNormalization: Boolean = false,
    val autoRadioQueue: Boolean = true,
    val shareLinkFormat: ShareLinkFormat = ShareLinkFormat.APOM,
    val blockedArtists: Set<String> = emptySet(),
    val followedArtists: Set<String> = emptySet(),
    val localOnlyMode: Boolean = false,
) {
    val isDeezerSignedIn: Boolean get() = deezerArl.isNotBlank()
}

@Singleton
class ApomPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DOWNLOAD_FORMAT = stringPreferencesKey("download_format")
        val DOWNLOAD_FOLDER = stringPreferencesKey("download_folder")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val AUTO_OPEN_LOCAL_OFFLINE = booleanPreferencesKey("auto_open_local_offline")
        val LYRICS_DISPLAY_MODE = stringPreferencesKey("lyrics_display_mode")
        val TRANSLATION_LANGUAGE = stringPreferencesKey("translation_language")
        val DEEZER_ARL = stringPreferencesKey("deezer_arl")
        val HIDDEN_TRACK_IDS = stringPreferencesKey("hidden_track_ids")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val FAVORITE_GENRES = stringPreferencesKey("favorite_genres")
        val USE_LOCAL_IN_FEED = booleanPreferencesKey("use_local_in_feed")
        val SMART_RECOMMENDATIONS = booleanPreferencesKey("smart_recommendations")
        val VOLUME_NORMALIZATION = booleanPreferencesKey("volume_normalization")
        val AUTO_RADIO_QUEUE = booleanPreferencesKey("auto_radio_queue")
        val SHARE_LINK_FORMAT = stringPreferencesKey("share_link_format")
        val BLOCKED_ARTISTS = stringPreferencesKey("blocked_artists")
        val FOLLOWED_ARTISTS = stringPreferencesKey("followed_artists")
        val LOCAL_ONLY_MODE = booleanPreferencesKey("local_only_mode")
    }

    val settingsFlow: Flow<UserSettings> = context.apomDataStore.data.map { prefs ->
        UserSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            downloadFormat = prefs[Keys.DOWNLOAD_FORMAT]
                ?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() }
                ?: DownloadFormat.MP3_320,
            downloadFolder = prefs[Keys.DOWNLOAD_FOLDER].orEmpty().ifBlank { "Music/APOM" },
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: true,
            autoOpenLocalWhenOffline = prefs[Keys.AUTO_OPEN_LOCAL_OFFLINE] ?: true,
            lyricsDisplayMode = prefs[Keys.LYRICS_DISPLAY_MODE]
                ?.let { runCatching { LyricsDisplayMode.valueOf(it) }.getOrNull() }
                ?: LyricsDisplayMode.BILINGUAL_FA,
            translationLanguage = prefs[Keys.TRANSLATION_LANGUAGE]
                ?.let { runCatching { TranslationLanguage.valueOf(it) }.getOrNull() }
                ?: TranslationLanguage.PERSIAN,
            deezerArl = prefs[Keys.DEEZER_ARL].orEmpty(),
            hiddenTrackIds = prefs[Keys.HIDDEN_TRACK_IDS].orEmpty()
                .split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
            recentSearches = prefs[Keys.RECENT_SEARCHES].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() },
            favoriteGenres = prefs[Keys.FAVORITE_GENRES].orEmpty()
                .split(",").mapNotNull { runCatching { GenreTag.valueOf(it.trim()) }.getOrNull() }.toSet(),
            useLocalInFeed = prefs[Keys.USE_LOCAL_IN_FEED] ?: true,
            smartRecommendations = prefs[Keys.SMART_RECOMMENDATIONS] ?: true,
            volumeNormalization = prefs[Keys.VOLUME_NORMALIZATION] ?: false,
            autoRadioQueue = prefs[Keys.AUTO_RADIO_QUEUE] ?: true,
            shareLinkFormat = prefs[Keys.SHARE_LINK_FORMAT]
                ?.let { runCatching { ShareLinkFormat.valueOf(it) }.getOrNull() }
                ?: ShareLinkFormat.APOM,
            blockedArtists = prefs[Keys.BLOCKED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
            followedArtists = prefs[Keys.FOLLOWED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
            localOnlyMode = prefs[Keys.LOCAL_ONLY_MODE] ?: false,
        )
    }

    suspend fun currentSettings(): UserSettings = settingsFlow.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.apomDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setDownloadFormat(format: DownloadFormat) {
        context.apomDataStore.edit { it[Keys.DOWNLOAD_FORMAT] = format.name }
    }

    suspend fun setDownloadFolder(folder: String) {
        val cleaned = folder.trim().trim('/').ifBlank { "Music/APOM" }
        context.apomDataStore.edit { it[Keys.DOWNLOAD_FOLDER] = cleaned }
    }

    suspend fun markTrackNotInterested(trackId: String) {
        context.apomDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_TRACK_IDS].orEmpty()
                .split(",").map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
            current.add(trackId)
            prefs[Keys.HIDDEN_TRACK_IDS] = current.take(500).joinToString(",")
        }
    }

    suspend fun recordSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        context.apomDataStore.edit { prefs ->
            val existing = prefs[Keys.RECENT_SEARCHES].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + existing).take(12)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("||")
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.apomDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAutoOpenLocalWhenOffline(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.AUTO_OPEN_LOCAL_OFFLINE] = enabled }
    }

    suspend fun setLyricsDisplayMode(mode: LyricsDisplayMode) {
        context.apomDataStore.edit { it[Keys.LYRICS_DISPLAY_MODE] = mode.name }
    }

    suspend fun setTranslationLanguage(language: TranslationLanguage) {
        context.apomDataStore.edit { it[Keys.TRANSLATION_LANGUAGE] = language.name }
    }

    suspend fun setDeezerArl(arl: String) {
        context.apomDataStore.edit { it[Keys.DEEZER_ARL] = arl.trim() }
    }

    suspend fun clearDeezerArl() {
        context.apomDataStore.edit { it.remove(Keys.DEEZER_ARL) }
    }

    suspend fun clearSearchHistory() {
        context.apomDataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }

    suspend fun clearHiddenTracks() {
        context.apomDataStore.edit { it.remove(Keys.HIDDEN_TRACK_IDS) }
    }

    suspend fun setFavoriteGenres(genres: Set<GenreTag>) {
        context.apomDataStore.edit { it[Keys.FAVORITE_GENRES] = genres.joinToString(",") { g -> g.name } }
    }

    suspend fun setUseLocalInFeed(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.USE_LOCAL_IN_FEED] = enabled }
    }

    suspend fun setSmartRecommendations(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.SMART_RECOMMENDATIONS] = enabled }
    }

    suspend fun setVolumeNormalization(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.VOLUME_NORMALIZATION] = enabled }
    }

    suspend fun setAutoRadioQueue(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.AUTO_RADIO_QUEUE] = enabled }
    }

    suspend fun setShareLinkFormat(format: ShareLinkFormat) {
        context.apomDataStore.edit { it[Keys.SHARE_LINK_FORMAT] = format.name }
    }

    suspend fun blockArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.length < 2 || clean.equals("Unknown Artist", true)) return
        context.apomDataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.BLOCKED_ARTISTS] = (current + clean).take(300).joinToString("||")
            // Also unfollow if currently followed
            val followed = prefs[Keys.FOLLOWED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.FOLLOWED_ARTISTS] = followed.joinToString("||")
        }
    }

    suspend fun unblockArtist(artistName: String) {
        val clean = artistName.trim()
        context.apomDataStore.edit { prefs ->
            val updated = prefs[Keys.BLOCKED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.BLOCKED_ARTISTS] = updated.joinToString("||")
        }
    }

    suspend fun clearBlockedArtists() {
        context.apomDataStore.edit { it.remove(Keys.BLOCKED_ARTISTS) }
    }

    suspend fun followArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.length < 2 || clean.equals("Unknown Artist", true)) return
        context.apomDataStore.edit { prefs ->
            val current = prefs[Keys.FOLLOWED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.FOLLOWED_ARTISTS] = (listOf(clean) + current).take(200).joinToString("||")
            // Also unblock if previously blocked
            val blocked = prefs[Keys.BLOCKED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.BLOCKED_ARTISTS] = blocked.joinToString("||")
        }
    }

    suspend fun unfollowArtist(artistName: String) {
        val clean = artistName.trim()
        context.apomDataStore.edit { prefs ->
            val updated = prefs[Keys.FOLLOWED_ARTISTS].orEmpty()
                .split("||").map { it.trim() }.filter { it.isNotBlank() }
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.FOLLOWED_ARTISTS] = updated.joinToString("||")
        }
    }

    suspend fun clearFollowedArtists() {
        context.apomDataStore.edit { it.remove(Keys.FOLLOWED_ARTISTS) }
    }

    suspend fun setLocalOnlyMode(enabled: Boolean) {
        context.apomDataStore.edit { it[Keys.LOCAL_ONLY_MODE] = enabled }
    }
}
