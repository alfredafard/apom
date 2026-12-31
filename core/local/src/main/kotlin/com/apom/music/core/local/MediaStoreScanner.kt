package com.apom.music.core.local

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val albumArtBase = Uri.parse("content://media/external/audio/albumart")

    fun observeLocalTracks(): Flow<List<Track>> = callbackFlow {
        var scanJob: Job? = null
        val scheduleScan: (Long) -> Unit = { debounceMs ->
            scanJob?.cancel()
            scanJob = launch(Dispatchers.IO) {
                if (debounceMs > 0L) delay(debounceMs)
                trySend(queryLocalTracks())
            }
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                // Debounce & run ContentResolver query strictly on Dispatchers.IO (never on Main thread!).
                scheduleScan(300L)
            }
        }

        scheduleScan(0L)
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )

        awaitClose {
            scanJob?.cancel()
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun scanOnce(): List<Track> = withContext(Dispatchers.IO) {
        queryLocalTracks()
    }

    suspend fun deleteTrack(track: Track): Boolean = withContext(Dispatchers.IO) {
        val uriString = track.localUri ?: track.downloadedPath ?: return@withContext false
        runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    private fun queryLocalTracks(): List<Track> {
        val results = mutableListOf<Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 10000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val rawTitle = cursor.getString(titleCol).orEmpty().ifBlank { "Untitled Track" }
                    val rawArtist = cursor.getString(artistCol).orEmpty()
                    val artistUnknown = rawArtist == "<unknown>" ||
                        rawArtist.isBlank() ||
                        rawArtist.equals("Unknown Artist", ignoreCase = true)
                    // Smart fallback: split "Artist - Title" filenames/titles when MediaStore reports <unknown>!
                    val (title, artist) = if (artistUnknown && rawTitle.contains(" - ")) {
                        val splitArtist = rawTitle.substringBefore(" - ").trim()
                        val splitTitle = rawTitle.substringAfter(" - ").trim()
                        if (splitArtist.isNotBlank() && splitTitle.isNotBlank()) {
                            splitTitle to splitArtist
                        } else {
                            rawTitle to "Unknown Artist"
                        }
                    } else {
                        rawTitle to if (artistUnknown) "Unknown Artist" else rawArtist
                    }
                    val rawAlbum = cursor.getString(albumCol).orEmpty()
                    val album = if (rawAlbum == "<unknown>") "" else rawAlbum
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol)
                    val path = cursor.getString(dataCol)
                    val mime = cursor.getString(mimeCol)
                    val year = cursor.getInt(yearCol).takeIf { it > 0 }
                    val dateAddedMs = cursor.getLong(dateAddedCol) * 1000L
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId,
                    ).toString()
                    val baseName = path?.let { runCatching { File(it).nameWithoutExtension }.getOrNull() }
                    val savedCover = baseName?.let {
                        val file = File(File(context.filesDir, "apom_covers"), "$it.jpg")
                        if (file.exists() && file.length() > 512L) Uri.fromFile(file).toString() else null
                    }
                    val artUri = savedCover ?: ContentUris.withAppendedId(albumArtBase, albumId).toString()
                    val folder = path?.let { runCatching { File(it).parentFile?.name }.getOrNull() }
                    val isDownloadedByApom = path?.contains("/Music/APOM", ignoreCase = true) == true

                    results.add(
                        Track(
                            id = "local_$mediaId",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            artworkUrl = artUri,
                            sourceType = if (isDownloadedByApom) SourceType.DOWNLOADED else SourceType.LOCAL,
                            localUri = contentUri,
                            downloadedPath = path,
                            folderName = folder,
                            year = year,
                            mimeType = mime,
                            dateAddedMs = dateAddedMs,
                        ),
                    )
                }
            }
        }
        return results
    }
}
