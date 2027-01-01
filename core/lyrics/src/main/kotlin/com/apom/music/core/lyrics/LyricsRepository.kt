package com.apom.music.core.lyrics

import com.apom.music.core.database.ApomRepository
import com.apom.music.core.datastore.ApomPreferences
import com.apom.music.core.model.LyricLine
import com.apom.music.core.model.LyricsData
import com.apom.music.core.model.Track
import com.apom.music.core.model.TranslationLanguage
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")

@Singleton
class LyricsRepository @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val apomRepository: ApomRepository,
    private val preferences: ApomPreferences,
    private val translator: LyricsTranslator,
) {
    private val translatedLanguageCache = ConcurrentHashMap<String, String>()

    private fun cleanMetadataForLookup(track: Track): Track {
        val artistUnknown = track.artist.isBlank() ||
            track.artist.equals("Unknown Artist", ignoreCase = true) ||
            track.artist.equals("<unknown>", ignoreCase = true)
        if (artistUnknown && track.title.contains(" - ")) {
            val a = track.title.substringBefore(" - ").trim()
            val t = track.title.substringAfter(" - ").trim()
            if (a.isNotBlank() && t.isNotBlank()) {
                return track.copy(artist = a, title = t)
            }
        }
        return track
    }

    suspend fun getLyrics(track: Track, forceRefresh: Boolean = false): Result<LyricsData> = runCatching {
        if (!forceRefresh) {
            apomRepository.getCachedLyrics(track.id)?.let { cached ->
                val langCode = translatedLanguageCache[track.id]
                return@runCatching cached.copy(translatedLanguageCode = langCode)
            }
        }

        if (preferences.currentSettings().localOnlyMode) {
            error("Local-only mode is enabled — no cached lyrics for this track.")
        }

        val lookup = cleanMetadataForLookup(track)
        val hasArtist = lookup.artist.isNotBlank() &&
            !lookup.artist.equals("Unknown Artist", ignoreCase = true) &&
            !lookup.artist.equals("<unknown>", ignoreCase = true)

        val response = if (hasArtist) {
            httpClient.get("https://lrclib.net/api/get") {
                parameter("track_name", lookup.title)
                parameter("artist_name", lookup.artist)
                if (lookup.album.isNotBlank()) parameter("album_name", lookup.album)
                if (lookup.durationMs > 0) parameter("duration", (lookup.durationMs / 1000L).toInt())
            }
        } else null

        val data = if (response != null && response.status.isSuccess()) {
            val obj = json.parseToJsonElement(response.bodyAsText()).jsonObject
            val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
            val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
            when {
                !synced.isNullOrBlank() -> LyricsData(track.id, parseLrc(synced), true, "LRCLIB")
                !plain.isNullOrBlank() -> LyricsData(
                    track.id,
                    plain.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) },
                    false,
                    "LRCLIB",
                )
                else -> searchFallback(lookup, track.id)
            }
        } else {
            searchFallback(lookup, track.id)
        }

        apomRepository.saveLyrics(data)
        data
    }

    suspend fun ensureTranslation(
        data: LyricsData,
        targetLanguageOverride: TranslationLanguage? = null,
    ): Result<LyricsData> = runCatching {
        val currentPrefs = preferences.currentSettings()
        if (currentPrefs.localOnlyMode) {
            return@runCatching data
        }
        val target = targetLanguageOverride ?: currentPrefs.translationLanguage
        if (target == TranslationLanguage.OFF || data.lines.isEmpty()) {
            return@runCatching data.copy(
                lines = data.lines.map { it.copy(persianTranslation = null) },
                translatedLanguageCode = TranslationLanguage.OFF.code,
            )
        }

        // Fast reuse if already translated into the exact same target language
        if (data.translatedLanguageCode == target.code &&
            data.lines.any { !it.persianTranslation.isNullOrBlank() }
        ) {
            return@runCatching data
        }

        // Smart skip: if the lyrics script already matches the target language (e.g., Persian song -> Persian)
        if (isAlreadyTargetScript(data.lines, target)) {
            return@runCatching data.copy(
                lines = data.lines.map { it.copy(persianTranslation = null) },
                translatedLanguageCode = target.code,
            )
        }

        val translatedLines = translator.translateLines(data.lines, target)
        val updated = data.copy(lines = translatedLines, translatedLanguageCode = target.code)
        translatedLanguageCache[data.trackId] = target.code
        apomRepository.saveLyrics(updated)
        updated
    }

    private fun isAlreadyTargetScript(lines: List<LyricLine>, target: TranslationLanguage): Boolean {
        val sample = lines.take(12).joinToString(" ") { it.text }
        val letters = sample.filter { it.isLetter() }
        if (letters.length < 10) return false
        return when (target) {
            TranslationLanguage.PERSIAN, TranslationLanguage.ARABIC -> {
                val arabicChars = letters.count { it in '\u0600'..'\u06FF' }
                arabicChars.toFloat() / letters.length > 0.55f
            }
            TranslationLanguage.RUSSIAN -> {
                val cyrillic = letters.count { it in '\u0400'..'\u04FF' }
                cyrillic.toFloat() / letters.length > 0.55f
            }
            TranslationLanguage.KOREAN -> {
                val hangul = letters.count { it in '\uAC00'..'\uD7AF' }
                hangul.toFloat() / letters.length > 0.45f
            }
            TranslationLanguage.JAPANESE -> {
                val jp = letters.count { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FAF' }
                jp.toFloat() / letters.length > 0.45f
            }
            else -> false
        }
    }

    private suspend fun searchFallback(lookup: Track, trackId: String): LyricsData {
        val cleanArtist = lookup.artist.takeUnless {
            it.equals("Unknown Artist", ignoreCase = true) || it.equals("<unknown>", ignoreCase = true)
        }.orEmpty()
        val searchRes = httpClient.get("https://lrclib.net/api/search") {
            parameter("q", "$cleanArtist ${lookup.title}".trim())
        }
        if (!searchRes.status.isSuccess()) error("No lyrics found for this track.")
        val arr = json.parseToJsonElement(searchRes.bodyAsText()).jsonArray
        val first = arr.firstOrNull()?.jsonObject ?: error("No lyrics found for this track.")
        val synced = first["syncedLyrics"]?.jsonPrimitive?.contentOrNull
        val plain = first["plainLyrics"]?.jsonPrimitive?.contentOrNull
        return when {
            !synced.isNullOrBlank() -> LyricsData(trackId, parseLrc(synced), true, "LRCLIB")
            !plain.isNullOrBlank() -> LyricsData(
                trackId,
                plain.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) },
                false,
                "LRCLIB",
            )
            else -> error("No lyrics found for this track.")
        }
    }

    private fun parseLrc(raw: String): List<LyricLine> =
        raw.lines().mapNotNull { line ->
            val match = LRC_LINE_REGEX.matchEntire(line.trim()) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fractionRaw = match.groupValues[3]
            val millis = when (fractionRaw.length) {
                1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                3 -> fractionRaw.toLongOrNull() ?: 0L
                else -> 0L
            }
            val text = match.groupValues[4].trim()
            if (text.isEmpty()) return@mapNotNull null
            LyricLine(
                timeMs = minutes * 60_000L + seconds * 1000L + millis,
                text = text,
            )
        }.sortedBy { it.timeMs }
}

