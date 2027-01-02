package com.ringo.list.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class EntryType(val label: String, val progressUnit: String) {
    ANIME("Anime", "episodes"),
    TV("TV Show", "episodes"),
    MOVIE("Movie", ""),
    MANGA("Manga", "chapters"),
    MANHWA("Manhwa", "chapters"),
    MANHUA("Manhua", "chapters"),
    COMIC("Comic", "chapters");

    val isReadType: Boolean get() = this == MANGA || this == MANHWA || this == MANHUA || this == COMIC
    val progressNoun: String get() = if (isReadType) "chapters" else "episodes"
}

@Serializable
enum class Status(val label: String) {
    WANT("Want"),
    WATCHING("Watching"),
    DONE("Done"),
    DROPPED("Dropped")
}

@Serializable
enum class SortMode(val label: String) {
    UPDATED("Recently updated"),
    TITLE("Title A-Z"),
    RATING("Highest rated"),
    PROGRESS("Most progress"),
    FINISHED("Recently finished"),
    LEAST_REMAINING("Least remaining"),
    YEAR("Newest year"),
    MY_ORDER("My order")
}

@Serializable
data class EntryItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val type: EntryType = EntryType.ANIME,
    val status: Status = Status.WANT,
    val year: Int? = null,
    val coverUrl: String? = null,
    val synopsis: String = "",
    val progress: Int = 0,
    val total: Int = 0,
    val rating: Int = 0,
    /** User's "∆" mark: good / would recommend / favourite. Separate from star rating. */
    val favorite: Boolean = false,
    /** Epoch millis when marked Done (date only matters). Null if not finished. */
    val finishedAt: Long? = null,
    /** Epoch millis when first started watching/reading. Null if not started. */
    val startedAt: Long? = null,
    val rewatches: Int = 0,
    val tags: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val note: String = "",
    val source: String = "",
    val externalId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float
        get() = if (total > 0) (progress.toFloat() / total).coerceIn(0f, 1f) else 0f

    val isComplete: Boolean get() = total > 0 && progress >= total

    fun progressText(): String = when {
        type == EntryType.MOVIE && total <= 1 -> if (progress >= 1) "Watched" else "Not watched"
        total > 0 -> "$progress / $total ${type.progressNoun}"
        progress > 0 -> "$progress ${type.progressNoun}"
        else -> "0 ${type.progressNoun}"
    }
}

@Serializable
data class AppState(
    val entries: List<EntryItem> = emptyList(),
    val tmdbKey: String = "",
    val sortMode: SortMode = SortMode.MY_ORDER,
    val gridView: Boolean = false,
    val searchHistory: List<String> = emptyList(),
    val lastExportedAt: Long? = null,
    /** Jikan was unreachable from this network; bulk fetch goes straight to AniList (probed once per run). */
    val jikanUnreachable: Boolean = false
)
