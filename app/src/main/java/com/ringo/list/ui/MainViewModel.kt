package com.ringo.list.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.MalImport
import com.ringo.list.data.RepoHolder
import com.ringo.list.data.SearchApi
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
                            RepoHolder.repo.updateFetchedMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis)
                        } else {
                            RepoHolder.repo.refreshMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis)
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

    /** Single-entry metadata refresh (Edit screen button). Result message on main thread. */
    fun refreshEntry(entry: EntryItem, onResult: (String) -> Unit) {
        val tmdbKey = state.value.tmdbKey
        val source = sourceFor(entry.type)
        viewModelScope.launch(Dispatchers.IO) {
            val message = when {
                source == SearchSource.SHOWS && tmdbKey.isBlank() ->
                    "Add a TMDB key in Settings to refresh this one"
                else -> {
                    val result = runCatching {
                        SearchApi.search(source, entry.title, tmdbKey)
                            .firstOrNull { titlesMatch(it.title, entry.title) }
                    }.getOrNull()
                    if (result != null) {
                        RepoHolder.repo.refreshMeta(entry.id, result.coverUrl, result.year, result.total, result.synopsis)
                        "Updated from ${source.label}"
                    } else {
                        "No good match found online"
                    }
                }
            }
            withContext(Dispatchers.Main) { onResult(message) }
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
