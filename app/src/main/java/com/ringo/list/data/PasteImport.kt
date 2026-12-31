package com.ringo.list.data

/**
 * Parses a pasted plain-text title list (one per line). Accepts leading
 * bullets/numbering and the user's √/×/∆ marks: (√) -> Done, (×) -> Dropped,
 * ∆ -> favourite. Anything else is Want. All entries get [defaultType].
 */
object PasteImport {

    fun parse(raw: String, defaultType: EntryType): List<EntryItem> {
        val out = mutableListOf<EntryItem>()
        for (rawLine in raw.lines()) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            // Strip leading bullets / numbering like "- ", "• ", "12. ", "3) "
            line = line.replace(Regex("^[-•*]\\s+"), "")
            line = line.replace(Regex("^\\d+[.)]\\s+"), "")
            val favorite = line.contains('∆')
            val status = when {
                line.contains("(×)") || line.contains('×') -> Status.DROPPED
                line.contains("(√)") || line.contains('√') -> Status.DONE
                else -> Status.WANT
            }
            val title = line
                .replace("(√)", "").replace("(×)", "")
                .replace("√", "").replace("×", "").replace("∆", "")
                .trim()
                .replace(Regex("\\s\\?\\s*$"), "")
                .replace(Regex("\\s-\\s*$"), "")
                .trim()
            if (title.isBlank()) continue
            out.add(
                EntryItem(
                    title = title,
                    type = defaultType,
                    status = status,
                    favorite = favorite,
                    source = "paste-import"
                )
            )
        }
        return out
    }
}
