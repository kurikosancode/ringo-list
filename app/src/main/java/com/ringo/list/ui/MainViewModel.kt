package com.ringo.list.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.MalImport
import com.ringo.list.data.PasteImport
import com.ringo.list.data.RepoHolder
import com.ringo.list.data.SearchApi
import com.ringo.list.data.SearchResult
import com.ringo.list.data.SearchSource
import com.ringo.list.data.SortMode
import com.ringo.list.data.TitleMatch
import com.ringo.list.data.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class FetchMode { MISSING_COVERS, REFRESH_ALL }

class MainViewModel : ViewModel() {
    val state: StateFlow<AppState> = RepoHolder.repo.state

    private val _fetchUnmatched = MutableStateFlow<List<String>>(emptyList())
    /** Titles from the last bulk fetch that found no good match. */
    val fetchUnmatched: StateFlow<List<String>> = _fetchUnmatched

    private val _fetchError = MutableStateFlow<String?>(null)
    /** First lookup failure from the last bulk fetch (e.g. source unreachable), if any. */
    val fetchError: StateFlow<String?> = _fetchError

    fun upsert(entry: EntryItem) = RepoHolder.repo.upsert(entry)
    fun add(entry: EntryItem) = RepoHolder.repo.add(entry)
    fun delete(id: String) = RepoHolder.repo.delete(id)
    fun incrementProgress(id: String) = RepoHolder.repo.incrementProgress(id)
    fun setStatus(id: String, status: Status) = RepoHolder.repo.setStatus(id, status)
    fun setFavorite(id: String, favorite: Boolean) = RepoHolder.repo.setFavorite(id, favorite)
    fun setTmdbKey(value: String) = RepoHolder.repo.setTmdbKey(value)
    fun setSortMode(mode: SortMode) = RepoHolder.repo.setSortMode(mode)
    fun setGridView(grid: Boolean) = RepoHolder.repo.setGridView(grid)
    fun recordSearch(query: String) = RepoHolder.repo.recordSearch(query)
    fun clearAll() = RepoHolder.repo.clearAll()
    fun exportJson(): String = RepoHolder.repo.exportJson()
    fun importJson(raw: String): Boolean = RepoHolder.repo.importJson(raw)
    fun bulkFavoriteStars(): Int = RepoHolder.repo.bulkFavoriteStars()
    fun mergeEntries(idA: String, idB: String) = RepoHolder.repo.mergeEntries(idA, idB)
    fun restoreEntries(snapshots: List<EntryItem>) = RepoHolder.repo.restoreEntries(snapshots)
    fun startRewatch(id: String) = RepoHolder.repo.startRewatch(id)
    fun markExported() = RepoHolder.repo.markExported()

