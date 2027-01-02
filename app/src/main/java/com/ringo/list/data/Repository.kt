package com.ringo.list.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicReference

private val Context.dataStore by preferencesDataStore(name = "ringo_list")

/** Bump whenever assets/seed_entries.json changes structurally (renames, favorites, ...). */
private const val SEED_VERSION = "4"

private fun normalizeTitle(title: String): String =
    title.lowercase().filter { it.isLetterOrDigit() }

/**
 * Title canonicalisations applied to existing lists on seed upgrade (v4).
 * Keep in sync with the rename map used to regenerate seed_entries.json.
 * Applied in place so covers/genres/progress fetched since seeding are preserved.
 */
private val SEED_RENAMES = mapOf(
    "reincarnatedslime" to "That Time I Got Reincarnated as a Slime",
    "kaguyasama" to "Kaguya-sama: Love Is War",
    "cautioushero" to "Cautious Hero: The Hero Is Overpowered but Overly Cautious",
    "bofuri" to "BOFURI: I Don't Want to Get Hurt, so I'll Max Out My Defense",
    "misfit" to "The Misfit of Demon King Academy",
    "highschoolprodigies" to "High School Prodigies Have It Easy Even in Another World!",
    "theapochetarydiaries" to "The Apothecary Diaries",
    "steinsgate" to "Steins;Gate",
    "edenszero" to "Edens Zero",
    "thenewgate" to "The New Gate",
    "7thprince" to "I Was Reincarnated as the 7th Prince so I Can Take My Time Perfecting My Magical Ability",
    "myheroacademia" to "My Hero Academia",
    "vinlandsaga" to "Vinland Saga",
    "madeinabyss" to "Made in Abyss",
    "mylittlemonster" to "My Little Monster",
    "risingofshieldhero" to "The Rising of the Shield Hero",
    "almachan" to "Alma Wants to Be a Family",
    "haganai" to "Haganai: I Don't Have Many Friends",
    "kamikatsu" to "Kamikatsu: Working for God in a Godless World",
    "maoyu" to "Maoyu: Archenemy & Hero",
    "osamake" to "Osamake: Romcom Where the Childhood Friend Won't Lose",
    "saekano" to "Saekano: How to Raise a Boring Girlfriend",
    "chillininmy30s" to "Chillin' in My 30s after Getting Fired from the Demon King's Army",
    "drugstoreinanotherworld" to "Drug Store in Another World: The Slow Life of a Cheating Pharmacist"
)

object RepoHolder {
    lateinit var repo: EntryRepository
}

/** Local storage: whole state as JSON in DataStore Preferences (same pattern as ASA). */
class EntryRepository(context: Context) {
    private val appContext = context.applicationContext
    private val key = stringPreferencesKey("state")
    private val seedVersionKey = stringPreferencesKey("seed_version")
    private val oldSeededV1Key = booleanPreferencesKey("seeded_v1")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Latest locally-written state whose DataStore emission hasn't been collected yet. */
    private val pendingLocal = AtomicReference<AppState?>(null)

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    init {
        scope.launch {
            appContext.dataStore.data.collect { prefs ->
                val raw = prefs[key] ?: return@collect
                val decoded = runCatching { json.decodeFromString(AppState.serializer(), raw) }
                    .getOrNull() ?: return@collect
                val pending = pendingLocal.get()
                if (pending != null && decoded != pending) return@collect
                if (decoded == pending) pendingLocal.set(null)
                _state.value = decoded
            }
        }
        scope.launch {
            appContext.dataStore.edit { prefs ->
                if (prefs[key] == null) {
                    prefs[key] = json.encodeToString(AppState.serializer(), AppState())
                }
            }
        }
        scope.launch { seedIfNeeded() }
    }

