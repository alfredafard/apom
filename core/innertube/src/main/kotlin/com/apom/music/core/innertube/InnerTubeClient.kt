package com.apom.music.core.innertube

import com.apom.music.core.model.AlbumSummary
import com.apom.music.core.model.ArtistProfile
import com.apom.music.core.model.ArtistSummary
import com.apom.music.core.model.FeedSection
import com.apom.music.core.model.Playlist
import com.apom.music.core.model.SourceType
import com.apom.music.core.model.Track
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedStream(
    val url: String,
    val userAgent: String,
    val mimeType: String,
    val bitrate: Long,
    val providerLabel: String = "Deezer",
)

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 25_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 25_000
        }
    }
}

/**
 * Clean primary music catalog backed by Deezer's public REST API (exact IDs, artists,
 * albums, durations, and high-res covers) — zero Google/YouTube bot walls.
 */
@Singleton
class DeezerCatalogClient @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
) {
    /**
     * Personalized feed driven strictly by the user's OWN searches, listening history,
     * liked artists, local device artists, and selected favorite genres.
     * No generic global Top Charts are forced onto the user.
     */
    suspend fun getPersonalizedFeed(
        recentSearches: List<String>,
        recentArtists: List<String>,
        likedArtists: List<String> = emptyList(),
        localArtists: List<String> = emptyList(),
        favoriteGenres: List<Pair<String, String>> = emptyList(), // label to query
        excludedTrackIds: Set<String> = emptySet(),
        excludedArtists: Set<String> = emptySet(),
    ): Result<Pair<List<FeedSection>, List<Playlist>>> = runCatching {
        val cleanArtist: (String) -> Boolean = { name ->
            val t = name.trim()
            t.length >= 2 &&
                !t.equals("Unknown Artist", ignoreCase = true) &&
                !t.equals("<unknown>", ignoreCase = true) &&
                excludedArtists.none { it.equals(t, ignoreCase = true) }
        }

        data class FeedSeed(val query: String, val title: String, val fetchPlaylist: Boolean)
        val candidates = mutableListOf<FeedSeed>()
        val usedKeys = mutableSetOf<String>()

        fun addSeed(query: String, title: String, fetchPlaylist: Boolean = false) {
            val q = query.trim()
            if (q.length < 2) return
            val key = q.lowercase()
            if (usedKeys.add(key)) {
                candidates.add(FeedSeed(q, title, fetchPlaylist))
            }
        }

        // 1. Boosted liked artists first (smart feedback loop)
        likedArtists.filter(cleanArtist).distinctBy { it.lowercase() }.take(2).forEach { artist ->
            addSeed(artist, "More like $artist", fetchPlaylist = true)
        }

        // 2. Recent searches
        recentSearches.map { it.trim() }.filter { it.length >= 2 }.distinctBy { it.lowercase() }.take(2).forEach { q ->
            addSeed(q, "Because you searched \"$q\"", fetchPlaylist = true)
        }

        // 3. Recently played artists
        recentArtists.filter(cleanArtist).distinctBy { it.lowercase() }.take(2).forEach { artist ->
            addSeed(artist, "More like $artist", fetchPlaylist = false)
        }

        // 4. Local device library artists
        localArtists.filter(cleanArtist).distinctBy { it.lowercase() }.take(2).forEach { artist ->
            addSeed(artist, "From your local taste • $artist", fetchPlaylist = false)
        }

        // 5. User-selected favorite genres
        favoriteGenres.take(3).forEach { (label, query) ->
            addSeed(query, "Your $label mix", fetchPlaylist = true)
        }

        val finalSeeds = candidates.take(6)
        val sections = mutableListOf<FeedSection>()
        val playlists = mutableListOf<Playlist>()

        finalSeeds.forEachIndexed { idx, seed ->
            runCatching {
                val tracks = searchTracks(seed.query).getOrDefault(emptyList())
                    .filterNot { tr ->
                        tr.id in excludedTrackIds ||
                            excludedArtists.any { ex -> tr.artist.equals(ex, ignoreCase = true) }
                    }
                    .take(12)
                if (tracks.isNotEmpty()) {
                    sections.add(FeedSection(id = "personal_$idx", title = seed.title, items = tracks))
                }
            }
            if (seed.fetchPlaylist && playlists.size < 12) {
                runCatching {
                    playlists.addAll(searchPlaylists(seed.query, limit = 4).getOrDefault(emptyList()))
                }
            }
        }

        sections to playlists.distinctBy { it.id }.take(12)
    }

    /**
     * Personalized mood results tailored strictly to the user's own taste anchors
     * (liked artists, favorite genres, recent searches, listening history, local artists)
     * combined with mood modifiers (Focus / Night / Chill / Hype).
     */
    suspend fun getPersonalizedMoodResults(
        moodLabel: String,
        fallbackQuery: String,
        tasteAnchors: List<String>,
        excludedTrackIds: Set<String> = emptySet(),
        excludedArtists: Set<String> = emptySet(),
    ): Result<Pair<List<Track>, List<Playlist>>> = runCatching {
        val moodKeywords = when (moodLabel.lowercase()) {
            "focus" -> listOf("instrumental", "ambient", "focus")
            "night" -> listOf("dark", "atmospheric", "night")
            "chill" -> listOf("acoustic", "soft", "chill")
            "hype" -> listOf("heavy", "power", "hype")
            else -> listOf(moodLabel.lowercase())
        }

        val cleanAnchors = tasteAnchors
            .map { it.trim() }
            .filter { name ->
                name.length >= 2 &&
                    !name.equals("Unknown Artist", ignoreCase = true) &&
                    !name.equals("<unknown>", ignoreCase = true) &&
                    excludedArtists.none { it.equals(name, ignoreCase = true) }
            }
            .distinctBy { it.lowercase() }
            .take(3)

        val tracks = mutableListOf<Track>()
        val playlists = mutableListOf<Playlist>()

        if (cleanAnchors.isNotEmpty()) {
            cleanAnchors.forEachIndexed { idx, anchor ->
                val mod = moodKeywords[idx % moodKeywords.size]
                val combined = "$anchor $mod"
                runCatching {
                    tracks.addAll(
                        searchTracks(combined).getOrDefault(emptyList())
                            .filterNot { tr ->
                                tr.id in excludedTrackIds ||
                                    excludedArtists.any { ex -> tr.artist.equals(ex, ignoreCase = true) }
                            }
                            .take(10),
                    )
                }
                if (idx < 2) {
                    runCatching {
                        playlists.addAll(searchPlaylists(combined, limit = 4).getOrDefault(emptyList()))
                    }
                }
            }
            // If specific "anchor + modifier" returned sparse hits (common for niche bands),
            // pull broader mood playlists for the top anchor so results stay tightly on-taste.
            if (tracks.size < 8) {
                val topAnchor = cleanAnchors.first()
                runCatching {
                    tracks.addAll(
                        searchTracks(topAnchor).getOrDefault(emptyList())
                            .filterNot { tr ->
                                tr.id in excludedTrackIds ||
                                    excludedArtists.any { ex -> tr.artist.equals(ex, ignoreCase = true) }
                            }
                            .take(10),
                    )
                }
            }
        }

        // Only fall back to generic mood query when the user has no taste anchors or zero hits.
        if (tracks.isEmpty()) {
            runCatching {
                tracks.addAll(
                    searchTracks(fallbackQuery).getOrDefault(emptyList())
                        .filterNot { it.id in excludedTrackIds }
                        .take(18),
                )
            }
        }
        if (playlists.isEmpty()) {
            runCatching {
                playlists.addAll(searchPlaylists(fallbackQuery, limit = 8).getOrDefault(emptyList()))
            }
        }

        tracks.distinctBy { it.id }.take(24) to playlists.distinctBy { it.id }.take(10)
    }

    suspend fun searchArtists(query: String, limit: Int = 12): Result<List<ArtistSummary>> = runCatching {
        if (query.isBlank()) return@runCatching emptyList()
        val res = httpClient.get("https://api.deezer.com/search/artist") {
            parameter("q", query.trim())
            parameter("limit", limit)
        }
        if (!res.status.isSuccess()) error("Deezer artist search HTTP ${res.status.value}")
        parseArtistList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
    }

    suspend fun getArtistProfileByName(artistName: String): Result<ArtistProfile> = runCatching {
        val matches = searchArtists(artistName, limit = 1).getOrThrow()
        val artist = matches.firstOrNull() ?: error("Artist \"$artistName\" not found")
        getArtistProfileById(artist.id).getOrThrow()
    }

    suspend fun getArtistProfileById(artistId: String): Result<ArtistProfile> = runCatching {
        val cleanId = artistId.removePrefix("dz_art_")
        val infoRes = httpClient.get("https://api.deezer.com/artist/$cleanId")
        if (!infoRes.status.isSuccess()) error("Artist lookup HTTP ${infoRes.status.value}")
        val infoObj = json.parseToJsonElement(infoRes.bodyAsText()).jsonObject
        val artist = ArtistSummary(
            id = "dz_art_$cleanId",
            name = infoObj["name"]?.jsonPrimitive?.contentOrNull ?: "Unknown Artist",
            pictureUrl = infoObj["picture_xl"]?.jsonPrimitive?.contentOrNull
                ?: infoObj["picture_big"]?.jsonPrimitive?.contentOrNull
                ?: infoObj["picture_medium"]?.jsonPrimitive?.contentOrNull,
            fansCount = infoObj["nb_fan"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
        )

        val topTracks = runCatching {
            val res = httpClient.get("https://api.deezer.com/artist/$cleanId/top") {
                parameter("limit", 25)
            }
            if (res.status.isSuccess()) parseTrackList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
            else emptyList()
        }.getOrDefault(emptyList())

        val albums = runCatching {
            val res = httpClient.get("https://api.deezer.com/artist/$cleanId/albums") {
                parameter("limit", 12)
            }
            if (res.status.isSuccess()) {
                val data = json.parseToJsonElement(res.bodyAsText()).jsonObject["data"]?.jsonArray.orEmpty()
                data.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val aid = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    AlbumSummary(
                        id = "dz_alb_$aid",
                        title = title,
                        coverUrl = obj["cover_big"]?.jsonPrimitive?.contentOrNull
                            ?: obj["cover_medium"]?.jsonPrimitive?.contentOrNull,
                        releaseDate = obj["release_date"]?.jsonPrimitive?.contentOrNull.orEmpty().take(4),
                    )
                }.distinctBy { it.title.lowercase() }
            } else emptyList()
        }.getOrDefault(emptyList())

        val related = runCatching {
            val res = httpClient.get("https://api.deezer.com/artist/$cleanId/related") {
                parameter("limit", 12)
            }
            if (res.status.isSuccess()) parseArtistList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
            else emptyList()
        }.getOrDefault(emptyList())

        ArtistProfile(
            artist = artist,
            topTracks = topTracks.distinctBy { it.id },
            albums = albums,
            relatedArtists = related.distinctBy { it.id },
        )
    }

    private fun parseArtistList(root: JsonObject): List<ArtistSummary> {
        val data = root["data"]?.jsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            ArtistSummary(
                id = "dz_art_$id",
                name = name,
                pictureUrl = obj["picture_xl"]?.jsonPrimitive?.contentOrNull
                    ?: obj["picture_big"]?.jsonPrimitive?.contentOrNull
                    ?: obj["picture_medium"]?.jsonPrimitive?.contentOrNull,
                fansCount = obj["nb_fan"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
            )
        }.distinctBy { it.id }
    }

    suspend fun getHomeFeed(): Result<List<FeedSection>> = runCatching {
        val sections = mutableListOf<FeedSection>()

        // 1. Global Top Tracks chart
        runCatching {
            val res = httpClient.get("https://api.deezer.com/chart/0/tracks") {
                parameter("limit", 20)
            }
            if (res.status.isSuccess()) {
                val tracks = parseTrackList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
                if (tracks.isNotEmpty()) {
                    sections.add(FeedSection(id = "section_0", title = "Trending on Deezer", items = tracks))
                }
            }
        }

        // 2. Top Albums -> pull lead tracks from top editorial playlists
        runCatching {
            val plRes = httpClient.get("https://api.deezer.com/chart/0/playlists") {
                parameter("limit", 3)
            }
            if (plRes.status.isSuccess()) {
                val playlists = json.parseToJsonElement(plRes.bodyAsText())
                    .jsonObject["data"]?.jsonArray.orEmpty()
                    .mapNotNull { it as? JsonObject }
                playlists.forEachIndexed { idx, pl ->
                    val plId = pl["id"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
                    val plTitle = pl["title"]?.jsonPrimitive?.contentOrNull ?: "Featured Mix"
                    val trRes = httpClient.get("https://api.deezer.com/playlist/$plId/tracks") {
                        parameter("limit", 10)
                    }
                    if (trRes.status.isSuccess()) {
                        val tracks = parseTrackList(json.parseToJsonElement(trRes.bodyAsText()).jsonObject)
                        if (tracks.isNotEmpty()) {
                            sections.add(FeedSection(id = "section_${idx + 1}", title = plTitle, items = tracks))
                        }
                    }
                }
            }
        }

        if (sections.isEmpty()) error("Could not load Deezer feed. Check your connection.")
        sections
    }

    suspend fun searchTracks(query: String): Result<List<Track>> = runCatching {
        if (query.isBlank()) return@runCatching emptyList()
        val res = httpClient.get("https://api.deezer.com/search/track") {
            parameter("q", query.trim())
            parameter("limit", 30)
        }
        if (!res.status.isSuccess()) error("Deezer search HTTP ${res.status.value}")
        parseTrackList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
    }

    suspend fun getFeaturedPlaylists(limit: Int = 12): Result<List<Playlist>> = runCatching {
        val res = httpClient.get("https://api.deezer.com/chart/0/playlists") {
            parameter("limit", limit)
        }
        if (!res.status.isSuccess()) error("Deezer playlists HTTP ${res.status.value}")
        parsePlaylistList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
    }

    suspend fun searchPlaylists(query: String, limit: Int = 18): Result<List<Playlist>> = runCatching {
        if (query.isBlank()) return@runCatching emptyList()
        val res = httpClient.get("https://api.deezer.com/search/playlist") {
            parameter("q", query.trim())
            parameter("limit", limit)
        }
        if (!res.status.isSuccess()) error("Deezer playlist search HTTP ${res.status.value}")
        parsePlaylistList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
    }

    suspend fun getPlaylistTracks(playlistId: String): Result<List<Track>> = runCatching {
        val cleanId = playlistId.removePrefix("dz_pl_")
        val res = httpClient.get("https://api.deezer.com/playlist/$cleanId/tracks") {
            parameter("limit", 50)
        }
        if (!res.status.isSuccess()) error("Deezer playlist tracks HTTP ${res.status.value}")
        parseTrackList(json.parseToJsonElement(res.bodyAsText()).jsonObject)
    }

    suspend fun getNewReleaseTracks(): Result<List<Track>> = runCatching {
        val res = httpClient.get("https://api.deezer.com/chart/0/albums") {
            parameter("limit", 6)
        }
        if (!res.status.isSuccess()) return@runCatching emptyList()
        val albums = json.parseToJsonElement(res.bodyAsText()).jsonObject["data"]?.jsonArray.orEmpty()
            .mapNotNull { it as? JsonObject }
        val tracks = mutableListOf<Track>()
        albums.forEach { album ->
            val albumId = album["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val art = album["cover_xl"]?.jsonPrimitive?.contentOrNull
                ?: album["cover_big"]?.jsonPrimitive?.contentOrNull
            val albumTitle = album["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            runCatching {
                val trRes = httpClient.get("https://api.deezer.com/album/$albumId/tracks") {
                    parameter("limit", 2)
                }
                if (trRes.status.isSuccess()) {
                    val data = json.parseToJsonElement(trRes.bodyAsText()).jsonObject["data"]?.jsonArray.orEmpty()
                    data.mapNotNull { it as? JsonObject }.forEach { obj ->
                        val tid = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                        val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                        val artist = obj["artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val durSec = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
                        tracks.add(
                            Track(
                                id = "dz_$tid",
                                title = title,
                                artist = artist.ifBlank { "Unknown Artist" },
                                album = albumTitle,
                                durationMs = durSec * 1000L,
                                artworkUrl = art,
                                sourceType = SourceType.ONLINE,
                            ),
                        )
                    }
                }
            }
        }
        tracks.distinctBy { it.id }
    }

    suspend fun getRadioQueue(seed: Track): Result<List<Track>> = runCatching {
        val dzId = seed.id.removePrefix("dz_")
            .takeIf { seed.id.startsWith("dz_") && it.all(Char::isDigit) }
            ?: run {
                val res = httpClient.get("https://api.deezer.com/search/track") {
                    parameter("q", "${seed.title} ${seed.artist}".trim())
                    parameter("limit", 1)
                }
                if (!res.status.isSuccess()) return@runCatching emptyList()
                json.parseToJsonElement(res.bodyAsText()).jsonObject["data"]
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: return@runCatching emptyList()
            }

        // Look up the track's artist ID -> fetch artist top tracks + related artists' top tracks
        val trackRes = httpClient.get("https://api.deezer.com/track/$dzId")
        if (!trackRes.status.isSuccess()) return@runCatching emptyList()
        val artistId = json.parseToJsonElement(trackRes.bodyAsText()).jsonObject["artist"]
            ?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
            ?: return@runCatching emptyList()

        val radioTracks = mutableListOf<Track>()
        runCatching {
            val topRes = httpClient.get("https://api.deezer.com/artist/$artistId/top") {
                parameter("limit", 12)
            }
            if (topRes.status.isSuccess()) {
                radioTracks.addAll(parseTrackList(json.parseToJsonElement(topRes.bodyAsText()).jsonObject))
            }
        }
        runCatching {
            val radioRes = httpClient.get("https://api.deezer.com/artist/$artistId/radio") {
                parameter("limit", 18)
            }
            if (radioRes.status.isSuccess()) {
                radioTracks.addAll(parseTrackList(json.parseToJsonElement(radioRes.bodyAsText()).jsonObject))
            }
        }

        radioTracks.filter { it.id != seed.id }.distinctBy { it.id }.take(25)
    }

    private fun parsePlaylistList(root: JsonObject): List<Playlist> {
        val data = root["data"]?.jsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = obj["nb_tracks"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0
            val art = obj["picture_xl"]?.jsonPrimitive?.contentOrNull
                ?: obj["picture_big"]?.jsonPrimitive?.contentOrNull
                ?: obj["picture_medium"]?.jsonPrimitive?.contentOrNull
            val creator = obj["user"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
            Playlist(
                id = "dz_pl_$id",
                title = title,
                description = if (creator.isNotBlank()) "By $creator" else "Deezer Playlist",
                artworkUrl = art,
                trackCount = count,
                isRemote = true,
            )
        }.distinctBy { it.id }
    }

    private fun parseTrackList(root: JsonObject): List<Track> {
        val data = root["data"]?.jsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val artist = obj["artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                .orEmpty().ifBlank { "Unknown Artist" }
            val albumObj = obj["album"]?.jsonObject
            val album = albumObj?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty()
            val md5Image = obj["md5_image"]?.jsonPrimitive?.contentOrNull
                ?: albumObj?.get("md5_image")?.jsonPrimitive?.contentOrNull
            val art = albumObj?.get("cover_xl")?.jsonPrimitive?.contentOrNull
                ?: albumObj?.get("cover_big")?.jsonPrimitive?.contentOrNull
                ?: albumObj?.get("cover_medium")?.jsonPrimitive?.contentOrNull
                ?: albumObj?.get("cover")?.jsonPrimitive?.contentOrNull
                ?: md5Image?.takeIf { it.isNotBlank() }?.let {
                    "https://e-cdns-images.dzcdn.net/images/cover/$it/500x500-000000-80-0-0.jpg"
                }
            val durationSec = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
            Track(
                id = "dz_$id",
                title = title,
                artist = artist,
                album = album,
                durationMs = durationSec * 1000L,
                artworkUrl = art,
                sourceType = SourceType.ONLINE,
            )
        }.distinctBy { it.id }
    }
}
