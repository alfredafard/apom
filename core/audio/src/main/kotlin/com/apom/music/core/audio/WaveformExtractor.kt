package com.apom.music.core.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Extracts a lightweight normalized amplitude envelope (default 60 bars in 0.14f..1.0f)
 * from local or downloaded audio files using sparse seeking on Dispatchers.IO.
 * Cached both in RAM (LruCache) and on disk (filesDir/waveforms/) so each song is analyzed once.
 */
@Singleton
class WaveformExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cacheDir = File(context.filesDir, "waveforms").apply { mkdirs() }
    private val memCache = LruCache<String, List<Float>>(48)

    suspend fun extractForUri(uriString: String?, barCount: Int = 60): List<Float>? {
        if (uriString.isNullOrBlank()) return null
        if (uriString.startsWith("http://", ignoreCase = true) || uriString.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val key = sha1(uriString)
        memCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            val diskFile = File(cacheDir, "$key.json")
            if (diskFile.exists()) {
                val cached = runCatching {
                    val arr = JSONArray(diskFile.readText())
                    List(arr.length()) { i -> arr.optDouble(i, 0.25).toFloat().coerceIn(0.14f, 1f) }
                }.getOrNull()
                if (!cached.isNullOrEmpty()) {
                    memCache.put(key, cached)
                    return@withContext cached
                }
            }

            val parsed = runCatching { decodeSparseEnvelope(Uri.parse(uriString), barCount) }.getOrNull()
                ?.takeIf { it.size >= 16 }
                ?: return@withContext null

            memCache.put(key, parsed)
            runCatching {
                val arr = JSONArray()
                parsed.forEach { arr.put(it.toDouble()) }
                diskFile.writeText(arr.toString())
            }
            parsed
        }
    }

    fun clearDiskCache(): Long {
        var deleted = 0L
        cacheDir.listFiles()?.forEach { file ->
            deleted += file.length()
            runCatching { file.delete() }
        }
        memCache.evictAll()
        return deleted
    }

    fun diskCacheSizeBytes(): Long =
        cacheDir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun decodeSparseEnvelope(uri: Uri, barCount: Int): List<Float>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val localPath = uri.path
            if (uri.scheme == "file" && !localPath.isNullOrBlank()) {
                extractor.setDataSource(localPath)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            if (durationUs <= 0L) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrackIndex)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val peaks = FloatArray(barCount)

            // Sample one short burst per bucket across the track (super fast, ~80-180ms per song).
            for (bucket in 0 until barCount) {
                val targetUs = ((bucket.toFloat() + 0.5f) / barCount.toFloat() * durationUs).toLong()
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var sumSq = 0.0
                var sampleCount = 0
                var inputDone = false
                var burstsDecoded = 0

                while (burstsDecoded < 3) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val size = extractor.readSampleData(inBuf, 0)
                                if (size < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val n = shortBuf.remaining()
                            var i = 0
                            // Sub-sample every 4th PCM sample for ultra-low CPU cost
                            while (i < n) {
                                val s = abs(shortBuf.get(i).toInt()) / 32768f
                                sumSq += (s * s).toDouble()
                                sampleCount++
                                i += 4
                            }
                            burstsDecoded++
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                        break
                    }
                }
                peaks[bucket] = if (sampleCount > 0) sqrt(sumSq / sampleCount).toFloat() else 0.1f
            }

            val maxPeak = peaks.maxOrNull()?.takeIf { it > 0.01f } ?: 1f
            return peaks.map { raw ->
                val normalized = (raw / maxPeak).coerceIn(0f, 1f)
                // Gentle dynamic compression so quiet intros stay visible and peaks punch nicely
                (0.16f + 0.84f * sqrt(normalized.toDouble()).toFloat()).coerceIn(0.16f, 1f)
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun sha1(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(24)
    }
}
