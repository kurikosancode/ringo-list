package com.ringo.list.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.RepoHolder
import com.ringo.list.data.SearchApi
import com.ringo.list.data.SearchSource
import com.ringo.list.data.SortMode
import com.ringo.list.data.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel : ViewModel() {
    val state: StateFlow<AppState> = RepoHolder.repo.state

    fun upsert(entry: EntryItem) = RepoHolder.repo.upsert(entry)
    fun add(entry: EntryItem) = RepoHolder.repo.add(entry)
    fun delete(id: String) = RepoHolder.repo.delete(id)
    fun incrementProgress(id: String) = RepoHolder.repo.incrementProgress(id)
    fun setStatus(id: String, status: Status) = RepoHolder.repo.setStatus(id, status)
    fun setTmdbKey(value: String) = RepoHolder.repo.setTmdbKey(value)
    fun setSortMode(mode: SortMode) = RepoHolder.repo.setSortMode(mode)
    fun clearAll() = RepoHolder.repo.clearAll()
    fun exportJson(): String = RepoHolder.repo.exportJson()
    fun importJson(raw: String): Boolean = RepoHolder.repo.importJson(raw)
    fun bulkFavoriteStars(): Int = RepoHolder.repo.bulkFavoriteStars()
    fun mergeEntries(idA: String, idB: String) = RepoHolder.repo.mergeEntries(idA, idB)

    /**
     * Looks up a cover (and missing year/total/synopsis) for every entry that has
     * no cover yet. Sequential with a delay to respect Jikan/MangaDex rate limits.
     * Runs in viewModelScope, so it keeps going if the user leaves Settings.
     * [onProgress] is called with (done, total, matched) including a final call.
     */
    fun fetchMissingCovers(onProgress: (done: Int, total: Int, matched: Int) -> Unit) {
        val snapshot = state.value
        val missing = snapshot.entries.filter { it.coverUrl.isNullOrBlank() }
        if (missing.isEmpty()) {
            onProgress(0, 0, 0)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var matched = 0
            missing.forEachIndexed { index, entry ->
                val source = when (entry.type) {
                    EntryType.ANIME -> SearchSource.ANIME
                    EntryType.TV, EntryType.MOVIE -> SearchSource.SHOWS
                    else -> SearchSource.MANGA
                }
                if (!(source == SearchSource.SHOWS && snapshot.tmdbKey.isBlank())) {
                    val result = runCatching {
                        SearchApi.search(source, entry.title, snapshot.tmdbKey)
                            .firstOrNull { titlesMatch(it.title, entry.title) }
                    }.getOrNull()
                    if (result != null) {
                        RepoHolder.repo.updateFetchedMeta(
                            id = entry.id,
                            coverUrl = result.coverUrl,
                            year = result.year,
                            total = result.total,
                            synopsis = result.synopsis
                        )
                        matched++
                    }
                }
                onProgress(index + 1, missing.size, matched)
                delay(SOURCE_DELAY_MS)
            }
        }
    }

    private companion object {
        const val SOURCE_DELAY_MS = 400L
    }
}

private fun normalizeLoose(title: String): String =
    title.lowercase().filter { it.isLetterOrDigit() }

/** Conservative match for bulk cover fetch: equal, or one title contains the other. */
private fun titlesMatch(resultTitle: String, entryTitle: String): Boolean {
    val a = normalizeLoose(resultTitle)
    val b = normalizeLoose(entryTitle)
    if (a.isEmpty() || b.isEmpty()) return false
    return a == b || (a.length >= 6 && b.contains(a)) || (b.length >= 6 && a.contains(b))
}
