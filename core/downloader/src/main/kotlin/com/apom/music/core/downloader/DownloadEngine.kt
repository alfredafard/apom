package com.apom.music.core.downloader

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.innertube.DeezerResolver
import com.apom.music.core.innertube.SoundCloudResolver
import com.apom.music.core.model.DownloadFormat
import com.apom.music.core.model.DownloadState
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.hilt.work.HiltWorker
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apomRepository: ApomRepository,
    private val preferences: ApomPreferences,
) {
    suspend fun enqueueDownload(track: Track, formatOverride: DownloadFormat? = null) {
        if (track.sourceType == SourceType.LOCAL) return
        val format = formatOverride ?: preferences.currentSettings().downloadFormat
        apomRepository.updateDownload(
            track = track,
            format = format,
            state = DownloadState.QUEUED,
            progress = 0f,
        )

        val input = Data.Builder()
            .putString(KEY_TRACK_ID, track.id)
            .putString(KEY_TITLE, track.title)
            .putString(KEY_ARTIST, track.artist)
            .putString(KEY_ALBUM, track.album)
            .putString(KEY_ARTWORK, track.artworkUrl)
            .putString(KEY_FORMAT, format.name)
            .build()

        val request = OneTimeWorkRequestBuilder<TrackDownloadWorker>()
            .setInputData(input)
            .addTag("apom_download_${track.id}")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "apom_dl_${track.id}",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        const val KEY_TRACK_ID = "track_id"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_ALBUM = "album"
        const val KEY_ARTWORK = "artwork"
        const val KEY_FORMAT = "format"
    }
}