    /**
     * Seed handling on version advance:
     * - Empty list (fresh install): install the bundled seed (assets/seed_entries.json).
     * - Existing list: apply title renames in place (preserving covers/genres/progress
     *   fetched or edited since seeding — replacing entries would wipe that data) and
     *   merge any Want duplicates created by renames in favour of Watched.
     * Clearing the list does not re-seed: the version stays recorded.
     */
    private suspend fun seedIfNeeded() {
        val prefs = appContext.dataStore.data.first()
        if (prefs[seedVersionKey] == SEED_VERSION) return
        val seed = runCatching {
            val raw = appContext.assets.open("seed_entries.json").use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            json.decodeFromString<List<EntryItem>>(raw)
        }.getOrNull() ?: return
        if (seed.isEmpty()) return
        // Base off the persisted state, not _state, which may not have loaded yet.
        val base = prefs[key]?.let { raw ->
            runCatching { json.decodeFromString(AppState.serializer(), raw) }.getOrNull()
        } ?: _state.value
        val previouslySeeded = prefs[seedVersionKey] != null || prefs[oldSeededV1Key] == true
        val migrated = when {
            base.entries.isEmpty() && !previouslySeeded -> seed
            base.entries.isEmpty() -> emptyList()
            else -> migrateRenames(base.entries)
        }
        val next = base.copy(entries = migrated)
        pendingLocal.set(next)
        _state.value = next
        appContext.dataStore.edit { editPrefs ->
            editPrefs[key] = json.encodeToString(AppState.serializer(), next)
            editPrefs[seedVersionKey] = SEED_VERSION
        }
    }

    private fun migrateRenames(entries: List<EntryItem>): List<EntryItem> {
        val renamed = entries.map { e ->
            val canonical = SEED_RENAMES[normalizeTitle(e.title)]
            if (canonical != null && canonical != e.title) e.copy(title = canonical) else e
        }
        val watchedKeys = renamed
            .filter { it.status == Status.DONE || it.status == Status.DROPPED }
            .map { it.type to normalizeTitle(it.title) }
            .toSet()
        val seen = mutableSetOf<Pair<EntryType, String>>()
        return renamed.filter { e ->
            val k = e.type to normalizeTitle(e.title)
            if (e.status == Status.WANT && k in watchedKeys) false else seen.add(k)
        }
    }

    fun update(transform: (AppState) -> AppState) {
        val next = transform(_state.value)
        pendingLocal.set(next)
        _state.value = next
        val encoded = json.encodeToString(AppState.serializer(), next)
        scope.launch {
            appContext.dataStore.edit { it[key] = encoded }
        }
    }

    // ---- entries ----
    fun upsert(entry: EntryItem) = update { s ->
        val now = System.currentTimeMillis()
        val toSave = entry.copy(updatedAt = now, createdAt = if (entry.id.isBlank()) now else entry.createdAt)
        s.copy(
            entries = if (s.entries.any { it.id == toSave.id }) {
                s.entries.map { if (it.id == toSave.id) toSave else it }
            } else {
                listOf(toSave) + s.entries
            }
        )
    }

    fun add(entry: EntryItem) = upsert(entry)

    fun delete(id: String) = update { s -> s.copy(entries = s.entries.filterNot { it.id == id }) }

