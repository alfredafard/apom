package com.apom.music.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.apom.music.core.model.AudioProfile
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.DownloadState
import com.apom.music.core.model.LikeStatus
import com.apom.music.core.model.ListeningStats
import com.apom.music.core.model.LyricLine
import com.apom.music.core.model.LyricsData
import com.apom.music.core.model.MoodTag
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.RankedItem
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val dbJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Entity(tableName = "cached_tracks")
data class CachedTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String?,
    val sourceType: String,
    val localUri: String?,
    val downloadedPath: String?,
    val folderName: String?,
    val moodTagsCsv: String,
    val feedSection: String?,
    val updatedAtMs: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val artworkUrl: String?,
    val isRemote: Boolean,
    val createdAtMs: Long,
)

@Entity(tableName = "playlist_items", primaryKeys = ["playlistId", "trackId"])
data class PlaylistItemEntity(
    val playlistId: String,
    val trackId: String,
    val position: Int,
    val addedAtMs: Long,
)

@Entity(tableName = "track_likes")
data class TrackLikeEntity(
    @PrimaryKey val trackId: String,
    val status: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val format: String,
    val state: String,
    val progress: Float,
    val filePath: String?,
    val errorMessage: String?,
    val updatedAtMs: Long,
)

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey val trackId: String,
    val linesJson: String,
    val isSynced: Boolean,
    val source: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "audio_profiles")
data class AudioProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val deviceKey: String,
    val deviceDisplayName: String,
    val bandGainsJson: String,
    val preampDb: Float,
    val bassBoost: Float,
    val spatializerEnabled: Boolean,
    val limiterEnabled: Boolean,
    val isAutoMatched: Boolean,
)

@Entity(tableName = "play_events")
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: String,
    val title: String,
    val artist: String,
    val sourceType: String,
    val listenedMs: Long,
    val timestampMs: Long,
)

@Dao
interface TrackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CachedTrackEntity)

    @Query("SELECT * FROM cached_tracks WHERE feedSection IS NOT NULL ORDER BY updatedAtMs DESC")
    fun observeFeedCache(): Flow<List<CachedTrackEntity>>

    @Query("UPDATE cached_tracks SET feedSection = NULL WHERE feedSection IS NOT NULL")
    suspend fun clearFeedCache()

    @Query("SELECT * FROM cached_tracks WHERE id = :trackId LIMIT 1")
    suspend fun getById(trackId: String): CachedTrackEntity?

    @Query("SELECT * FROM cached_tracks WHERE sourceType IN ('LOCAL', 'DOWNLOADED') ORDER BY title ASC")
    fun observeOfflineTracks(): Flow<List<CachedTrackEntity>>
}