@HiltWorker
class TrackDownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val deezerResolver: DeezerResolver,
    private val soundCloudResolver: SoundCloudResolver,
    private val preferences: ApomPreferences,
    private val httpClient: HttpClient,
    private val apomRepository: ApomRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val trackId = inputData.getString(DownloadEngine.KEY_TRACK_ID) ?: return@withContext Result.failure()
        val title = inputData.getString(DownloadEngine.KEY_TITLE).orEmpty().ifBlank { trackId }
        val artist = inputData.getString(DownloadEngine.KEY_ARTIST).orEmpty().ifBlank { "Unknown Artist" }
        val album = inputData.getString(DownloadEngine.KEY_ALBUM).orEmpty()
        val artwork = inputData.getString(DownloadEngine.KEY_ARTWORK)
        val formatName = inputData.getString(DownloadEngine.KEY_FORMAT)
        val format = formatName?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() }
            ?: DownloadFormat.MP3_320

        val track = Track(
            id = trackId,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artwork,
            sourceType = SourceType.ONLINE,
        )

        try {
            apomRepository.updateDownload(track, format, DownloadState.DOWNLOADING, 0.1f)
            val resolved = (if (preferences.currentSettings().isDeezerSignedIn) {
                deezerResolver.resolveByTrack(track).getOrNull()
            } else null)
                ?: soundCloudResolver.resolveByTrack(track).getOrThrow()

            val rawBytes = if (resolved.url.startsWith("file://")) {
                val localPath = android.net.Uri.parse(resolved.url).path
                    ?: error("Invalid local cache path for download.")
                File(localPath).readBytes()
            } else {
                httpClient.get(resolved.url).readRawBytes()
            }
            apomRepository.updateDownload(track, format, DownloadState.TRANSCODING, 0.70f)

            val safeName = "$artist - $title"
                .replace(Regex("""[\\/:*?"<>|]"""), "_")
                .take(80)
            val isMp3 = resolved.mimeType.contains("mpeg")
            val ext = if (isMp3) "mp3" else "m4a"
            val mimeType = if (isMp3) "audio/mpeg" else "audio/mp4"
            val fileName = "$safeName.$ext"

            // Download cover art bytes best-effort & persist a local offline copy for instant display!
            val coverBytes: ByteArray? = artwork?.takeIf { it.startsWith("http") }?.let { url ->
                runCatching { httpClient.get(url).readRawBytes() }.getOrNull()
                    ?.takeIf { it.size in 512..(4 * 1024 * 1024) }
            }
            val coverMime = if (coverBytes != null &&
                coverBytes.size >= 4 &&
                coverBytes[0] == 0x89.toByte() &&
                coverBytes[1] == 0x50.toByte()
            ) "image/png" else "image/jpeg"

            if (coverBytes != null) {
                runCatching {
                    val coverDir = File(appContext.filesDir, "apom_covers").apply { mkdirs() }
                    File(coverDir, "$safeName.jpg").writeBytes(coverBytes)
                }
            }

            // Embed ID3v2.3 tags (TIT2, TPE1, TALB, APIC) directly inside MP3 files so Android MediaStore
            // and ALL music players read real Title, Artist, Album, and Cover Art offline!
            val finalBytes = if (isMp3) {
                runCatching {
                    embedId3v23Tags(
                        mp3Bytes = rawBytes,
                        title = title,
                        artist = artist,
                        album = album.ifBlank { "APOM Downloads" },
                        coverBytes = coverBytes,
                        coverMime = coverMime,
                    )
                }.getOrDefault(rawBytes)
            } else {
                rawBytes
            }

            val rawFolder = preferences.currentSettings().downloadFolder.trim().trim('/')
            val saveFolder = when {
                rawFolder.startsWith("Music/", ignoreCase = true) ||
                    rawFolder.startsWith("Download/", ignoreCase = true) ||
                    rawFolder.equals("Music", ignoreCase = true) ||
                    rawFolder.equals("Download", ignoreCase = true) -> rawFolder
                rawFolder.isBlank() -> "${Environment.DIRECTORY_MUSIC}/APOM"
                else -> "${Environment.DIRECTORY_MUSIC}/$rawFolder"
            }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artist)
                put(MediaStore.Audio.Media.ALBUM, album.ifBlank { "APOM Downloads" })
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, saveFolder)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }

            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create MediaStore entry for download.")
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(finalBytes)
            } ?: error("Could not write downloaded audio stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                runCatching { resolver.update(uri, doneValues, null, null) }
            }

            // Ask MediaScanner to index the newly tagged file cleanly.
            runCatching {
                val absFile = File(Environment.getExternalStorageDirectory(), "$saveFolder/$fileName")
                if (absFile.exists()) {
                    MediaScannerConnection.scanFile(appContext, arrayOf(absFile.absolutePath), arrayOf(mimeType), null)
                }
            }

            apomRepository.updateDownload(
                track = track,
                format = format,
                state = DownloadState.DOWNLOADED,
                progress = 1f,
                filePath = uri.toString(),
            )
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            apomRepository.updateDownload(
                track = track,
                format = format,
                state = DownloadState.FAILED,
                progress = 0f,
                errorMessage = t.message ?: "Download failed",
            )
            Result.failure()
        }
    }

    /**
     * Minimal, zero-dependency ID3v2.3 writer that strips any empty/old ID3v2 tag and prepends
     * UTF-16 TIT2 (Title), TPE1 (Artist), TALB (Album), and APIC (Front Cover art) frames.
     */
    private fun embedId3v23Tags(
        mp3Bytes: ByteArray,
        title: String,
        artist: String,
        album: String,
        coverBytes: ByteArray?,
        coverMime: String,
    ): ByteArray {
        // Strip existing ID3v2 header if present
        val audioStart = if (mp3Bytes.size >= 10 &&
            mp3Bytes[0] == 'I'.code.toByte() &&
            mp3Bytes[1] == 'D'.code.toByte() &&
            mp3Bytes[2] == '3'.code.toByte()
        ) {
            val s0 = mp3Bytes[6].toInt() and 0x7F
            val s1 = mp3Bytes[7].toInt() and 0x7F
            val s2 = mp3Bytes[8].toInt() and 0x7F
            val s3 = mp3Bytes[9].toInt() and 0x7F
            (10 + ((s0 shl 21) or (s1 shl 14) or (s2 shl 7) or s3)).coerceAtMost(mp3Bytes.size)
        } else 0

        val framesOut = java.io.ByteArrayOutputStream()
        fun writeId3Frame(frameId: String, payload: ByteArray) {
            framesOut.write(frameId.toByteArray(Charsets.US_ASCII))
            val len = payload.size
            framesOut.write(byteArrayOf(
                ((len shr 24) and 0xFF).toByte(),
                ((len shr 16) and 0xFF).toByte(),
                ((len shr 8) and 0xFF).toByte(),
                (len and 0xFF).toByte(),
            ))
            framesOut.write(byteArrayOf(0, 0)) // flags
            framesOut.write(payload)
        }
        fun textPayload(value: String): ByteArray {
            val utf16 = value.toByteArray(Charsets.UTF_16LE)
            return ByteArray(3 + utf16.size).also {
                it[0] = 0x01 // UTF-16 with BOM
                it[1] = 0xFF.toByte()
                it[2] = 0xFE.toByte()
                System.arraycopy(utf16, 0, it, 3, utf16.size)
            }
        }

        if (title.isNotBlank()) writeId3Frame("TIT2", textPayload(title))
        if (artist.isNotBlank()) writeId3Frame("TPE1", textPayload(artist))
        if (album.isNotBlank()) writeId3Frame("TALB", textPayload(album))

        if (coverBytes != null && coverBytes.isNotEmpty()) {
            val mimeBytes = coverMime.toByteArray(Charsets.ISO_8859_1)
            val apic = java.io.ByteArrayOutputStream(mimeBytes.size + 4 + coverBytes.size)
            apic.write(0x00) // ISO-8859-1 text encoding for MIME + empty description
            apic.write(mimeBytes)
            apic.write(0x00) // null terminator for MIME
            apic.write(0x03) // picture type: Front Cover
            apic.write(0x00) // null terminator for description
            apic.write(coverBytes)
            writeId3Frame("APIC", apic.toByteArray())
        }

        val body = framesOut.toByteArray()
        val tagLen = body.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            0x03, 0x00, // ID3v2.3
            0x00,       // flags
            ((tagLen shr 21) and 0x7F).toByte(),
            ((tagLen shr 14) and 0x7F).toByte(),
            ((tagLen shr 7) and 0x7F).toByte(),
            (tagLen and 0x7F).toByte(),
        )
        val audioLen = mp3Bytes.size - audioStart
        val result = ByteArray(header.size + body.size + audioLen)
        System.arraycopy(header, 0, result, 0, header.size)
        System.arraycopy(body, 0, result, header.size, body.size)
        System.arraycopy(mp3Bytes, audioStart, result, header.size + body.size, audioLen)
        return result
    }
}
