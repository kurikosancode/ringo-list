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
        if (targets.isEmpty()) {
            onProgress(0, 0, 0)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var matched = 0
            val unmatched = mutableListOf<String>()
            targets.forEachIndexed { index, entry ->
                val source = sourceFor(entry.type)
                val needsKey = source == SearchSource.SHOWS && snapshot.tmdbKey.isBlank()
                if (!needsKey) {
                    val result = runCatching {
                        SearchApi.search(source, entry.title, snapshot.tmdbKey)
                            .firstOrNull { titlesMatch(it.title, entry.title) }
                    }.getOrNull()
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
                } else {
                    unmatched.add(entry.title)
                }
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
            val (candidates, error) = when {
                source == SearchSource.SHOWS && tmdbKey.isBlank() ->
                    emptyList<SearchResult>() to "Add a TMDB key in Settings to look this up"
                else -> runCatching {
                    SearchApi.search(source, entry.title, tmdbKey).take(3) to null
                }.getOrElse { e ->
                    emptyList<SearchResult>() to (e.message ?: "Search failed. Check your connection.")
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

private fun normalizeLoose(title: String): String =
    title.lowercase().filter { it.isLetterOrDigit() }

/** Conservative match for bulk/single lookups: equal, or one title contains the other. */
private fun titlesMatch(resultTitle: String, entryTitle: String): Boolean {
    val a = normalizeLoose(resultTitle)
    val b = normalizeLoose(entryTitle)
    if (a.isEmpty() || b.isEmpty()) return false
    return a == b || (a.length >= 6 && b.contains(a)) || (b.length >= 6 && a.contains(b))
}