@Singleton
class LyricsTranslator @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
) {
    suspend fun translateLines(
        lines: List<LyricLine>,
        target: TranslationLanguage,
    ): List<LyricLine> {
        val joined = lines.joinToString("\n") { it.text }
        val result = translateText(joined, target.code) ?: return lines
        val (translatedFull, detectedSourceLang) = result

        // Skip showing redundant translations when source language already equals target language.
        if (detectedSourceLang != null && detectedSourceLang.startsWith(target.code, ignoreCase = true)) {
            return lines.map { it.copy(persianTranslation = null) }
        }

        val split = translatedFull.split("\n")
        return lines.mapIndexed { idx, line ->
            val candidate = split.getOrNull(idx)?.trim()
            val meaningful = candidate.takeIf {
                !it.isNullOrBlank() && !it.equals(line.text.trim(), ignoreCase = true)
            }
            line.copy(persianTranslation = meaningful)
        }
    }

    private suspend fun translateText(text: String, targetCode: String): Pair<String, String?>? = runCatching {
        val encoded = URLEncoder.encode(text, StandardCharsets.UTF_8.name())
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetCode&dt=t&q=$encoded"
        val res = httpClient.get(url)
        if (!res.status.isSuccess()) return@runCatching null
        val root = json.parseToJsonElement(res.bodyAsText()) as? JsonArray ?: return@runCatching null
        val sentences = root.getOrNull(0) as? JsonArray ?: return@runCatching null
        val detectedLang = root.getOrNull(2)?.jsonPrimitive?.contentOrNull
        val translated = buildString {
            sentences.forEach { item ->
                val part = (item as? JsonArray)?.getOrNull(0)?.jsonPrimitive?.contentOrNull
                if (part != null) append(part)
            }
        }.takeIf { it.isNotBlank() } ?: return@runCatching null
        translated to detectedLang
    }.getOrNull()
}