    /** Quick +1 from the home list. Reaching the total marks the entry Done. */
    fun incrementProgress(id: String) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(entries = s.entries.map { e ->
            if (e.id != id) e else {
                val next = (e.progress + 1).coerceAtLeast(0)
                val done = e.total > 0 && next >= e.total
                e.copy(
                    progress = next,
                    status = if (done) Status.DONE else e.status,
                    finishedAt = if (done && e.finishedAt == null) now else e.finishedAt,
                    startedAt = e.startedAt ?: now,
                    updatedAt = now
                )
            }
        })
    }

    fun setStatus(id: String, status: Status) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(entries = s.entries.map {
            if (it.id == id) it.copy(
                status = status,
                // Done means finished: complete the progress when the total is known.
                progress = if (status == Status.DONE && it.total > 0) it.total else it.progress,
                finishedAt = if (status == Status.DONE) it.finishedAt ?: now else null,
                startedAt = if (status == Status.WATCHING && it.startedAt == null) now else it.startedAt,
                updatedAt = now
            ) else it
        })
    }

    /** Bulk-cover fetch: fill cover/meta without bumping updatedAt (keeps list order). */
    fun updateFetchedMeta(id: String, coverUrl: String?, year: Int?, total: Int, synopsis: String, genres: List<String> = emptyList()) =
        update { s ->
            s.copy(entries = s.entries.map { e ->
                if (e.id != id) e else {
                    val effectiveTotal = if (e.total > 0) e.total else total
                    e.copy(
                        coverUrl = e.coverUrl ?: coverUrl,
                        year = e.year ?: year,
                        total = effectiveTotal,
                        progress = completedProgress(e, effectiveTotal),
                        synopsis = if (e.synopsis.isBlank()) synopsis else e.synopsis,
                        genres = if (e.genres.isEmpty()) genres else e.genres
                    )
                }
            })
        }

    /** Sets [stars] on every recommended title that has no rating yet. Returns how many changed. */
    fun bulkFavoriteStars(stars: Int = 4): Int {
        val changed = _state.value.entries.count { it.favorite && it.rating == 0 }
        if (changed == 0) return 0
        update { s ->
            s.copy(entries = s.entries.map { e ->
                if (e.favorite && e.rating == 0) e.copy(rating = stars) else e
            })
        }
        return changed
    }

    /** Merges two entries (duplicate finder): winner by status/favourite/progress, fields combined. */
    fun mergeEntries(idA: String, idB: String) = update { s ->
        val a = s.entries.firstOrNull { it.id == idA } ?: return@update s
        val b = s.entries.firstOrNull { it.id == idB } ?: return@update s
        fun score(e: EntryItem): Int =
            (when (e.status) {
                Status.DONE -> 30
                Status.WATCHING -> 20
                Status.WANT -> 10
                Status.DROPPED -> 0
            }) + (if (e.favorite) 5 else 0) + e.rating + (if (e.progress > 0) 2 else 0)
        val winner = if (score(b) > score(a)) b else a
        val loser = if (winner.id == a.id) b else a
        val merged = winner.copy(
            coverUrl = winner.coverUrl ?: loser.coverUrl,
            year = winner.year ?: loser.year,
            synopsis = winner.synopsis.ifBlank { loser.synopsis },
            progress = maxOf(winner.progress, loser.progress),
            total = maxOf(winner.total, loser.total),
            rating = maxOf(winner.rating, loser.rating),
            favorite = winner.favorite || loser.favorite,
            genres = (winner.genres + loser.genres).distinct(),
            finishedAt = winner.finishedAt ?: loser.finishedAt,
            rewatches = maxOf(winner.rewatches, loser.rewatches),
            note = listOf(winner.note, loser.note)
                .filter { it.isNotBlank() }.distinct().joinToString("\n"),
            updatedAt = System.currentTimeMillis()
        )
        s.copy(entries = s.entries.map { if (it.id == merged.id) merged else it }.filter { it.id != loser.id })
    }

    fun setFavorite(id: String, favorite: Boolean) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(entries = s.entries.map {
            if (it.id == id) it.copy(favorite = favorite, updatedAt = now) else it
        })
    }

    /** Metadata refresh: overwrite year/total/synopsis from a lookup; cover only if missing. No updatedAt bump. */
    fun refreshMeta(id: String, coverUrl: String?, year: Int?, total: Int, synopsis: String, genres: List<String> = emptyList()) =
        update { s ->
            s.copy(entries = s.entries.map { e ->
                if (e.id != id) e else {
                    val effectiveTotal = if (total > 0) total else e.total
                    e.copy(
                        coverUrl = e.coverUrl ?: coverUrl,
                        year = year ?: e.year,
                        total = effectiveTotal,
                        progress = completedProgress(e, effectiveTotal),
                        synopsis = synopsis.ifBlank { e.synopsis },
                        genres = genres.ifEmpty { e.genres }
                    )
                }
            })
        }

    /** Marks an entry fully watched/read in one go (long-press menu). */
    fun completeEntry(id: String) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(entries = s.entries.map { e ->
            if (e.id != id) e else e.copy(
                progress = if (e.total > 0) e.total else e.progress,
                status = Status.DONE,
                finishedAt = e.finishedAt ?: now,
                startedAt = e.startedAt ?: now,
                updatedAt = now
            )
        })
    }

    /**
     * Progress invariant when a total becomes known/applied: Done entries are
     * complete (progress = total); others clamp progress to the total.
     */
    private fun completedProgress(e: EntryItem, effectiveTotal: Int): Int = when {
        effectiveTotal <= 0 -> e.progress
        e.status == Status.DONE -> effectiveTotal
        else -> minOf(e.progress, effectiveTotal)
    }

    /** Adds imported entries, skipping same-type loose-title duplicates (existing or within the import). Returns (added, skipped). */
    fun addImportedMal(imported: List<EntryItem>): Pair<Int, Int> {
        val completed = imported.map { e ->
            if (e.total > 0 && (e.status == Status.DONE || e.progress > e.total)) {
                e.copy(progress = completedProgress(e, e.total))
            } else e
        }
        val existingKeys = _state.value.entries.map { it.type to normalizeTitle(it.title) }.toSet()
        val seen = mutableSetOf<Pair<EntryType, String>>()
        val fresh = completed.filter { e ->
            val k = e.type to normalizeTitle(e.title)
            k !in existingKeys && seen.add(k)
        }
        val skipped = imported.size - fresh.size
        if (fresh.isNotEmpty()) {
            update { s -> s.copy(entries = fresh + s.entries) }
        }
        return fresh.size to skipped
    }

    /** Restores exact snapshots (undo for drop/delete): fields and timestamps preserved. */
    fun restoreEntries(snapshots: List<EntryItem>) {
        if (snapshots.isEmpty()) return
        val byId = snapshots.associateBy { it.id }
        update { s ->
            val restoredExisting = s.entries.map { byId[it.id] ?: it }
            val missing = snapshots.filter { snap -> s.entries.none { it.id == snap.id } }
            s.copy(entries = restoredExisting + missing)
        }
    }

    /** Starts a rewatch from Home/Pick dialog: counter +1, progress reset, status Watching. */
    fun startRewatch(id: String) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(entries = s.entries.map { e ->
            if (e.id != id) e else e.copy(
                rewatches = e.rewatches + 1,
                progress = 0,
                status = Status.WATCHING,
                startedAt = now,
                finishedAt = null,
                updatedAt = now
            )
        })
    }

    fun markExported() = update { it.copy(lastExportedAt = System.currentTimeMillis()) }
    fun setJikanUnreachable(unreachable: Boolean) = update { it.copy(jikanUnreachable = unreachable) }

    // ---- settings ----
    fun setTmdbKey(value: String) = update { it.copy(tmdbKey = value.trim()) }
    fun setSortMode(mode: SortMode) = update { it.copy(sortMode = mode) }
    fun setGridView(grid: Boolean) = update { it.copy(gridView = grid) }
    fun clearAll() = update { it.copy(entries = emptyList()) }

    fun recordSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        update { s ->
            s.copy(searchHistory = (listOf(q) + s.searchHistory.filterNot { it.equals(q, ignoreCase = true) }).take(10))
        }
    }

    /** Reads the persisted state directly (for the home-screen widget). */
    suspend fun awaitLoaded(): AppState {
        val raw = appContext.dataStore.data.first()[key] ?: return _state.value
        return runCatching { json.decodeFromString(AppState.serializer(), raw) }.getOrNull() ?: _state.value
    }

    // ---- backup ----
    fun exportJson(): String = json.encodeToString(AppState.serializer(), _state.value)

    fun importJson(raw: String): Boolean {
        val decoded = runCatching { json.decodeFromString(AppState.serializer(), raw) }.getOrNull() ?: return false
        // Keep the device-local TMDB key if the backup has none.
        val merged = if (decoded.tmdbKey.isBlank() && _state.value.tmdbKey.isNotBlank()) {
            decoded.copy(tmdbKey = _state.value.tmdbKey)
        } else decoded
        pendingLocal.set(merged)
        _state.value = merged
        scope.launch {
            appContext.dataStore.edit {
                it[key] = json.encodeToString(AppState.serializer(), merged)
                it[seedVersionKey] = SEED_VERSION
            }
        }
        return true
    }
}
