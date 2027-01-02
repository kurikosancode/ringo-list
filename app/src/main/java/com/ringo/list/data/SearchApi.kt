package com.ringo.list.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class SearchSource(val label: String) {
    ANIME("Anime"),
    MANGA("Manga / Manhwa"),
    SHOWS("TV / Movies")
}

// TMDB movie+TV genre ids merged (stable public ids).
private val TMDB_GENRES = mapOf(
    28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
    80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
    14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
    9648 to "Mystery", 10749 to "Romance", 878 to "Science Fiction",
    10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western",
    10759 to "Action & Adventure", 10762 to "Kids", 10763 to "News",
    10764 to "Reality", 10765 to "Sci-Fi & Fantasy", 10766 to "Soap",
    10767 to "Talk", 10768 to "War & Politics"
)

data class SearchResult(
    val title: String,
    val type: EntryType,
    val year: Int? = null,
    val coverUrl: String? = null,
    val synopsis: String = "",
    val total: Int = 0,
    val genres: List<String> = emptyList(),
    val altTitle: String = "",
    val source: String = "",
    val externalId: String = ""
) {
    fun toEntry(): EntryItem = EntryItem(
        title = title,
        type = type,
        status = Status.WANT,
        year = year,
        coverUrl = coverUrl,
        synopsis = synopsis,
        total = total,
        genres = genres,
        source = source,
        externalId = externalId
    )
}

/** Token-similarity matcher used by bulk cover fetch: paraphrased/shortened titles still match. */
object TitleMatch {
    private val stopwords = setOf("the", "and", "of", "has", "with", "from", "that", "this")

    fun tokens(title: String): Set<String> =
        title.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length > 2 && it !in stopwords }
            .toSet()

    fun normalized(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

    /** Dice coefficient over token sets (1f = identical token sets). */
    fun score(entryTitle: String, candidate: SearchResult): Float {
        if (normalized(entryTitle).isNotEmpty() &&
            (normalized(entryTitle) == normalized(candidate.title) ||
                (candidate.altTitle.isNotBlank() && normalized(entryTitle) == normalized(candidate.altTitle)))
        ) return 1f
        val entryTokens = tokens(entryTitle)
        if (entryTokens.isEmpty()) return 0f
        fun scoreOther(other: String): Float {
            val otherTokens = tokens(other)
            if (otherTokens.isEmpty()) return 0f
            // Single-token titles are too easy to false-match ("Horizon" vs "Log Horizon"):
            // for those, only the exact normalized equality above counts.
            if (entryTokens.size == 1 || otherTokens.size == 1) return 0f
            val shared = entryTokens.intersect(otherTokens).size
            val dice = 2f * shared / (entryTokens.size + otherTokens.size)
            // Abbreviated entry titles ("Chillin' in My 30s" for "...after Getting Fired
            // from the Demon King's Army") score low on Dice because the real title is
            // long, even though every entry word is present. Containment rescues those.
            val containment = shared.toFloat() / minOf(entryTokens.size, otherTokens.size)
            var best = maxOf(dice, containment * 0.85f)
            val normalizedEntry = normalized(entryTitle)
            if (normalizedEntry.length >= 10 && normalized(other).contains(normalizedEntry)) {
                best = maxOf(best, 0.8f)
            }
            return best
        }
        return maxOf(
            scoreOther(candidate.title),
            if (candidate.altTitle.isNotBlank()) scoreOther(candidate.altTitle) else 0f
        )
    }

    /** Best-scoring candidate at or above [threshold], or null. */
    fun best(results: List<SearchResult>, entryTitle: String, threshold: Float = 0.55f): SearchResult? =
        results.maxByOrNull { score(entryTitle, it) }?.takeIf { score(entryTitle, it) >= threshold }
}

