package com.apom.music.core.innertube

import android.content.Context
import android.net.Uri
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

private const val DEEZER_BF_SECRET = "g4el58wc0zvf9na1"
private val DEEZER_BF_IV = byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7)
private const val DEEZER_CHUNK_SIZE = 2048
private const val SC_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/**
 * SoundCloud public resolver: requires ZERO login, ZERO ARL, and avoids YouTube's bot wall.
 * Prefers full progressive MP3 streams (skips 30s Go+ previews whenever a full stream exists).
 */
@Singleton
class SoundCloudResolver @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
) {
    @Volatile
    private var cachedClientId: String? = null

    private val assetJsRegex = Regex("""https://a-v2\.sndcdn\.com/assets/[^"]+\.js""")
    private val clientIdRegex = Regex("""client_id\s*[:=]\s*["']([A-Za-z0-9]{24,40})["']""")

    suspend fun resolveByTrack(track: Track): Result<ResolvedStream> = withContext(Dispatchers.IO) { runCatching {
        val query = buildString {
            append(track.title)
            if (track.artist.isNotBlank() && !track.artist.equals("Unknown Artist", true)) {
                append(" ")
                append(track.artist)
            }
        }.trim()
        val clientId = getClientId() ?: error("SoundCloud client_id unavailable")
        val searchRes = httpClient.get("https://api-v2.soundcloud.com/search/tracks") {
            parameter("q", query)
            parameter("limit", 8)
            parameter("client_id", clientId)
            header("User-Agent", SC_USER_AGENT)
        }
        if (searchRes.status.value == 401 || searchRes.status.value == 403) {
            cachedClientId = null
            error("SoundCloud client_id expired")
        }
        if (!searchRes.status.isSuccess()) error("SoundCloud search HTTP ${searchRes.status.value}")

        val collection = json.parseToJsonElement(searchRes.bodyAsText())
            .jsonObject["collection"]?.jsonArray.orEmpty()
            .mapNotNull { it as? kotlinx.serialization.json.JsonObject }

        // Prefer full-length non-preview tracks (duration close to full_duration)
        val ranked = collection.filter { item ->
            val dur = item["duration"]?.jsonPrimitive?.longOrNull ?: 0L
            val fullDur = item["full_duration"]?.jsonPrimitive?.longOrNull ?: dur
            dur > 45_000L && dur >= (fullDur * 0.85).toLong()
        }.ifEmpty {
            collection.filter { (it["duration"]?.jsonPrimitive?.longOrNull ?: 0L) > 45_000L }
        }

        val best = ranked.firstOrNull() ?: error("No full SoundCloud match for \"${track.title}\"")
        val transcodings = best["media"]?.jsonObject?.get("transcodings")?.jsonArray.orEmpty()
            .mapNotNull { it as? kotlinx.serialization.json.JsonObject }

        // Prefer unencrypted progressive MP3, then unencrypted HLS (skip DRM-encrypted cbc/ctr HLS).
        val chosen = transcodings.firstOrNull { tr ->
            val proto = tr["format"]?.jsonObject?.get("protocol")?.jsonPrimitive?.contentOrNull
            val mime = tr["format"]?.jsonObject?.get("mime_type")?.jsonPrimitive?.contentOrNull.orEmpty()
            val url = tr["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            proto == "progressive" && mime.contains("mpeg") && !url.contains("encrypted", ignoreCase = true)
        } ?: transcodings.firstOrNull { tr ->
            val proto = tr["format"]?.jsonObject?.get("protocol")?.jsonPrimitive?.contentOrNull
            val url = tr["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            proto == "progressive" && !url.contains("encrypted", ignoreCase = true)
        } ?: transcodings.firstOrNull { tr ->
            val proto = tr["format"]?.jsonObject?.get("protocol")?.jsonPrimitive?.contentOrNull
            val mime = tr["format"]?.jsonObject?.get("mime_type")?.jsonPrimitive?.contentOrNull.orEmpty()
            val url = tr["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            proto == "hls" &&
                !mime.contains("encrypted", ignoreCase = true) &&
                !url.contains("encrypted", ignoreCase = true) &&
                !url.contains("hls-cbc", ignoreCase = true)
        } ?: error("No unencrypted SoundCloud stream for \"${track.title}\"")

        val chosenProtocol = chosen["format"]?.jsonObject?.get("protocol")?.jsonPrimitive?.contentOrNull.orEmpty()
        val transcodingUrl = chosen["url"]?.jsonPrimitive?.contentOrNull
            ?: error("Missing SoundCloud transcoding URL")
        val streamLookup = httpClient.get(transcodingUrl) {
            parameter("client_id", clientId)
            header("User-Agent", SC_USER_AGENT)
        }
        if (!streamLookup.status.isSuccess()) error("SoundCloud stream HTTP ${streamLookup.status.value}")
        val finalUrl = json.parseToJsonElement(streamLookup.bodyAsText())
            .jsonObject["url"]?.jsonPrimitive?.contentOrNull
            ?: error("Empty SoundCloud stream URL")

        ResolvedStream(
            url = finalUrl,
            userAgent = SC_USER_AGENT,
            mimeType = if (chosenProtocol == "hls") "application/x-mpegURL" else "audio/mpeg",
            bitrate = 128_000L,
            providerLabel = if (chosenProtocol == "hls") "SoundCloud HLS" else "SoundCloud MP3",
        )
    }.onFailure { if (it is CancellationException) throw it } }

    private suspend fun getClientId(): String? {
        cachedClientId?.let { return it }
        return runCatching {
            val html = httpClient.get("https://soundcloud.com") {
                header("User-Agent", SC_USER_AGENT)
            }.bodyAsText()
            val jsUrls = assetJsRegex.findAll(html).map { it.value }.toList().takeLast(8).reversed()
            for (url in jsUrls) {
                val js = runCatching {
                    httpClient.get(url) { header("User-Agent", SC_USER_AGENT) }.bodyAsText()
                }.getOrNull() ?: continue
                val match = clientIdRegex.find(js)?.groupValues?.getOrNull(1)
                if (!match.isNullOrBlank()) {
                    cachedClientId = match
                    return@runCatching match
                }
            }
            null
        }.getOrNull()
    }
}

/**
 * Deezer resolver using the user's own ARL cookie (captured via WebView login or Settings).
 * Downloads and decrypts Deezer Blowfish-CBC chunks locally into a clean MP3/FLAC file
 * ready for ExoPlayer (with full 10-band EQ/LDAC) and offline saving.
 */
@Singleton
class DeezerResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferences: ApomPreferences,
) {
    private data class CachedDeezerSession(
        val arl: String,
        val apiToken: String,
        val licenseToken: String,
        val sessionCookie: String,
        val expiresAtMs: Long,
    )

    private val sessionMutex = Mutex()
    @Volatile
    private var cachedSession: CachedDeezerSession? = null

    private suspend fun getOrRefreshSession(arl: String, forceRefresh: Boolean = false): CachedDeezerSession =
        sessionMutex.withLock {
            val now = System.currentTimeMillis()
            val existing = cachedSession
            if (!forceRefresh && existing != null && existing.arl == arl && now < existing.expiresAtMs) {
                return@withLock existing
            }
            val gwRes = httpClient.post("https://www.deezer.com/ajax/gw-light.php") {
                parameter("method", "deezer.getUserData")
                parameter("input", "3")
                parameter("api_version", "1.0")
                parameter("api_token", "")
                header("Cookie", "arl=$arl")
                header("User-Agent", SC_USER_AGENT)
            }
            val extraCookies = gwRes.headers.getAll("Set-Cookie").orEmpty()
                .map { it.substringBefore(";").trim() }
                .filter { it.contains("=") && !it.startsWith("arl=") }
            val sessionCookie = (listOf("arl=$arl") + extraCookies).distinctBy { it.substringBefore("=") }
                .joinToString("; ")

            val gwObj = json.parseToJsonElement(gwRes.bodyAsText()).jsonObject
            val resultsObj = gwObj["results"]?.jsonObject ?: error("Invalid Deezer session")
            val apiToken = resultsObj["checkForm"]?.jsonPrimitive?.contentOrNull
                ?: error("Deezer ARL expired or invalid")
            val userObj = resultsObj["USER"]?.jsonObject
            val licenseToken = userObj?.get("OPTIONS")?.jsonObject?.get("license_token")?.jsonPrimitive?.contentOrNull
                ?: error("Missing Deezer license token")
            val userId = userObj["USER_ID"]?.jsonPrimitive?.longOrNull ?: 0L
            if (userId == 0L) error("Deezer ARL is not signed in")

            CachedDeezerSession(
                arl = arl,
                apiToken = apiToken,
                licenseToken = licenseToken,
                sessionCookie = sessionCookie,
                expiresAtMs = now + 20 * 60 * 1000L, // cache 20 minutes -> skips slow getUserData on every song tap!
            ).also { cachedSession = it }
        }

    suspend fun resolveByTrack(track: Track): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        runCatching {
            val arl = preferences.currentSettings().deezerArl.trim()
            if (arl.isBlank()) error("Deezer ARL not configured")

            // 0. Fast-path: check already-cached decrypted MP3 file BEFORE hitting ANY network endpoint!
            val knownDzId = track.id.removePrefix("dz_")
                .takeIf { track.id.startsWith("dz_") && it.all(Char::isDigit) }
            val cacheDir = File(context.cacheDir, "deezer_streams").apply { mkdirs() }
            if (knownDzId != null) {
                val cachedFile = File(cacheDir, "dz_${knownDzId}.mp3")
                if (cachedFile.exists() && cachedFile.length() >= 16_384L) {
                    return@runCatching ResolvedStream(
                        url = Uri.fromFile(cachedFile).toString(),
                        userAgent = SC_USER_AGENT,
                        mimeType = "audio/mpeg",
                        bitrate = 128_000L,
                        providerLabel = "Deezer Cached",
                    )
                }
            }

            // 1. Use exact Deezer ID when available (zero extra search call!), otherwise search by Title + Artist
            val trackId = knownDzId
                ?: run {
                    val query = buildString {
                        append(track.title)
                        if (track.artist.isNotBlank() && !track.artist.equals("Unknown Artist", true)) {
                            append(" ")
                            append(track.artist)
                        }
                    }.trim()
                    val searchRes = httpClient.get("https://api.deezer.com/search/track") {
                        parameter("q", query)
                        parameter("limit", 3)
                    }
                    if (!searchRes.status.isSuccess()) error("Deezer search HTTP ${searchRes.status.value}")
                    json.parseToJsonElement(searchRes.bodyAsText())
                        .jsonObject["data"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("id")?.jsonPrimitive?.contentOrNull
                        ?: error("No Deezer match for \"${track.title}\"")
                }

            val outFile = File(cacheDir, "dz_${trackId}.mp3")
            if (outFile.exists() && outFile.length() >= 16_384L) {
                return@runCatching ResolvedStream(
                    url = Uri.fromFile(outFile).toString(),
                    userAgent = SC_USER_AGENT,
                    mimeType = "audio/mpeg",
                    bitrate = 128_000L,
                    providerLabel = "Deezer Cached",
                )
            }

            // 2. Reuse cached Deezer session (skips extra getUserData HTTP roundtrip!)
            var session = getOrRefreshSession(arl)

            // 3. Get TRACK_TOKEN via song.getListData (primary), refresh session once if stale
            suspend fun fetchTrackToken(s: CachedDeezerSession): String? {
                val listRes = httpClient.post("https://www.deezer.com/ajax/gw-light.php") {
                    parameter("method", "song.getListData")
                    parameter("input", "3")
                    parameter("api_version", "1.0")
                    parameter("api_token", s.apiToken)
                    header("Cookie", s.sessionCookie)
                    header("User-Agent", SC_USER_AGENT)
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject {
                        putJsonArray("sng_ids") { add(kotlinx.serialization.json.JsonPrimitive(trackId)) }
                    }.toString())
                }
                val listSongObj = json.parseToJsonElement(listRes.bodyAsText()).jsonObject["results"]
                    ?.jsonObject?.get("data")?.jsonArray?.firstOrNull()?.jsonObject
                listSongObj?.get("TRACK_TOKEN")?.jsonPrimitive?.contentOrNull?.let { return it }

                val pageRes = httpClient.post("https://www.deezer.com/ajax/gw-light.php") {
                    parameter("method", "deezer.pageTrack")
                    parameter("input", "3")
                    parameter("api_version", "1.0")
                    parameter("api_token", s.apiToken)
                    header("Cookie", s.sessionCookie)
                    header("User-Agent", SC_USER_AGENT)
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("sng_id", trackId) }.toString())
                }
                json.parseToJsonElement(pageRes.bodyAsText()).jsonObject["results"]
                    ?.jsonObject?.get("DATA")?.jsonObject?.get("TRACK_TOKEN")?.jsonPrimitive?.contentOrNull
                    ?.let { return it }

                val songRes = httpClient.post("https://www.deezer.com/ajax/gw-light.php") {
                    parameter("method", "song.getData")
                    parameter("input", "3")
                    parameter("api_version", "1.0")
                    parameter("api_token", s.apiToken)
                    header("Cookie", s.sessionCookie)
                    header("User-Agent", SC_USER_AGENT)
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("sng_id", trackId) }.toString())
                }
                return json.parseToJsonElement(songRes.bodyAsText()).jsonObject["results"]
                    ?.jsonObject?.get("TRACK_TOKEN")?.jsonPrimitive?.contentOrNull
            }

            var trackToken = fetchTrackToken(session)
            if (trackToken == null) {
                session = getOrRefreshSession(arl, forceRefresh = true)
                trackToken = fetchTrackToken(session)
                    ?: error("Missing Deezer track token")
            }

            // 4. Request media URL (MP3_320 -> MP3_128 depending on account tier)
            val mediaPayload = buildJsonObject {
                put("license_token", session.licenseToken)
                putJsonArray("media") {
                    add(buildJsonObject {
                        put("type", "FULL")
                        put("formats", buildJsonArray {
                            add(buildJsonObject { put("cipher", "BF_CBC_STRIPE"); put("format", "MP3_320") })
                            add(buildJsonObject { put("cipher", "BF_CBC_STRIPE"); put("format", "MP3_128") })
                        })
                    })
                }
                putJsonArray("track_tokens") { add(kotlinx.serialization.json.JsonPrimitive(trackToken)) }
            }
            val mediaRes = httpClient.post("https://media.deezer.com/v1/get_url") {
                contentType(ContentType.Application.Json)
                header("User-Agent", SC_USER_AGENT)
                setBody(mediaPayload.toString())
            }
            val mediaObj = json.parseToJsonElement(mediaRes.bodyAsText()).jsonObject["data"]
                ?.jsonArray?.firstOrNull()?.jsonObject?.get("media")?.jsonArray?.firstOrNull()?.jsonObject
                ?: error("Deezer media URL unavailable for this account/region")
            val mediaUrl = mediaObj["sources"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("url")?.jsonPrimitive?.contentOrNull
                ?: error("Missing Deezer CDN URL")
            val formatLabel = mediaObj["format"]?.jsonPrimitive?.contentOrNull.orEmpty()

            // 5. Decrypt IN-PLACE (zero double-RAM copyOf!) and write atomically off main thread
            val encryptedBytes = httpClient.get(mediaUrl) {
                header("User-Agent", SC_USER_AGENT)
            }.readRawBytes()
            val bfKey = deriveBlowfishKey(trackId)
            decryptDeezerCbcStripeInPlace(encryptedBytes, bfKey)
            val tmpFile = File(cacheDir, "dz_${trackId}.mp3.tmp")
            tmpFile.writeBytes(encryptedBytes)
            if (!tmpFile.renameTo(outFile)) {
                outFile.writeBytes(encryptedBytes)
                tmpFile.delete()
            }

            ResolvedStream(
                url = Uri.fromFile(outFile).toString(),
                userAgent = SC_USER_AGENT,
                mimeType = "audio/mpeg",
                bitrate = if (formatLabel.contains("320")) 320_000L else 128_000L,
                providerLabel = "Deezer ${formatLabel.ifBlank { "MP3" }}",
            )
        }.onFailure { if (it is CancellationException) throw it }
    }

    private fun deriveBlowfishKey(trackId: String): ByteArray {
        val md5 = MessageDigest.getInstance("MD5").digest(trackId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val key = ByteArray(16)
        for (i in 0 until 16) {
            key[i] = (md5[i].code xor md5[i + 16].code xor DEEZER_BF_SECRET[i].code).toByte()
        }
        return key
    }

    private fun decryptDeezerCbcStripeInPlace(buffer: ByteArray, key: ByteArray) {
        val cipher = Cipher.getInstance("Blowfish/CBC/NoPadding")
        val keySpec = SecretKeySpec(key, "Blowfish")
        val ivSpec = IvParameterSpec(DEEZER_BF_IV)
        var offset = 0
        var chunkIndex = 0
        while (offset + DEEZER_CHUNK_SIZE <= buffer.size) {
            if (chunkIndex % 3 == 0) {
                cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
                cipher.doFinal(buffer, offset, DEEZER_CHUNK_SIZE, buffer, offset)
            }
            offset += DEEZER_CHUNK_SIZE
            chunkIndex++
        }
    }
}
