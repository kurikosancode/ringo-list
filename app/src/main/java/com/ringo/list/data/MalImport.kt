package com.ringo.list.data

/**
 * Parses MyAnimeList exports (XML animelist/mangalist, or the CSV export) into
 * EntryItems. Pure string parsing (no XML parser dependency). Unknown statuses
 * map to Want; entries are matched/deduped by the caller.
 */
object MalImport {

    fun parse(raw: String): List<EntryItem> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("<")) parseXml(trimmed) else parseCsv(trimmed)
    }

    private fun mapStatus(code: String): Status = when (code.trim()) {
        "1", "Watching", "plan to watch" -> Status.WATCHING
        "watching", "reading" -> Status.WATCHING
        "2", "Completed", "completed" -> Status.DONE
        "3", "On-Hold", "on hold" -> Status.WATCHING
        "4", "Dropped", "dropped" -> Status.DROPPED
        else -> Status.WANT // 6 Plan to Watch and anything unknown
    }

    private fun starsFromMalScore(score: Int): Int =
        if (score <= 0) 0 else kotlin.math.floor(score / 2.0 + 0.5).toInt().coerceIn(0, 5)

    private fun unescapeXml(s: String): String = s
        .replace("&apos;", "'").replace("&quot;", "\"")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&amp;", "&")

    private fun parseXml(raw: String): List<EntryItem> {
        val out = mutableListOf<EntryItem>()
        // <anime>...</anime> or <manga>...</manga> blocks.
        val blockRegex = Regex("<(anime|manga)>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL)
        for (match in blockRegex.findAll(raw)) {
            val kind = match.groupValues[1]
            val block = match.groupValues[2]
            fun tag(name: String): String =
                Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)?.let { unescapeXml(it).trim() }.orEmpty()
            val title = tag("series_title")
            if (title.isBlank()) continue
            val progress = (if (kind == "manga") tag("my_read_chapters") else tag("my_watched_episodes")).toIntOrNull() ?: 0
            val total = (if (kind == "manga") tag("series_chapters") else tag("series_episodes")).toIntOrNull() ?: 0
            val score = tag("my_score").toIntOrNull() ?: 0
            val tags = tag("my_tags").split(",").map { it.trim() }.filter { it.isNotBlank() }
            val statusCode = tag("my_status")
            val note = when (statusCode.trim()) {
                "3", "On-Hold", "on hold" -> "On hold (MAL import)"
                else -> ""
            }
            out.add(
                EntryItem(
                    title = title,
                    type = if (kind == "manga") EntryType.MANGA else EntryType.ANIME,
                    status = mapStatus(statusCode),
                    progress = progress.coerceAtLeast(0),
                    total = total.coerceAtLeast(0),
                    rating = starsFromMalScore(score),
                    tags = tags,
                    note = note,
                    source = "mal-import"
                )
            )
        }
        return out
    }

    /** Minimal quote-aware CSV: splits rows/fields honoring "..." with "" escapes. */
    private fun parseCsvRows(raw: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() { row.add(field.toString()); field.setLength(0) }
        fun endRow() { endField(); rows.add(row); row = mutableListOf() }
        while (i < raw.length) {
            val c = raw[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < raw.length && raw[i + 1] == '"') { field.append('"'); i++ }
                    else inQuotes = false
                } else field.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                ',' -> endField()
                '\n' -> endRow()
                '\r' -> Unit
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun parseCsv(raw: String): List<EntryItem> {
        val rows = parseCsvRows(raw)
        if (rows.size < 2) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun idx(vararg names: String): Int =
            names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1
        val titleIdx = idx("series_title", "title", "name")
        if (titleIdx < 0) return emptyList()
        val statusIdx = idx("my_status", "status")
        val progressIdx = idx("my_watched_episodes", "my_read_chapters", "my_progress", "progress", "episodes", "chapters")
        val scoreIdx = idx("my_score", "score")
        val tagsIdx = idx("my_tags", "tags")
        val typeIdx = idx("series_type", "type")
        val out = mutableListOf<EntryItem>()
        for (row in rows.drop(1)) {
            fun cell(i: Int): String = row.getOrNull(i).orEmpty().trim()
            val title = cell(titleIdx)
            if (title.isBlank()) continue
            val typeName = if (typeIdx >= 0) cell(typeIdx).lowercase() else ""
            val isManga = typeName.contains("manga") || typeName.contains("manhwa") ||
                typeName.contains("manhua") || typeName.contains("novel")
            out.add(
                EntryItem(
                    title = title,
                    type = if (isManga) EntryType.MANGA else EntryType.ANIME,
                    status = mapStatus(cell(statusIdx)),
                    progress = cell(progressIdx).toIntOrNull() ?: 0,
                    rating = starsFromMalScore(cell(scoreIdx).toIntOrNull() ?: 0),
                    tags = if (tagsIdx >= 0) cell(tagsIdx).split(",").map { it.trim() }.filter { it.isNotBlank() } else emptyList(),
                    source = "mal-import"
                )
            )
        }
        return out
    }
}
