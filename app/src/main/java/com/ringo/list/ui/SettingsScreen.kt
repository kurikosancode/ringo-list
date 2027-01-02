package com.ringo.list.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.PasteImport
import com.ringo.list.data.Status
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    state: AppState,
    onBack: () -> Unit,
    onOpenEntry: (EntryItem) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var tmdbKey by remember(state.tmdbKey) { mutableStateOf(state.tmdbKey) }
    var showClearConfirm by remember { mutableStateOf(false) }

    var showPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var pasteType by remember { mutableStateOf(EntryType.ANIME) }

    var fetching by remember { mutableStateOf(false) }
    var fetchDone by remember { mutableStateOf(0) }
    var fetchTotal by remember { mutableStateOf(0) }
    var fetchMatched by remember { mutableStateOf(0) }
    val missingCovers = state.entries.count { it.coverUrl.isNullOrBlank() }

    val unmatched by vm.fetchUnmatched.collectAsStateWithLifecycle()
    val fetchError by vm.fetchError.collectAsStateWithLifecycle()
    var showRefreshConfirm by remember { mutableStateOf(false) }

    var showDupes by remember { mutableStateOf(false) }
    val dupes = remember(state.entries, showDupes) {
        if (showDupes) findPossibleDuplicates(state.entries) else emptyList()
    }
    val unratedFavs = state.entries.count { it.favorite && it.rating == 0 }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(vm.exportJson().toByteArray(Charsets.UTF_8))
            }
            vm.markExported()
            Toast.makeText(context, "Backup exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            }.orEmpty()
            if (vm.importJson(raw)) {
                Toast.makeText(context, "Backup imported", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "That file isn't a Ringo List backup", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    val malImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            }.orEmpty()
            vm.importMal(raw) { added, skipped ->
                Toast.makeText(
                    context,
                    when {
                        added == 0 && skipped == 0 -> "No MAL entries found in that file"
                        skipped > 0 -> "Imported $added, skipped $skipped already in your list"
                        else -> "Imported $added titles from MAL"
                    },
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "MAL import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    var showStats by remember { mutableStateOf(false) }
    val stats = remember(state.entries) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun finishedDate(e: com.ringo.list.data.EntryItem) =
            e.finishedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val finishedDates = state.entries.mapNotNull { finishedDate(it) }
        val minutes = state.entries.filter { it.status == Status.DONE }.sumOf { e ->
            val units = if (e.total > 0) e.total else e.progress
            units * if (e.type.isReadType) 12 else 24
        }
        val doneEntries = state.entries.filter { it.status == Status.DONE }
        val unitsOf = { e: com.ringo.list.data.EntryItem -> if (e.total > 0) e.total else e.progress }
        val ratedEntries = state.entries.filter { it.rating > 0 }
        StatsData(
            finishedThisMonth = finishedDates.count { YearMonth.from(it) == YearMonth.from(today) },
            finishedThisYear = finishedDates.count { it.year == today.year },
            approxHours = minutes / 60,
            approxMins = minutes % 60,
            finishedByType = EntryType.values().mapNotNull { t ->
                val c = doneEntries.count { it.type == t }
                if (c > 0) t to c else null
            },
            episodesWatched = doneEntries.filter { !it.type.isReadType }.sumOf(unitsOf),
            chaptersRead = doneEntries.filter { it.type.isReadType }.sumOf(unitsOf),
            episodesLeft = state.entries.filter { it.status == Status.WATCHING }
                .sumOf { e -> if (e.total > 0) maxOf(0, e.total - e.progress) else 0 },
            favoriteFinishedCount = doneEntries.count { it.favorite },
            favoriteFinishedPct = if (doneEntries.isEmpty()) 0
                else (doneEntries.count { it.favorite } * 100.0 / doneEntries.size).roundToInt(),
            topGenres = doneEntries.flatMap { it.genres }
                .groupingBy { it }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(5).map { it.key to it.value },
            avgRating = if (ratedEntries.isEmpty()) 0.0 else ratedEntries.sumOf { it.rating }.toDouble() / ratedEntries.size,
            ratedCount = ratedEntries.size,
            topRated = state.entries.filter { it.rating >= 3 }
                .sortedWith(compareByDescending<com.ringo.list.data.EntryItem> { it.rating }.thenByDescending { it.favorite })
                .take(5),
            mostRewatched = state.entries.filter { it.rewatches > 0 }
                .sortedByDescending { it.rewatches }.take(5)
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionCard("Backup & sharing") {
                Text(
                    "Export everything to a JSON file you control, import a previous backup (replaces the current list), import a MyAnimeList export (adds new titles, skips duplicates), or copy a readable text version to paste anywhere.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Backup nudge: never exported, or titles changed since the last export.
                val lastExport = state.lastExportedAt
                val changedSince = lastExport?.let { le -> state.entries.count { it.updatedAt > le } }
                when {
                    lastExport == null -> {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Tip: you haven't exported a backup yet — JSON export keeps your list safe if you change phones.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    changedSince != null && changedSince > 0 -> {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "$changedSince changed since your last backup (${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(lastExport))}). Export again to keep it current.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportLauncher.launch("ringo-list-backup-$stamp.json")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export backup (JSON)") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import backup") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(buildTextExport(state)))
                        Toast.makeText(context, "Copied ${state.entries.size} titles as text", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Copy list as text") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { malImportLauncher.launch(arrayOf("text/xml", "application/xml", "text/csv", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import MyAnimeList export") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showPaste = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import titles from text") }
            }

            SectionCard("Covers") {
                Text(
                    if (missingCovers > 0)
                        "$missingCovers titles have no cover yet. Fetching looks each one up on Jikan/AniList / MangaDex / TMDB and also fills missing year, episode/chapter total, genres and synopsis. It runs one at a time to respect rate limits, so a large list can take a few minutes — you can leave this screen and it keeps going."
                    else
                        "Every title already has a cover.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (fetching) return@Button
                        fetching = true
                        fetchDone = 0; fetchTotal = 0; fetchMatched = 0
                        vm.fetchEntries(FetchMode.MISSING_COVERS) { done, total, matched ->
                            fetchDone = done; fetchTotal = total; fetchMatched = matched
                            if (total == 0 || done >= total) fetching = false
                        }
                    },
                    enabled = !fetching && missingCovers > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (fetching) "Fetching covers…" else "Fetch missing covers ($missingCovers)")
                }
                if (fetchTotal > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (fetching) "Checked $fetchDone / $fetchTotal — matched $fetchMatched"
                        else "Done: matched $fetchMatched of $fetchTotal",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                fetchError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (err.startsWith("Jikan unreachable")) err else "Lookup problem: $err",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (err.startsWith("Jikan unreachable")) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showRefreshConfirm = true },
                    enabled = !fetching && state.entries.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Refresh metadata for all titles") }
                if (unmatched.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "No match found for ${unmatched.size} — tap a title to fix it:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    unmatched.take(12).forEach { lostTitle ->
                        TextButton(
                            onClick = {
                                state.entries.firstOrNull { it.title == lostTitle }?.let(onOpenEntry)
                            },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                lostTitle,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (unmatched.size > 12) {
                        Text(
                            "…and ${unmatched.size - 12} more",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SectionCard("Library tools") {
                Text(
                    "Give every recommended title that has no stars yet a 4★ rating. Titles you already rated keep their rating.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val n = vm.bulkFavoriteStars()
                        Toast.makeText(context, if (n > 0) "$n titles set to 4★" else "No unrated ▲ titles", Toast.LENGTH_SHORT).show()
                    },
                    enabled = unratedFavs > 0,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Set unrated ▲ titles to 4 stars ($unratedFavs)") }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Find titles that are probably the same thing entered twice (same type only — anime vs manga versions are never paired). Merge keeps the more-watched copy and combines fields.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showDupes = !showDupes },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (showDupes) "Hide possible duplicates" else "Find possible duplicates") }
                if (showDupes) {
                    Spacer(Modifier.height(10.dp))
                    if (dupes.isEmpty()) {
                        Text(
                            "No likely duplicates found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "${dupes.size} possible pair(s):",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        dupes.take(40).forEach { (a, b) ->
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("${a.title} (${a.type.label} • ${a.status.label})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${b.title} (${b.type.label} • ${b.status.label})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            vm.mergeEntries(a.id, b.id)
                                            Toast.makeText(context, "Merged into one entry", Toast.LENGTH_SHORT).show()
                                        }) { Text("Merge") }
                                    }
                                }
                            }
                        }
                        if (dupes.size > 40) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "…and ${dupes.size - 40} more. Merge some, then reopen this list.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            SectionCard("Stats") {
                val doneCount = state.entries.count { it.status == Status.DONE }
                Text(
                    "$doneCount finished · ${String.format("%,d", stats.episodesWatched)} episodes watched · ≈ ${stats.approxHours}h watched",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showStats = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("View stats") }
            }

            SectionCard("TMDB API key (optional)") {
                Text(
                    "Recommended for the full TV/movie catalogue, episode counts and best matches — both TMDB key types work (v3 API key or v4 Read Access Token from themoviedb.org → Settings → API). Without a key, series fall back to TVMaze and animated titles to AniList. The key stays on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = tmdbKey,
                    onValueChange = { tmdbKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("TMDB API key") },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        vm.setTmdbKey(tmdbKey)
                        Toast.makeText(context, "TMDB key saved", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save TMDB key") }
            }

            SectionCard("Danger zone") {
                Text(
                    "Clearing removes every entry on this device. Export a backup first if you might want it back.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear all entries", color = MaterialTheme.colorScheme.error)
                }
            }

            Text(
                "Search data: Jikan/MyAnimeList, MangaDex, TMDB. Covers load from those services; everything else is stored locally on your device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    if (showPaste) {
        val readyCount = remember(pasteText, pasteType) { PasteImport.parse(pasteText, pasteType).size }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("Paste titles") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("One title per line…\nMarks work: (√) Done, (×) Dropped, ∆ favourite") },
                        minLines = 5,
                        maxLines = 10
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Type for all:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EntryType.values().forEach { t ->
                            androidx.compose.material3.FilterChip(
                                selected = pasteType == t,
                                onClick = { pasteType = t },
                                label = { Text(t.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "$readyCount title(s) ready — duplicates already in your list are skipped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = pasteText
                        showPaste = false
                        vm.pasteImport(text, pasteType) { added, skipped ->
                            Toast.makeText(
                                context,
                                when {
                                    added == 0 && skipped == 0 -> "No titles found in that text"
                                    skipped > 0 -> "Imported $added, skipped $skipped already in your list"
                                    else -> "Imported $added titles"
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        pasteText = ""
                    },
                    enabled = readyCount > 0
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showPaste = false }) { Text("Cancel") }
            }
        )
    }

    if (showStats) {
        AlertDialog(
            onDismissRequest = { showStats = false },
            title = { Text("Stats", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val doneTotal = state.entries.count { it.status == Status.DONE }
                    val watchingTotal = state.entries.count { it.status == Status.WATCHING }
                    fun pctOf(part: Int, whole: Int) = if (whole == 0) 0 else (part * 100.0 / whole).roundToInt()
                    fun fmt(n: Int) = String.format("%,d", n)
                    Text("Overview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    StatRow("Total titles", fmt(state.entries.size))
                    StatRow("Finished", "${fmt(doneTotal)} (${pctOf(doneTotal, state.entries.size)}%)")
                    StatRow("Watching", "$watchingTotal")
                    StatRow("Want", "${state.entries.count { it.status == Status.WANT }}")
                    StatRow("Dropped", "${state.entries.count { it.status == Status.DROPPED }}")
                    StatRow("▲ Recommended", "${fmt(stats.favoriteFinishedCount)} (${stats.favoriteFinishedPct}% of finished)")
                    Spacer(Modifier.height(14.dp))
                    Text("By type", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    EntryType.values().forEach { t ->
                        val c = state.entries.count { it.type == t }
                        if (c > 0) StatRow(t.label, fmt(c))
                    }
                    if (stats.finishedByType.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text("Finished by type", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        stats.finishedByType.forEach { (t, c) ->
                            StatRow(t.label, "$c (${pctOf(c, doneTotal)}%)")
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Watch time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    StatRow("Episodes watched", fmt(stats.episodesWatched))
                    StatRow("Chapters read", fmt(stats.chaptersRead))
                    val totalMins = stats.approxHours * 60 + stats.approxMins
                    val days = totalMins / 1440
                    val hours = (totalMins % 1440) / 60
                    val mins = totalMins % 60
                    StatRow(
                        "Total time",
                        "≈ ${if (days > 0) "${days}d ${hours}h" else "${hours}h ${mins}m"} (${fmt(totalMins / 60)}h est.)"
                    )
                    if (watchingTotal > 0) {
                        StatRow("Episodes left", fmt(stats.episodesLeft))
                    }
                    if (stats.ratedCount > 0) {
                        StatRow("Average rating", "${String.format("%.1f", stats.avgRating)} ★ · ${stats.ratedCount} rated")
                    }
                    StatRow("Finished this month", "${stats.finishedThisMonth}")
                    StatRow("Finished this year", "${stats.finishedThisYear}")
                    if (stats.topGenres.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Top genres (finished)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        val doneTotal = state.entries.count { it.status == Status.DONE }
                        val maxGenre = stats.topGenres.first().second
                        stats.topGenres.forEach { (genre, count) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    genre,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(110.dp),
                                    maxLines = 1
                                )
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { if (maxGenre == 0) 0f else count.toFloat() / maxGenre },
                                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "$count (${if (doneTotal == 0) 0 else (count * 100.0 / doneTotal).roundToInt()}%)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    if (stats.topRated.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Top rated", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        stats.topRated.forEach { e ->
                            Text(
                                "${"★".repeat(e.rating)}${"☆".repeat(5 - e.rating)}  ${e.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (stats.mostRewatched.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Most rewatched", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        stats.mostRewatched.forEach { e ->
                            Text(
                                "${e.title} — ×${e.rewatches}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStats = false }) { Text("Close") }
            }
        )
    }

    if (showRefreshConfirm) {
        AlertDialog(
            onDismissRequest = { showRefreshConfirm = false },
            title = { Text("Refresh all metadata?") },
            text = {
                Text("Every title is looked up again and its year, episode/chapter total and synopsis are updated from the online result (covers only fill gaps). With ${state.entries.size} titles this can take several minutes at API-safe speed, and you can leave the screen while it runs.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showRefreshConfirm = false
                    fetching = true
                    fetchDone = 0; fetchTotal = 0; fetchMatched = 0
                    vm.fetchEntries(FetchMode.REFRESH_ALL) { done, total, matched ->
                        fetchDone = done; fetchTotal = total; fetchMatched = matched
                        if (total == 0 || done >= total) fetching = false
                    }
                }) { Text("Refresh all") }
            },
            dismissButton = {
                TextButton(onClick = { showRefreshConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all entries?") },
            text = { Text("Every title in your list will be permanently deleted from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAll()
                    showClearConfirm = false
                    Toast.makeText(context, "List cleared", Toast.LENGTH_SHORT).show()
                }) { Text("Clear all", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private data class StatsData(
    val finishedThisMonth: Int,
    val finishedThisYear: Int,
    val approxHours: Int,
    val approxMins: Int,
    val finishedByType: List<Pair<EntryType, Int>>,
    val episodesWatched: Int,
    val chaptersRead: Int,
    val episodesLeft: Int,
    val favoriteFinishedCount: Int,
    val favoriteFinishedPct: Int,
    val topGenres: List<Pair<String, Int>>,
    val avgRating: Double,
    val ratedCount: Int,
    val topRated: List<com.ringo.list.data.EntryItem>,
    val mostRewatched: List<com.ringo.list.data.EntryItem>
)

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

private fun sectionTypeLabel(type: EntryType): String = when (type) {
    EntryType.TV -> "TV Shows"
    EntryType.MOVIE -> "Movies"
    else -> type.label
}

/** Human-readable plain-text list, grouped by status then type, in list order. */
private fun buildTextExport(state: AppState): String {
    val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return buildString {
        append("Ringo List — ${state.entries.size} titles (exported ${dateFmt.format(Date())})\n")
        for (status in Status.values()) {
            val inStatus = state.entries.filter { it.status == status }
            if (inStatus.isEmpty()) continue
            append("\n${status.label}\n")
            for (type in EntryType.values()) {
                val inType = inStatus.filter { it.type == type }
                if (inType.isEmpty()) continue
                append("\n${sectionTypeLabel(type)}\n")
                for (e in inType) {
                    append("- ${e.title}")
                    e.year?.let { append(" ($it)") }
                    if (e.favorite) append(" ▲")
                    if (e.rating > 0) append(" " + "★".repeat(e.rating))
                    if (e.total > 0 || e.progress > 0) append(" — ${e.progressText()}")
                    if (e.rewatches > 0) append(" ↺×${e.rewatches}")
                    e.finishedAt?.let { append(" ✓${dateFmt.format(Date(it))}") }
                    if (e.tags.isNotEmpty()) append(" [${e.tags.joinToString(", ")}]")
                    append("\n")
                }
            }
        }
    }
}