object SearchApi {
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun get(url: String, bearer: String? = null): JsonElement = runBlockingIO {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "RingoList/1.0 (Android)")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.readBytes()?.toString(StandardCharsets.UTF_8).orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code${if (body.isNotBlank()) ": ${body.take(160)}" else ""}")
            json.parseToJsonElement(body)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun <T> runBlockingIO(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun enc(q: String): String = URLEncoder.encode(q, StandardCharsets.UTF_8.name())

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.obj(key: String): JsonObject? = (this[key] as? JsonObject)

    private fun JsonObject.arr(key: String): JsonArray? = (this[key] as? JsonArray)

    /** First non-blank value of a locale map like {"en": "...", "ja-ro": "..."}. */
    private fun localeText(el: JsonElement?, vararg preferred: String): String {
        val obj = el as? JsonObject ?: return ""
        for (p in preferred) {
            (obj[p] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
        }
        for ((_, v) in obj) {
            (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    private fun yearOf(date: String?): Int? =
        date?.takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()

    suspend fun search(source: SearchSource, query: String, tmdbKey: String): List<SearchResult> {
        val q = query.trim()
        require(q.isNotBlank()) { "Type something to search" }
        return when (source) {
            SearchSource.ANIME -> searchJikan(q)
            SearchSource.MANGA -> searchMangaDex(q)
            SearchSource.SHOWS -> {
                val primary = if (tmdbKey.isNotBlank()) {
                    runCatching { searchTmdb(q, tmdbKey.trim()) }.getOrDefault(emptyList())
                } else emptyList()
                if (primary.isNotEmpty()) {
                    primary
                } else {
                    // No TMDB key (or it failed): TVMaze for series + AniList for animated titles.
                    val tvResults = runCatching { searchTvMaze(q) }.getOrDefault(emptyList())
                    val aniResults = runCatching { searchAniList(q) }.getOrDefault(emptyList())
                    (tvResults + aniResults).distinctBy { it.title.lowercase() }
                }
            }
        }
    }

    private suspend fun postJson(url: String, body: String): JsonElement = runBlockingIO {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "RingoList/1.0 (Android)")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.readBytes()?.toString(StandardCharsets.UTF_8).orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code${if (text.isNotBlank()) ": ${text.take(160)}" else ""}")
            json.parseToJsonElement(text)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * AniList search — used as a fallback when Jikan is unreachable or finds no
     * good match. Free, no key. Returns the same SearchResult shape.
     */
    suspend fun searchAniList(q: String, mediaType: String = "ANIME"): List<SearchResult> {
        val escapedSearch = "\"" + q.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val gql = "query (\$search: String) { Page(perPage: 10) { media(search: \$search, type: $mediaType, sort: SEARCH_MATCH) { id title { english romaji } coverImage { extraLarge large } episodes seasonYear format genres description } } }"
        val body = "{\"query\": \"$gql\", \"variables\": {\"search\": $escapedSearch}}"
        val root = postJson("https://graphql.anilist.co", body)
        val media = root.jsonObject.obj("data")?.obj("Page")?.arr("media") ?: return emptyList()
        return media.mapNotNull { el ->
            val node = el.jsonObject
            val titleObj = node.obj("title")
            val english = titleObj?.str("english")
            val romaji = titleObj?.str("romaji")
            val title = english ?: romaji ?: return@mapNotNull null
            val description = node.str("description").orEmpty()
                .replace(Regex("<[^>]+>"), " ")
                .replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace(Regex("\\s+"), " ").trim()
            SearchResult(
                title = title,
                type = if (node.str("format") == "MOVIE") EntryType.MOVIE else EntryType.ANIME,
                year = node.int("seasonYear"),
                coverUrl = node.obj("coverImage")?.str("extraLarge") ?: node.obj("coverImage")?.str("large"),
                synopsis = description,
                total = node.int("episodes") ?: 0,
                genres = node.arr("genres").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                altTitle = if (english != null && romaji != null && romaji != english) romaji else "",
                source = "anilist",
                externalId = node.int("id")?.toString().orEmpty()
            )
        }
    }

    // Jikan (MyAnimeList) — no key required.
    private suspend fun searchJikan(q: String): List<SearchResult> {
        val root = get("https://api.jikan.moe/v4/anime?q=${enc(q)}&limit=20&page=1")
        val data = root.jsonObject.arr("data") ?: return emptyList()
        return data.mapNotNull { el ->
            val item = el.jsonObject
            val english = item.str("title_english")
            val romaji = item.str("title")
            val title = english ?: romaji ?: return@mapNotNull null
            val altTitle = (listOfNotNull(romaji) +
                item.arr("titles").orEmpty().mapNotNull { it.jsonObject.str("title") })
                .filter { it != title }.distinct().joinToString(" ")
            val images = item.obj("images")?.obj("jpg")
            val cover = images?.str("large_image_url") ?: images?.str("image_url")
            val typeName = item.str("type")?.uppercase().orEmpty()
            SearchResult(
                title = title,
                type = if (typeName == "MOVIE") EntryType.MOVIE else EntryType.ANIME,
                year = yearOf(item.obj("aired")?.str("from")),
                coverUrl = cover,
                synopsis = item.str("synopsis").orEmpty(),
                total = item.int("episodes") ?: 0,
                genres = item.arr("genres")?.mapNotNull { it.jsonObject.str("name") }.orEmpty(),
                altTitle = altTitle,
                source = "jikan",
                externalId = item.int("mal_id")?.toString().orEmpty()
            )
        }
    }

    // MangaDex — no key required.
    private suspend fun searchMangaDex(q: String): List<SearchResult> {
        val root = get(
            "https://api.mangadex.org/manga?title=${enc(q)}&limit=20" +
                "&includes[]=cover_art&contentRating[]=safe&contentRating[]=suggestive&order[relevance]=desc"
        )
        val data = root.jsonObject.arr("data") ?: return emptyList()
        return data.mapNotNull { el ->
            val item = el.jsonObject
            val attrs = item.obj("attributes") ?: return@mapNotNull null
            // English title often lives only in altTitles (e.g. "Absolute Reign" is
            // altTitle of Jeoldae Gunrim) — use it, and keep every other title as altTitle.
            val titleValues = (attrs["title"] as? JsonObject)?.values
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val altValues = attrs.arr("altTitles").orEmpty().flatMap { altEl ->
                altEl.jsonObject.values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            }
            val altEn = attrs.arr("altTitles")?.firstNotNullOfOrNull { altEl ->
                localeText(altEl.jsonObject, "en").takeIf { it.isNotBlank() }
            }
            val title = localeText(attrs["title"], "en").ifBlank { altEn.orEmpty() }
                .ifBlank { titleValues.firstOrNull().orEmpty() }
                .takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val altTitle = (titleValues + altValues).filter { it != title }.distinct().joinToString(" ")
            val mangaId = item.str("id").orEmpty()
            var cover: String? = null
            item.arr("relationships")?.forEach { rel ->
                val r = rel.jsonObject
                if (r.str("type") == "cover_art") {
                    val fileName = r.obj("attributes")?.str("fileName")
                    if (fileName != null && mangaId.isNotBlank()) {
                        // No .512 suffix: full-size cover (hero needs the resolution; disk cache handles bandwidth).
                        cover = "https://uploads.mangadex.org/covers/$mangaId/$fileName"
                    }
                }
            }
            val type = when (attrs.str("originalLanguage")) {
                "ko" -> EntryType.MANHWA
                "zh" -> EntryType.MANHUA
                "ja" -> EntryType.MANGA
                else -> EntryType.COMIC
            }
            val genreNames = attrs.arr("tags").orEmpty().mapNotNull { tagEl ->
                val tagAttrs = tagEl.jsonObject.obj("attributes")
                if (tagAttrs?.str("group") == "genre") {
                    localeText(tagAttrs["name"], "en").takeIf { it.isNotBlank() }
                } else null
            }
            SearchResult(
                title = title,
                type = type,
                year = attrs.int("year"),
                coverUrl = cover,
                synopsis = localeText(attrs["description"], "en"),
                total = 0,
                genres = genreNames,
                altTitle = altTitle,
                source = "mangadex",
                externalId = mangaId
            )
        }
    }

    // TMDB multi-search — needs a free API key (Settings). TV episode totals aren't in
    // multi-search results, so those are left for the user to fill in when editing.
    private suspend fun searchTmdb(q: String, apiKey: String): List<SearchResult> {
        val key = apiKey.trim()
        val isBearer = key.startsWith("eyJ") // v4 Read Access Token vs v3 API key
        val url = if (isBearer) {
            "https://api.themoviedb.org/3/search/multi?query=${enc(q)}&include_adult=false&page=1"
        } else {
            "https://api.themoviedb.org/3/search/multi?api_key=${enc(key)}&query=${enc(q)}&include_adult=false&page=1"
        }
        val root = get(url, bearer = if (isBearer) key else null)
        val results = root.jsonObject.arr("results") ?: return emptyList()
        return results.mapNotNull { el ->
            val item = el.jsonObject
            when (item.str("media_type")) {
                "tv", "movie" -> Unit
                else -> return@mapNotNull null
            }
            val isMovie = item.str("media_type") == "movie"
            val title = (if (isMovie) item.str("title") else item.str("name"))
                ?: item.str("title") ?: item.str("name") ?: return@mapNotNull null
            val poster = item.str("poster_path")
            SearchResult(
                title = title,
                type = if (isMovie) EntryType.MOVIE else EntryType.TV,
                year = yearOf(item.str("first_air_date") ?: item.str("release_date")),
                coverUrl = poster?.let { "https://image.tmdb.org/t/p/w780$it" },
                synopsis = item.str("overview").orEmpty(),
                total = if (isMovie) 1 else 0,
                genres = item.arr("genre_ids").orEmpty().mapNotNull { gidEl ->
                    (gidEl as? JsonPrimitive)?.intOrNull?.let { TMDB_GENRES[it] }
                },
                altTitle = (item.str("original_name") ?: item.str("original_title"))
                    ?.takeIf { it != title && it.isNotBlank() }.orEmpty(),
                source = "tmdb",
                externalId = item.int("id")?.toString().orEmpty()
            )
        }
    }

    /** TMDB TV episode count (not included in multi-search results). Null on any failure. */
    suspend fun tmdbEpisodeCount(id: String, apiKey: String): Int? = try {
        val key = apiKey.trim()
        val isBearer = key.startsWith("eyJ")
        val url = if (isBearer) {
            "https://api.themoviedb.org/3/tv/${enc(id)}"
        } else {
            "https://api.themoviedb.org/3/tv/${enc(id)}?api_key=${enc(key)}"
        }
        val root = get(url, bearer = if (isBearer) key else null)
        root.jsonObject.int("number_of_episodes")
    } catch (_: Exception) {
        null
    }

    // TVMaze — free, no key. Series catalogue used as TMDB fallback.
    private suspend fun searchTvMaze(q: String): List<SearchResult> {
        val root = get("https://api.tvmaze.com/search/shows?q=${enc(q)}")
        val arr = root as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val show = el.jsonObject.obj("show") ?: return@mapNotNull null
            val title = show.str("name") ?: return@mapNotNull null
            val summary = show.str("summary").orEmpty()
                .replace(Regex("<[^>]+>"), " ")
                .replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace(Regex("\\s+"), " ").trim()
            SearchResult(
                title = title,
                type = EntryType.TV,
                year = yearOf(show.str("premiered")),
                coverUrl = show.obj("image")?.str("original") ?: show.obj("image")?.str("medium"),
                synopsis = summary,
                total = 0,
                genres = show.arr("genres").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                altTitle = show.str("originalTitle")?.takeIf { it != title }.orEmpty(),
                source = "tvmaze",
                externalId = show.int("id")?.toString().orEmpty()
            )
        }
    }

    /** TVMaze episode count for a show (length of its episode list). Null on any failure. */
    suspend fun tvmazeEpisodeCount(id: String): Int? = try {
        val root = get("https://api.tvmaze.com/shows/${enc(id)}/episodes")
        (root as? JsonArray)?.size
    } catch (_: Exception) {
        null
    }

    /** Downloads a cover image. Returns null on any failure — UI shows a placeholder. */
    suspend fun fetchCover(url: String): ByteArray? = try {
        withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "RingoList/1.0 (Android)")
            }
            try {
                if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
            } finally {
                conn.disconnect()
            }
        }
    } catch (_: Exception) {
        null
    }
}
