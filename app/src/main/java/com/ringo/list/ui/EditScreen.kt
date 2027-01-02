package com.ringo.list.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.SearchApi
import com.ringo.list.data.SearchResult
import com.ringo.list.data.SearchSource
import com.ringo.list.data.Status
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    vm: MainViewModel,
    state: AppState,
    existing: EntryItem?,
    initialQuery: String = "",
    initialTitle: String = "",
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = existing == null

    // ---- manual form state ----
    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: initialTitle) }
    var type by remember(existing?.id) { mutableStateOf(existing?.type ?: EntryType.ANIME) }
    var status by remember(existing?.id) { mutableStateOf(existing?.status ?: Status.WANT) }
    var yearText by remember(existing?.id) { mutableStateOf(existing?.year?.toString().orEmpty()) }
    var coverUrl by remember(existing?.id) { mutableStateOf(existing?.coverUrl.orEmpty()) }
    var progressText by remember(existing?.id) { mutableStateOf(if (existing != null && existing.progress > 0) existing.progress.toString() else "") }
    var totalText by remember(existing?.id) {
        mutableStateOf(
            when {
                existing != null && existing.total > 0 -> existing.total.toString()
                existing == null -> ""
                else -> ""
            }
        )
    }
    var rating by remember(existing?.id) { mutableStateOf(existing?.rating ?: 0) }
    var favorite by remember(existing?.id) { mutableStateOf(existing?.favorite ?: false) }
    var rewatches by remember(existing?.id) { mutableStateOf(existing?.rewatches ?: 0) }
    var finishedText by remember(existing?.id) {
        mutableStateOf(existing?.finishedAt?.let { formatDate(it) }.orEmpty())
    }
    var finishedError by remember { mutableStateOf(false) }
    var startedText by remember(existing?.id) {
        mutableStateOf(existing?.startedAt?.let { formatDate(it) }.orEmpty())
    }
    var startedError by remember { mutableStateOf(false) }
    var tagsText by remember(existing?.id) { mutableStateOf(existing?.tags?.joinToString(", ").orEmpty()) }
    var refreshing by remember { mutableStateOf(false) }
    var showDupConfirm by remember { mutableStateOf(false) }
    var dupTitle by remember { mutableStateOf("") }
    var refreshCandidates by remember { mutableStateOf<List<SearchResult>?>(null) }
    var note by remember(existing?.id) { mutableStateOf(existing?.note.orEmpty()) }
    var titleError by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // ---- online search state (new entries only) ----
    var source by remember { mutableStateOf(SearchSource.ANIME) }
    var searchQuery by remember { mutableStateOf(initialQuery) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var searchedOnce by remember { mutableStateOf(false) }

    fun runSearch(q: String = searchQuery) {
        val queryToUse = q.trim()
        if (searching || queryToUse.isEmpty()) return
        searching = true
        searchError = null
        vm.recordSearch(queryToUse)
        scope.launch {
            try {
                var found = SearchApi.search(source, queryToUse, state.tmdbKey)
                if (found.isEmpty() && source == SearchSource.ANIME) {
                    found = runCatching { SearchApi.searchAniList(queryToUse) }.getOrDefault(emptyList())
                }
                results = found
                searchedOnce = true
                if (results.isEmpty()) searchError = "No results for “$queryToUse”"
            } catch (e: Exception) {
                val ani = if (source == SearchSource.ANIME) {
                    runCatching { SearchApi.searchAniList(queryToUse) }.getOrDefault(emptyList())
                } else emptyList()
                if (ani.isNotEmpty()) {
                    results = ani
                    searchedOnce = true
                } else {
                    results = emptyList()
                    searchedOnce = true
                    searchError = e.message ?: "Search failed. Check your connection."
                }
            } finally {
                searching = false
            }
        }
    }

    // Arrived via share sheet: run the search for the shared text right away.
    androidx.compose.runtime.LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) runSearch(initialQuery)
    }

    fun quickAdd(result: SearchResult) {
        // Avoid duplicates from the same source.
        if (result.source.isNotBlank() && result.externalId.isNotBlank() &&
            state.entries.any { it.source == result.source && it.externalId == result.externalId }
        ) {
            Toast.makeText(context, "“${result.title}” is already in your list", Toast.LENGTH_SHORT).show()
            return
        }
        vm.add(result.toEntry())
        Toast.makeText(context, "Added “${result.title}” to Want", Toast.LENGTH_SHORT).show()
        onDone()
    }

    fun saveManual(force: Boolean = false) {
        if (title.isBlank()) {
            titleError = true
            return
        }
        titleError = false
        if (!force) {
            val dup = state.entries.firstOrNull { e ->
                e.id != existing?.id && e.type == type &&
                    looseKey(e.title) == looseKey(title.trim()) && looseKey(title.trim()).isNotEmpty()
            }
            if (dup != null) {
                dupTitle = dup.title
                showDupConfirm = true
                return
            }
        }
        val parsedFinished = if (finishedText.isBlank()) null else parseDate(finishedText)
        if (finishedText.isNotBlank() && parsedFinished == null) {
            finishedError = true
            Toast.makeText(context, "Finished date must look like 2026-12-30", Toast.LENGTH_SHORT).show()
            return
        }
        finishedError = false
        val parsedStarted = if (startedText.isBlank()) null else parseDate(startedText)
        if (startedText.isNotBlank() && parsedStarted == null) {
            startedError = true
            Toast.makeText(context, "Started date must look like 2026-12-30", Toast.LENGTH_SHORT).show()
            return
        }
        startedError = false
        val total = totalText.toIntOrNull() ?: 0
        var progress = progressText.toIntOrNull() ?: 0
        if (total > 0 && progress > total) progress = total
        var finalStatus = status
        if (finalStatus == Status.WATCHING && total > 0 && progress >= total) finalStatus = Status.DONE
        // Stamp today only on a fresh transition into Done, never for seeded Done entries.
        val justFinished = finalStatus == Status.DONE && (existing == null || existing.status != Status.DONE)
        val justStarted = finalStatus == Status.WATCHING &&
            (existing == null || existing.status != Status.WATCHING || rewatches > existing.rewatches)
        // Done means finished: complete the progress when the total is known.
        if (finalStatus == Status.DONE && total > 0) progress = total
        val entry = (existing ?: EntryItem()).copy(
            title = title.trim(),
            type = type,
            status = finalStatus,
            year = yearText.toIntOrNull(),
            coverUrl = coverUrl.trim().takeIf { it.isNotBlank() },
            progress = progress.coerceAtLeast(0),
            total = total.coerceAtLeast(0),
            rating = rating,
            favorite = favorite,
            finishedAt = if (finalStatus == Status.DONE) {
                parsedFinished ?: if (justFinished) System.currentTimeMillis() else existing?.finishedAt
            } else null,
            startedAt = parsedStarted ?: if (justStarted) System.currentTimeMillis() else existing?.startedAt,
            rewatches = rewatches,
            tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            note = note.trim()
        )
        vm.upsert(entry)
        Toast.makeText(context, if (isNew) "Added to your list" else "Saved", Toast.LENGTH_SHORT).show()
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Add title" else "Edit title", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!isNew) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        },
        bottomBar = {
            androidx.compose.material3.Surface(tonalElevation = 3.dp) {
                Box(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(onClick = { saveManual() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (isNew) "Add manually" else "Save changes")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
        ) {
            // Full-bleed Netflix-style hero (edge-to-edge, no side margins) when a cover exists.
            if (!isNew) {
                val heroUrl = coverUrl.ifBlank { existing!!.coverUrl.orEmpty() }
                if (heroUrl.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                    ) {
                        CoverImage(
                            url = heroUrl.trim(),
                            title = title.ifBlank { "Cover" },
                            modifier = Modifier.fillMaxSize(),
                            alignment = Alignment.Center
                        )
                        // Fade the image into the page background (Netflix-style),
                        // with a dark band behind the title for legibility.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0f to Color.Transparent,
                                            0.45f to Color.Transparent,
                                            0.72f to Color.Black.copy(alpha = 0.55f),
                                            0.92f to Color.Black.copy(alpha = 0.85f),
                                            1f to MaterialTheme.colorScheme.background
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 20.dp, end = 20.dp, bottom = 34.dp)
                        ) {
                            if (favorite) {
                                Text(
                                    "▲ Recommended",
                                    color = Color(0xFFF2A93B),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 6f)
                                    ),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                title.ifBlank { existing!!.title },
                                style = MaterialTheme.typography.titleLarge.copy(
                                    shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 6f)
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                buildString {
                                    append(type.label)
                                    yearText.takeIf { it.isNotBlank() }?.let { append(" • $it") }
                                    append(" • ${status.label}")
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 1f), 4f)
                                ),
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (isNew) {
                    Text("Search online", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Tap a result to add it straight to Want. Or fill the form below to add something manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SearchSource.values().forEach { src ->
                            FilterChip(
                                selected = source == src,
                                onClick = {
                                    source = src
                                    results = emptyList()
                                    searchedOnce = false
                                    searchError = null
                                },
                                label = { Text(src.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Search titles…") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = ::runSearch, enabled = !searching && searchQuery.isNotBlank()) {
                            if (searching) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Search")
                            }
                        }
                    }
                    if (searchQuery.isBlank() && state.searchHistory.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Recent:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            state.searchHistory.forEach { term ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        searchQuery = term
                                        runSearch(term)
                                    },
                                    label = { Text(term) }
                                )
                            }
                        }
                    }
                    if (source == SearchSource.SHOWS && state.tmdbKey.isBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "TV/Movie search needs a TMDB key — add one in Settings. Anime & manga search work without a key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    searchError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    if (results.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        results.forEach { result ->
                            SearchResultRow(result = result, onClick = { quickAdd(result) })
                            Spacer(Modifier.height(8.dp))
                        }
                    } else if (searchedOnce && !searching && searchError == null) {
                        Spacer(Modifier.height(8.dp))
                        Text("No results.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Add manually", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                } else if (existing!!.synopsis.isNotBlank()) {
                        Text("Synopsis", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            existing.synopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(16.dp))
                    }

                if (existing != null) {
                    OutlinedButton(
                        onClick = {
                            if (refreshing) return@OutlinedButton
                            refreshing = true
                            vm.searchCandidates(existing) { candidates, error ->
                                refreshing = false
                                if (error != null) {
                                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                                } else {
                                    refreshCandidates = candidates
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Refreshing…")
                        } else {
                            Text("↻  Refresh info online (cover, year, totals)")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; titleError = false },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Title *") },
                    isError = titleError,
                    supportingText = { if (titleError) Text("Title is required") },
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))

                // Type
                Text("Type", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EntryType.values().forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                    }
                }

                existing?.genres?.takeIf { it.isNotEmpty() }?.let { genres ->
                    Spacer(Modifier.height(12.dp))
                    Text("Genres", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        genres.forEach { g ->
                            FilterChip(selected = false, enabled = false, onClick = {}, label = { Text(g) })
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))

                // Status
                Text("Status", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Status.values().forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = {
                                status = s
                                if (s == Status.DONE && finishedText.isBlank()) {
                                    finishedText = LocalDate.now().toString()
                                }
                                if (s == Status.WATCHING && startedText.isBlank()) {
                                    startedText = LocalDate.now().toString()
                                }
                            },
                            label = { Text(s.label) }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                // Progress: two clean fields + slider when the total is known (no steppers).
                Text("Progress", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = progressText,
                        onValueChange = { progressText = it.filter { c -> c.isDigit() } },
                        modifier = Modifier.weight(1f),
                        label = { Text("Current") },
                        placeholder = { Text("0") },
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    Text(
                        "of",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = it.filter { c -> c.isDigit() } },
                        modifier = Modifier.weight(1f),
                        label = { Text("Total") },
                        placeholder = { Text("—") },
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                val totalValue = totalText.toIntOrNull()
                if (totalValue != null && totalValue > 0) {
                    val currentValue = (progressText.toIntOrNull() ?: 0).coerceIn(0, totalValue)
                    Slider(
                        value = currentValue.toFloat(),
                        onValueChange = { progressText = it.roundToInt().toString() },
                        valueRange = 0f..totalValue.toFloat(),
                        steps = if (totalValue in 2..50) totalValue - 1 else 0,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = run {
                        val cur = progressText.toIntOrNull() ?: 0
                        val tot = totalText.toIntOrNull()
                        when {
                            type == EntryType.MOVIE -> "1 = watched · 0 = not watched"
                            tot != null && tot > 0 -> "$cur of $tot ${type.progressNoun}"
                            cur > 0 -> "$cur ${type.progressNoun} so far"
                            else -> "Unknown total? Leave Total blank."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))

                // Rating
                Text(
                    "Rating" + if (rating > 0) " — $rating / 5" else " — not rated",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                StarPicker(rating = rating, onPick = { rating = it })
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = favorite, onCheckedChange = { favorite = it })
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("▲ Recommended", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Your triangle mark — good / would recommend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Year + started / finished dates on one tidy row
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter { c -> c.isDigit() }.take(4) },
                        modifier = Modifier.weight(1f),
                        label = { Text("Year") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = startedText,
                        onValueChange = { startedText = it; startedError = false },
                        modifier = Modifier.weight(1.35f),
                        label = { Text("Started") },
                        placeholder = { Text("yyyy-MM-dd") },
                        isError = startedError,
                        supportingText = { if (startedError) Text("Use e.g. 2026-12-30") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = finishedText,
                        onValueChange = { finishedText = it; finishedError = false },
                        modifier = Modifier.weight(1.35f),
                        label = { Text("Finished") },
                        placeholder = { Text("yyyy-MM-dd") },
                        isError = finishedError,
                        supportingText = { if (finishedError) Text("Use e.g. 2026-12-30") },
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = coverUrl,
                    onValueChange = { coverUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Cover URL (optional)") },
                    singleLine = true
                )
                if (coverUrl.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    CoverImage(
                        url = coverUrl.trim(),
                        title = title.ifBlank { "Cover" },
                        modifier = Modifier.size(width = 96.dp, height = 140.dp).clip(RoundedCornerShape(10.dp))
                    )
                }
                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note") },
                    placeholder = { Text("Your thoughts, where to continue, season, etc.") },
                    minLines = 3,
                    maxLines = 6
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tags (comma separated)") },
                    placeholder = { Text("e.g. Dub, Weekend shorts, Recommended by Sam") },
                    singleLine = true
                )
                Spacer(Modifier.height(20.dp))

                if (existing != null && existing.status == Status.DONE) {
                    if (rewatches > 0) {
                        Text(
                            "Rewatches: $rewatches",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            rewatches += 1
                            status = Status.WATCHING
                            progressText = ""
                            finishedText = ""
                            startedText = LocalDate.now().toString()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("↺  Start rewatch #${rewatches + 1}")
                    }
                    Spacer(Modifier.height(10.dp))
                }

                if (!isNew) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete entry", color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Spacer(Modifier.height(40.dp))
            } // inner padded form column
        }
    }

    existing?.let { target ->
        refreshCandidates?.let { candidates ->
            AlertDialog(
                onDismissRequest = { refreshCandidates = null },
                title = { Text("Choose the right match") },
                text = {
                    Column {
                        if (candidates.isEmpty()) {
                            Text(
                                "No matches found online for this title.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            candidates.forEach { result ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .clickable {
                                            vm.applyMeta(target, result)
                                            // Sync from the result directly: the state flow may not
                                            // have recomposed yet, so reading it back can be stale.
                                            result.year?.let { yearText = it.toString() }
                                            if (result.total > 0) {
                                                totalText = result.total.toString()
                                                if (target.status == Status.DONE) {
                                                    progressText = result.total.toString()
                                                }
                                            }
                                            if (!result.coverUrl.isNullOrBlank()) coverUrl = result.coverUrl
                                            Toast.makeText(context, "Updated from online match", Toast.LENGTH_SHORT).show()
                                            refreshCandidates = null
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverImage(
                                        url = result.coverUrl,
                                        title = result.title,
                                        modifier = Modifier.size(width = 40.dp, height = 58.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(result.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            buildString {
                                                append(result.type.label)
                                                result.year?.let { append(" • $it") }
                                                if (result.total > 0) append(" • ${result.total} ${result.type.progressNoun}")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { refreshCandidates = null }) { Text("Cancel") }
                }
            )
        }
    }

    if (showDupConfirm) {
        AlertDialog(
            onDismissRequest = { showDupConfirm = false },
            title = { Text("Similar title exists") },
            text = { Text("“$dupTitle” is already in your list (${type.label}). Save this as a separate entry anyway?") },
            confirmButton = {
                TextButton(onClick = {
                    showDupConfirm = false
                    saveManual(force = true)
                }) { Text("Save anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showDupConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete “${existing.title}”") },
            text = { Text("This removes it from your list. This can't be undone (unless you have a backup).") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(existing.id)
                    showDeleteConfirm = false
                    onDone()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private fun looseKey(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

private fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

private fun parseDate(text: String): Long? = runCatching {
    LocalDate.parse(text.trim()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

@Composable
private fun SearchResultRow(result: SearchResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(
            url = result.coverUrl,
            title = result.title,
            modifier = Modifier.size(width = 46.dp, height = 68.dp).clip(RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(result.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(result.type.label)
                    result.year?.let { append(" • $it") }
                    if (result.total > 0) append(" • ${result.total} ${result.type.progressNoun}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (result.synopsis.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    result.synopsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("Add +", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    }
}
