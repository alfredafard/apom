package com.apom.music.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SourceType {
    LOCAL,
    DOWNLOADED,
    ONLINE,
}

@Serializable
enum class MoodTag(val label: String, val searchQuery: String, val localKeywords: List<String>) {
    FOCUS("Focus", "focus instrumental ambient", listOf("focus", "ambient", "instrumental", "study", "piano", "lofi", "lo-fi", "calm")),
    NIGHT("Night", "darkwave night synthwave", listOf("night", "dark", "midnight", "moon", "shadow", "synth", "sleep", "dream")),
    CHILL("Chill", "chill indie acoustic", listOf("chill", "acoustic", "soft", "slow", "relax", "indie", "rain", "breeze")),
    HYPE("Hype", "rock metal gym electronic", listOf("hype", "rock", "metal", "gym", "bass", "power", "fire", "beat", "rap", "trap")),
}

@Serializable
enum class GenreTag(val label: String, val query: String) {
    ROCK("Rock", "rock"),
    METAL("Metal", "metal"),
    POP("Pop", "pop"),
    HIPHOP("Hip-Hop", "hip hop"),
    ELECTRONIC("Electronic", "electronic"),
    LOFI("Lo-Fi", "lofi"),
    JAZZ("Jazz", "jazz"),
    CLASSICAL("Classical", "classical"),
    PERSIAN("Persian", "persian"),
}

@Serializable
enum class TrackSortOption(val label: String) {
    NEWEST("Newest"),
    MOST_PLAYED("Most played"),
    TITLE("Title A–Z"),
    ARTIST("Artist A–Z"),
    LONGEST("Longest"),
}

@Serializable
enum class DownloadFormat(val label: String, val extension: String, val bitrateKbps: Int?) {
    MP3_320("MP3 320 kbps", "mp3", 320),
    MP3_VBR("MP3 VBR", "mp3", null),
    ORIGINAL("Original (Opus/M4A)", "m4a", null),
}

@Serializable
enum class DownloadState {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    TRANSCODING,
    DOWNLOADED,
    FAILED,
}

@Serializable
enum class LikeStatus {
    NONE,
    LIKED,
    DISLIKED,
}

@Serializable
enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
}

@Serializable
enum class ShareLinkFormat(val label: String) {
    APOM("APOM link"),
    DEEZER("Deezer link"),
}

@Serializable
enum class LyricsDisplayMode(val label: String) {
    ORIGINAL("Original"),
    BILINGUAL_FA("Bilingual"),
    PERSIAN_ONLY("Translated"),
}

@Serializable
enum class TranslationLanguage(
    val code: String,
    val label: String,
    val nativeLabel: String,
    val isRtl: Boolean,
) {
    PERSIAN("fa", "Persian", "فارسی", true),
    ENGLISH("en", "English", "English", false),
    TURKISH("tr", "Turkish", "Türkçe", false),
    ARABIC("ar", "Arabic", "العربية", true),
    SPANISH("es", "Spanish", "Español", false),
    FRENCH("fr", "French", "Français", false),
    GERMAN("de", "German", "Deutsch", false),
    RUSSIAN("ru", "Russian", "Русский", false),
    JAPANESE("ja", "Japanese", "日本語", false),
    KOREAN("ko", "Korean", "한국어", false),
    OFF("off", "Off", "Off", false),
}

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val sourceType: SourceType = SourceType.ONLINE,
    val localUri: String? = null,
    val downloadedPath: String? = null,
    val folderName: String? = null,
    val moodTags: List<MoodTag> = emptyList(),
    val year: Int? = null,
    val mimeType: String? = null,
    val dateAddedMs: Long = 0L,
) {
    val isPlayableOffline: Boolean
        get() = sourceType == SourceType.LOCAL ||
            sourceType == SourceType.DOWNLOADED ||
            !localUri.isNullOrBlank() ||
            !downloadedPath.isNullOrBlank()
}

@Serializable
data class Playlist(
    val id: String,
    val title: String,
    val description: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val isRemote: Boolean = false,
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class FeedSection(
    val id: String,
    val title: String,
    val items: List<Track>,
)

@Serializable
data class ArtistSummary(
    val id: String,
    val name: String,
    val pictureUrl: String? = null,
    val fansCount: Int = 0,
)

@Serializable
data class AlbumSummary(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val releaseDate: String = "",
)

@Serializable
data class ArtistProfile(
    val artist: ArtistSummary,
    val topTracks: List<Track> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val relatedArtists: List<ArtistSummary> = emptyList(),
)

@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val persianTranslation: String? = null,
)

@Serializable
data class LyricsData(
    val trackId: String,
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val source: String,
    val translatedLanguageCode: String? = null,
)

@Serializable
data class AudioProfile(
    val id: String,
    val name: String,
    val deviceKey: String, // "default_speaker", "bt:<address>", "bt_name:<name>", etc.
    val deviceDisplayName: String,
    val bandGainsDb: List<Float> = List(10) { 0f }, // 31Hz .. 16kHz, range -12..+12 dB
    val preampDb: Float = 0f,
    val bassBoost: Float = 0f, // 0..1
    val spatializerEnabled: Boolean = false,
    val limiterEnabled: Boolean = true,
    val isAutoMatched: Boolean = true,
)

@Serializable
data class OutputDeviceInfo(
    val key: String,
    val name: String,
    val isBluetooth: Boolean,
    val isWired: Boolean,
    val codecLabel: String? = null, // e.g., "LDAC", "aptX", "AAC", "SBC"
)

@Serializable
data class PlayEvent(
    val id: Long = 0,
    val trackId: String,
    val title: String,
    val artist: String,
    val sourceType: SourceType,
    val listenedMs: Long,
    val timestampMs: Long,
)

@Serializable
data class ListeningStats(
    val totalMinutes: Long,
    val totalPlays: Int,
    val localPlays: Int,
    val onlinePlays: Int,
    val topTracks: List<RankedItem>,
    val topArtists: List<RankedItem>,
)

@Serializable
data class RankedItem(
    val key: String,
    val label: String,
    val subtitle: String,
    val count: Int,
    val minutes: Long,
)