    /** Applies a user-chosen search result to an entry (cover picker in Edit). */
    fun applyMeta(entry: EntryItem, result: SearchResult) =
        RepoHolder.repo.refreshMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis, result.genres)

    fun completeEntry(id: String) = RepoHolder.repo.completeEntry(id)

    private fun sourceFor(type: EntryType): SearchSource = when (type) {
        EntryType.ANIME -> SearchSource.ANIME
        EntryType.TV, EntryType.MOVIE -> SearchSource.SHOWS
        else -> SearchSource.MANGA
    }

    /**
     * Bulk lookup for every target entry, sequential with a delay to respect
     * Jikan/MangaDex rate limits. Keeps going if the user leaves the screen.
     * [onProgress] (done, total, matched) is always called back on the main thread.
     */
    fun fetchEntries(mode: FetchMode, onProgress: (done: Int, total: Int, matched: Int) -> Unit) {
        val snapshot = state.value
        val targets = if (mode == FetchMode.MISSING_COVERS) {
            snapshot.entries.filter { it.coverUrl.isNullOrBlank() }
        } else {
            snapshot.entries
        }
        _fetchUnmatched.value = emptyList()
        _fetchError.value = null
        if (targets.isEmpty()) {
            onProgress(0, 0, 0)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var matched = 0
            val unmatched = mutableListOf<String>()
            // Jikan is unreachable from some networks (connect/timeout): trip to
            // AniList immediately on a connect/timeout failure, remember it across
            // runs, and probe Jikan once per run in case the network has changed.
            var jikanBroken = snapshot.jikanUnreachable
            var jikanProbePending = jikanBroken
            var consecutiveJikanFailures = 0
            fun tripJikan() {
                if (!jikanBroken) {
                    jikanBroken = true
                    RepoHolder.repo.setJikanUnreachable(true)
                }
                _fetchError.value = "Jikan unreachable from this network — using AniList instead"
            }
            targets.forEachIndexed { index, entry ->
                val source = sourceFor(entry.type)
                // SHOWS without a TMDB key still attempts via TVMaze/AniList fallbacks in SearchApi.
                    var primaryOk = true
                    var connectFailure = false
                    val tryJikan = source != SearchSource.ANIME || !jikanBroken || jikanProbePending
                    if (source == SearchSource.ANIME && jikanProbePending) jikanProbePending = false
                    val primaryResults = if (!tryJikan) {
                        emptyList()
                    } else {
                        try {
                            SearchApi.search(source, entry.title, snapshot.tmdbKey)
                        } catch (e: Exception) {
                            primaryOk = false
                            val msg = e.message ?: "request failed"
                            val lower = msg.lowercase()
                            connectFailure = lower.contains("connect") || lower.contains("timeout") ||
                                lower.contains("unknownhost") || lower.contains("unreachable")
                            if (_fetchError.value == null) {
                                _fetchError.value = "${source.label}: $msg"
                            }
                            emptyList()
                        }
                    }
                    if (source == SearchSource.ANIME && tryJikan) {
                        if (primaryOk) {
                            consecutiveJikanFailures = 0
                            if (jikanBroken) {
                                jikanBroken = false
                                RepoHolder.repo.setJikanUnreachable(false)
                                _fetchError.value = null
                            }
                        } else if (connectFailure) {
                            tripJikan()
                        } else if (++consecutiveJikanFailures >= 3) {
                            tripJikan()
                        }
                    }
                    var result = TitleMatch.best(primaryResults, entry.title)
                    if (result == null && source == SearchSource.ANIME) {
                        val aniResults = try {
                            SearchApi.searchAniList(entry.title)
                        } catch (e: Exception) {
                            if ((e.message ?: "").contains("429")) {
                                // AniList rate limit (shared IPs): one retry after a pause.
                                delay(3000)
                                runCatching { SearchApi.searchAniList(entry.title) }.getOrDefault(emptyList())
                            } else {
                                if (_fetchError.value == null) {
                                    _fetchError.value = "AniList: ${e.message ?: "request failed"}"
                                }
                                emptyList()
                            }
                        }
                        result = TitleMatch.best(aniResults, entry.title)
                        if (result == null) {
                            // No anime adaptation (e.g. Fire Punch): borrow the manga cover.
                            val mdResults = runCatching {
                                SearchApi.search(SearchSource.MANGA, entry.title, snapshot.tmdbKey)
                            }.getOrDefault(emptyList())
                            result = TitleMatch.best(mdResults, entry.title)
                        }
                    } else if (result == null && source == SearchSource.MANGA) {
                        val aniResults = runCatching {
                            SearchApi.searchAniList(entry.title, "MANGA")
                        }.getOrDefault(emptyList())
                        result = TitleMatch.best(aniResults, entry.title)
                    }
                    if (result != null && result.source == "tmdb" && result.type == EntryType.TV && result.total == 0) {
                        val matchedResult = result
                        val count = runCatching {
                            SearchApi.tmdbEpisodeCount(matchedResult.externalId, snapshot.tmdbKey)
                        }.getOrNull()
                        if (count != null && count > 0) result = matchedResult.copy(total = count)
                    }
                    if (result != null && result.source == "tvmaze" && result.type == EntryType.TV && result.total == 0) {
                        val matchedResult = result
                        val count = runCatching {
                            SearchApi.tvmazeEpisodeCount(matchedResult.externalId)
                        }.getOrNull()
                        if (count != null && count > 0) result = matchedResult.copy(total = count)
                    }
                    if (result != null) {
                        if (mode == FetchMode.MISSING_COVERS) {
                            RepoHolder.repo.updateFetchedMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis, result.genres)
                        } else {
                            RepoHolder.repo.refreshMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis, result.genres)
                        }
                        matched++
                    } else {
                        unmatched.add(entry.title)
                    }
                    delay(SOURCE_DELAY_MS)
                _fetchUnmatched.value = unmatched.toList()
                withContext(Dispatchers.Main) { onProgress(index + 1, targets.size, matched) }
            }
        }
    }

    /**
     * Top search candidates for an entry (cover picker in Edit).
     * Callback (candidates, errorMessage) on the main thread; errorMessage null on success.
     */
    fun searchCandidates(entry: EntryItem, onResult: (List<SearchResult>, String?) -> Unit) {
        val tmdbKey = state.value.tmdbKey
        val source = sourceFor(entry.type)
        viewModelScope.launch(Dispatchers.IO) {
            var candidates: List<SearchResult> = emptyList()
            var error: String? = null
            run {
                try {
                    candidates = SearchApi.search(source, entry.title, tmdbKey).take(3)
                } catch (e: Exception) {
                    error = e.message ?: "Search failed. Check your connection."
                }
                if (candidates.isEmpty() && source == SearchSource.ANIME) {
                    val ani = runCatching { SearchApi.searchAniList(entry.title).take(3) }
                        .getOrDefault(emptyList())
                    if (ani.isNotEmpty()) {
                        candidates = ani
                        error = null
                    }
                }
            }
            withContext(Dispatchers.Main) { onResult(candidates, error) }
        }
    }

    /** Imports a pasted plain-text title list. Callback (added, skippedDuplicates) on main. */
    fun pasteImport(raw: String, defaultType: EntryType, onResult: (added: Int, skipped: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = runCatching { PasteImport.parse(raw, defaultType) }.getOrDefault(emptyList())
            val (added, skipped) = if (parsed.isEmpty()) 0 to 0 else RepoHolder.repo.addImportedMal(parsed)
            withContext(Dispatchers.Main) { onResult(added, skipped) }
        }
    }

    /** Imports a MyAnimeList XML/CSV export. Callback (added, skippedDuplicates) on main thread. */
    fun importMal(raw: String, onResult: (added: Int, skipped: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = runCatching { MalImport.parse(raw) }.getOrDefault(emptyList())
            val (added, skipped) = if (parsed.isEmpty()) 0 to 0 else RepoHolder.repo.addImportedMal(parsed)
            withContext(Dispatchers.Main) { onResult(added, skipped) }
        }
    }

    private companion object {
        const val SOURCE_DELAY_MS = 400L
    }
}