@Dao
interface PlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("SELECT * FROM playlists ORDER BY isRemote ASC, createdAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT p.id, p.title, p.description, p.artworkUrl, p.isRemote, p.createdAtMs,
               COUNT(pi.trackId) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_items pi ON p.id = pi.playlistId
        GROUP BY p.id
        ORDER BY p.isRemote ASC, p.createdAtMs DESC
        """,
    )
    fun observePlaylistsWithCounts(): Flow<List<PlaylistWithCountRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addItem(item: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeItem(playlistId: String, trackId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("SELECT COUNT(*) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun countItems(playlistId: String): Int

    @Query(
        """
        SELECT t.* FROM cached_tracks t
        INNER JOIN playlist_items pi ON t.id = pi.trackId
        WHERE pi.playlistId = :playlistId
        ORDER BY pi.position ASC, pi.addedAtMs ASC
        """,
    )
    fun observePlaylistTracks(playlistId: String): Flow<List<CachedTrackEntity>>

    @Query(
        """
        SELECT pi.playlistId AS playlistId, t.artworkUrl AS artworkUrl
        FROM playlist_items pi
        INNER JOIN cached_tracks t ON t.id = pi.trackId
        WHERE t.artworkUrl IS NOT NULL AND t.artworkUrl != ''
        ORDER BY pi.playlistId ASC, pi.position ASC, pi.addedAtMs ASC
        """,
    )
    fun observePlaylistArtworks(): Flow<List<PlaylistArtworkRow>>
}

data class PlaylistArtworkRow(
    val playlistId: String,
    val artworkUrl: String,
)

data class PlaylistWithCountRow(
    val id: String,
    val title: String,
    val description: String,
    val artworkUrl: String?,
    val isRemote: Boolean,
    val createdAtMs: Long,
    val trackCount: Int,
)

@Dao
interface LikeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setLike(entity: TrackLikeEntity)

    @Query("SELECT status FROM track_likes WHERE trackId = :trackId LIMIT 1")
    fun observeLikeStatus(trackId: String): Flow<String?>

    @Query("SELECT * FROM track_likes WHERE status = 'LIKED'")
    fun observeLikedIds(): Flow<List<TrackLikeEntity>>

    @Query("SELECT trackId FROM track_likes WHERE status = 'DISLIKED'")
    fun observeDislikedIds(): Flow<List<String>>

    @Query(
        """
        SELECT t.* FROM cached_tracks t
        INNER JOIN track_likes tl ON t.id = tl.trackId
        WHERE tl.status = 'LIKED'
        ORDER BY tl.updatedAtMs DESC
        """,
    )
    fun observeLikedTracks(): Flow<List<CachedTrackEntity>>
}

@Dao
interface DownloadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query("SELECT * FROM downloads ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE trackId = :trackId LIMIT 1")
    fun observeForTrack(trackId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: String): DownloadEntity?
}

@Dao
interface LyricsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LyricsCacheEntity)

    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId LIMIT 1")
    suspend fun getByTrackId(trackId: String): LyricsCacheEntity?
}

@Dao
interface AudioProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: AudioProfileEntity)

    @Query("DELETE FROM audio_profiles WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM audio_profiles ORDER BY name ASC")
    fun observeAll(): Flow<List<AudioProfileEntity>>

    @Query("SELECT * FROM audio_profiles WHERE deviceKey = :deviceKey LIMIT 1")
    suspend fun getByDeviceKey(deviceKey: String): AudioProfileEntity?
}

@Dao
interface PlayEventDao {
    @Insert
    suspend fun insert(event: PlayEventEntity)

    @Query("SELECT * FROM play_events ORDER BY timestampMs DESC LIMIT 5000")
    fun observeRecent(): Flow<List<PlayEventEntity>>

    @Query(
        """
        SELECT t.* FROM cached_tracks t
        INNER JOIN (
            SELECT trackId, MAX(timestampMs) AS lastPlayed FROM play_events GROUP BY trackId
        ) pe ON t.id = pe.trackId
        ORDER BY pe.lastPlayed DESC
        LIMIT 24
        """,
    )
    fun observeRecentlyPlayedTracks(): Flow<List<CachedTrackEntity>>

    @Query("SELECT trackId, COUNT(*) AS playCount FROM play_events GROUP BY trackId")
    fun observePlayCounts(): Flow<List<TrackPlayCount>>

    @Query("DELETE FROM play_events")
    suspend fun clearAll()
}

data class TrackPlayCount(
    val trackId: String,
    val playCount: Int,
)

@Database(
    entities = [
        CachedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        TrackLikeEntity::class,
        DownloadEntity::class,
        LyricsCacheEntity::class,
        AudioProfileEntity::class,
        PlayEventEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class ApomDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun likeDao(): LikeDao
    abstract fun downloadDao(): DownloadDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun audioProfileDao(): AudioProfileDao
    abstract fun playEventDao(): PlayEventDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ApomDatabase =
        Room.databaseBuilder(context, ApomDatabase::class.java, "apom.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideTrackDao(db: ApomDatabase): TrackDao = db.trackDao()
    @Provides fun providePlaylistDao(db: ApomDatabase): PlaylistDao = db.playlistDao()
    @Provides fun provideLikeDao(db: ApomDatabase): LikeDao = db.likeDao()
    @Provides fun provideDownloadDao(db: ApomDatabase): DownloadDao = db.downloadDao()
    @Provides fun provideLyricsDao(db: ApomDatabase): LyricsDao = db.lyricsDao()
    @Provides fun provideAudioProfileDao(db: ApomDatabase): AudioProfileDao = db.audioProfileDao()
    @Provides fun providePlayEventDao(db: ApomDatabase): PlayEventDao = db.playEventDao()
}

fun Track.toEntity(feedSection: String? = null): CachedTrackEntity = CachedTrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = artworkUrl,
    sourceType = sourceType.name,
    localUri = localUri,
    downloadedPath = downloadedPath,
    folderName = folderName,
    moodTagsCsv = moodTags.joinToString(",") { it.name },
    feedSection = feedSection,
    updatedAtMs = System.currentTimeMillis(),
)

fun CachedTrackEntity.toModel(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = artworkUrl,
    sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.ONLINE),
    localUri = localUri,
    downloadedPath = downloadedPath,
    folderName = folderName,
    moodTags = moodTagsCsv.split(",").mapNotNull { runCatching { MoodTag.valueOf(it) }.getOrNull() },
)

fun AudioProfile.toEntity(): AudioProfileEntity = AudioProfileEntity(
    id = id,
    name = name,
    deviceKey = deviceKey,
    deviceDisplayName = deviceDisplayName,
    bandGainsJson = dbJson.encodeToString(bandGainsDb),
    preampDb = preampDb,
    bassBoost = bassBoost,
    spatializerEnabled = spatializerEnabled,
    limiterEnabled = limiterEnabled,
    isAutoMatched = isAutoMatched,
)

fun AudioProfileEntity.toModel(): AudioProfile = AudioProfile(
    id = id,
    name = name,
    deviceKey = deviceKey,
    deviceDisplayName = deviceDisplayName,
    bandGainsDb = runCatching { dbJson.decodeFromString<List<Float>>(bandGainsJson) }
        .getOrDefault(List(10) { 0f }),
    preampDb = preampDb,
    bassBoost = bassBoost,
    spatializerEnabled = spatializerEnabled,
    limiterEnabled = limiterEnabled,
    isAutoMatched = isAutoMatched,
)

@Singleton
class ApomRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val likeDao: LikeDao,
    private val downloadDao: DownloadDao,
    private val lyricsDao: LyricsDao,
    private val audioProfileDao: AudioProfileDao,
    private val playEventDao: PlayEventDao,
) {
    fun observeFeedCache(): Flow<List<Pair<String, Track>>> =
        trackDao.observeFeedCache().map { list ->
            list.map { (it.feedSection ?: "Recent") to it.toModel() }
        }

    suspend fun cacheFeedSection(sectionTitle: String, tracks: List<Track>) {
        trackDao.upsertAll(tracks.map { it.toEntity(feedSection = sectionTitle) })
    }

    suspend fun clearFeedCache() {
        trackDao.clearFeedCache()
    }

    suspend fun upsertTrack(track: Track) {
        trackDao.upsert(track.toEntity())
    }

    suspend fun getTrackById(trackId: String): Track? = trackDao.getById(trackId)?.toModel()

    fun observeOfflineTracks(): Flow<List<Track>> =
        trackDao.observeOfflineTracks().map { list -> list.map { it.toModel() } }

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistsWithCounts().map { rows ->
            rows.map {
                Playlist(
                    id = it.id,
                    title = it.title,
                    description = it.description,
                    artworkUrl = it.artworkUrl,
                    trackCount = it.trackCount,
                    isRemote = it.isRemote,
                )
            }
        }

    suspend fun createLocalPlaylist(title: String, description: String = ""): String {
        val id = "local_${System.currentTimeMillis()}"
        playlistDao.upsertPlaylist(
            PlaylistEntity(
                id = id,
                title = title.trim(),
                description = description.trim(),
                artworkUrl = null,
                isRemote = false,
                createdAtMs = System.currentTimeMillis(),
            ),
        )
        return id
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: Track) {
        trackDao.upsert(track.toEntity())
        val pos = playlistDao.countItems(playlistId)
        playlistDao.addItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                trackId = track.id,
                position = pos,
                addedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    fun observePlaylistTracks(playlistId: String): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId).map { list -> list.map { it.toModel() } }

    fun observePlaylistArtworks(): Flow<Map<String, List<String>>> =
        playlistDao.observePlaylistArtworks().map { rows ->
            rows.groupBy({ it.playlistId }, { it.artworkUrl })
                .mapValues { (_, urls) -> urls.distinct().take(4) }
        }

    fun observeLikeStatus(trackId: String): Flow<LikeStatus> =
        likeDao.observeLikeStatus(trackId).map { raw ->
            raw?.let { runCatching { LikeStatus.valueOf(it) }.getOrNull() } ?: LikeStatus.NONE
        }

    fun observeLikedTracks(): Flow<List<Track>> =
        likeDao.observeLikedTracks().map { list -> list.map { it.toModel() } }

    fun observeDislikedIds(): Flow<Set<String>> =
        likeDao.observeDislikedIds().map { it.toSet() }

    suspend fun setLikeStatus(track: Track, status: LikeStatus) {
        trackDao.upsert(track.toEntity())
        likeDao.setLike(TrackLikeEntity(track.id, status.name, System.currentTimeMillis()))
    }

    fun observeDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    fun observeDownloadState(trackId: String): Flow<DownloadState> =
        downloadDao.observeForTrack(trackId).map { entity ->
            entity?.state?.let { runCatching { DownloadState.valueOf(it) }.getOrNull() }
                ?: DownloadState.NOT_DOWNLOADED
        }

    suspend fun updateDownload(
        track: Track,
        format: DownloadFormat,
        state: DownloadState,
        progress: Float = 0f,
        filePath: String? = null,
        errorMessage: String? = null,
    ) {
        trackDao.upsert(
            track.copy(
                downloadedPath = filePath ?: track.downloadedPath,
                sourceType = if (state == DownloadState.DOWNLOADED) SourceType.DOWNLOADED else track.sourceType,
            ).toEntity(),
        )
        downloadDao.upsert(
            DownloadEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                format = format.name,
                state = state.name,
                progress = progress,
                filePath = filePath,
                errorMessage = errorMessage,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun getCachedLyrics(trackId: String): LyricsData? =
        lyricsDao.getByTrackId(trackId)?.let { entity ->
            val lines = runCatching { dbJson.decodeFromString<List<LyricLine>>(entity.linesJson) }
                .getOrDefault(emptyList())
            LyricsData(entity.trackId, lines, entity.isSynced, entity.source)
        }

    suspend fun saveLyrics(data: LyricsData) {
        lyricsDao.upsert(
            LyricsCacheEntity(
                trackId = data.trackId,
                linesJson = dbJson.encodeToString(data.lines),
                isSynced = data.isSynced,
                source = data.source,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    fun observeAudioProfiles(): Flow<List<AudioProfile>> =
        audioProfileDao.observeAll().map { rows -> rows.map { it.toModel() } }

    suspend fun saveAudioProfile(profile: AudioProfile) {
        audioProfileDao.upsert(profile.toEntity())
    }

    suspend fun deleteAudioProfile(id: String) {
        audioProfileDao.delete(id)
    }

    suspend fun getAudioProfileForDevice(deviceKey: String): AudioProfile? =
        audioProfileDao.getByDeviceKey(deviceKey)?.toModel()

    suspend fun recordPlayEvent(track: Track, listenedMs: Long) {
        if (listenedMs < 10_000L) return
        playEventDao.insert(
            PlayEventEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                sourceType = track.sourceType.name,
                listenedMs = listenedMs,
                timestampMs = System.currentTimeMillis(),
            ),
        )
    }

    fun observeStats(): Flow<ListeningStats> = playEventDao.observeRecent().map { events ->
        val totalMs = events.sumOf { it.listenedMs }
        val localPlays = events.count {
            it.sourceType == SourceType.LOCAL.name || it.sourceType == SourceType.DOWNLOADED.name
        }
        val onlinePlays = events.count { it.sourceType == SourceType.ONLINE.name }
        val topTracks = events.groupBy { it.trackId }
            .map { (id, group) ->
                RankedItem(
                    key = id,
                    label = group.first().title,
                    subtitle = group.first().artist,
                    count = group.size,
                    minutes = group.sumOf { it.listenedMs } / 60_000L,
                )
            }
            .sortedByDescending { it.count }
            .take(5)
        val topArtists = events.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .map { (artist, group) ->
                RankedItem(
                    key = artist,
                    label = artist,
                    subtitle = "${group.size} plays",
                    count = group.size,
                    minutes = group.sumOf { it.listenedMs } / 60_000L,
                )
            }
            .sortedByDescending { it.minutes }
            .take(5)
        ListeningStats(
            totalMinutes = totalMs / 60_000L,
            totalPlays = events.size,
            localPlays = localPlays,
            onlinePlays = onlinePlays,
            topTracks = topTracks,
            topArtists = topArtists,
        )
    }

    suspend fun clearStats() {
        playEventDao.clearAll()
    }

    suspend fun addTracksToPlaylist(playlistId: String, tracks: List<Track>) {
        tracks.forEach { addTrackToPlaylist(playlistId, it) }
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        playlistDao.removeItem(playlistId, trackId)
    }

    fun observeRecentlyPlayedTracks(): Flow<List<Track>> =
        playEventDao.observeRecentlyPlayedTracks().map { list -> list.map { it.toModel() } }

    fun observePlayCounts(): Flow<Map<String, Int>> =
        playEventDao.observePlayCounts().map { rows -> rows.associate { it.trackId to it.playCount } }
}
