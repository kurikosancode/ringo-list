package com.ringo.list.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.SortMode
import com.ringo.list.data.Status
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SEED_BASE_TS = 1700000000000L
private val GOLD = Color(0xFFF2A93B)

/** Small dark circle with the ▲ mark, overlaid on a cover's top-left corner. */
@Composable
private fun FavoriteBadge(modifier: Modifier = Modifier, size: Dp, fontSize: TextUnit) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "▲",
            color = GOLD,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: MainViewModel,
    state: AppState,
    onOpen: (EntryItem) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit
) {
    var tab by remember { mutableStateOf<Status?>(null) } // null = All
    var typeFilter by remember { mutableStateOf<EntryType?>(null) } // null = All types
    var favOnly by remember { mutableStateOf(false) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var genreFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchOpen by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }

    val snackbarHostState = remember { SnackbarHostState() }
    val undoScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    fun showUndo(message: String, onUndo: () -> Unit) {
        undoScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) onUndo()
        }
    }
    fun dropWithUndo(entry: EntryItem) {
        val snapshot = listOf(entry)
        vm.setStatus(entry.id, Status.DROPPED)
        showUndo("Dropped “${entry.title}”") { vm.restoreEntries(snapshot) }
    }
    fun deleteWithUndo(entry: EntryItem) {
        val snapshot = listOf(entry)
        vm.delete(entry.id)
        showUndo("Deleted “${entry.title}”") { vm.restoreEntries(snapshot) }
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }
    fun toggleSelected(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    BackHandler(enabled = selecting) { exitSelection() }
    BackHandler(enabled = searchOpen && !selecting) {
        searchOpen = false
        query = ""
    }
    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocus.requestFocus()
    }

    val counts = remember(state.entries) {
        Status.values().associateWith { st -> state.entries.count { it.status == st } }
    }
    val typeCounts = remember(state.entries) {
        EntryType.values().associateWith { t -> state.entries.count { it.type == t } }
    }
    val tagCounts = remember(state.entries) {
        state.entries.flatMap { it.tags }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
    }
    val genreCounts = remember(state.entries) {
        state.entries.flatMap { it.genres }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
    }
    val noFilters = tab == null && typeFilter == null && !favOnly && tagFilter == null && genreFilter == null && query.isBlank()

    val filtered = remember(state.entries, tab, typeFilter, favOnly, tagFilter, genreFilter, query, state.sortMode) {
        val q = query.trim()
        val base = state.entries.filter { e ->
            (tab == null || e.status == tab) &&
                (typeFilter == null || e.type == typeFilter) &&
                (!favOnly || e.favorite) &&
                (tagFilter == null || tagFilter in e.tags) &&
                (genreFilter == null || genreFilter in e.genres) &&
                (q.isEmpty() || e.title.contains(q, ignoreCase = true) || e.note.contains(q, ignoreCase = true) ||
                    e.tags.any { it.contains(q, ignoreCase = true) } ||
                    e.genres.any { it.contains(q, ignoreCase = true) })
        }
        when (state.sortMode) {
            // Pure recency — NOT favorites-first, so equal-timestamp seed entries
            // keep the user's original sequential list order.
            SortMode.UPDATED -> base.sortedByDescending { it.updatedAt }
            SortMode.TITLE -> base.sortedBy { it.title.lowercase() }
            SortMode.RATING -> base.sortedWith(compareByDescending<EntryItem> { it.rating }.thenByDescending { it.updatedAt })
            SortMode.PROGRESS -> base.sortedByDescending { it.progressFraction }
            SortMode.FINISHED -> base.sortedWith(
                compareByDescending<EntryItem> { it.finishedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
            SortMode.LEAST_REMAINING -> base.sortedWith(
                compareBy<EntryItem> { if (it.total > 0) it.total - it.progress else Int.MAX_VALUE }
                    .thenByDescending { it.favorite }
                    .thenByDescending { it.updatedAt }
            )
            SortMode.YEAR -> base.sortedWith(
                compareByDescending<EntryItem> { it.year ?: 0 }
                    .thenBy { it.title.lowercase() }
            )
            // Original list position (the user's numbered sequence), immune to edit timestamps.
            SortMode.MY_ORDER -> {
                val orderIndex = state.entries.withIndex().associate { (i, e) -> e.id to i }
                base.sortedBy { orderIndex[it.id] ?: Int.MAX_VALUE }
            }
        }
    }

    val continueEntries = remember(state.entries, noFilters) {
        if (!noFilters) emptyList()
        else state.entries.filter { it.status == Status.WATCHING }
            .sortedByDescending { it.updatedAt }.take(12)
    }
    val recentEntries = remember(state.entries, noFilters) {
        if (!noFilters) emptyList()
        else state.entries.filter { it.createdAt != SEED_BASE_TS }
            .sortedByDescending { it.createdAt }.take(12)
    }
    val finishedEntries = remember(state.entries, noFilters) {
        if (!noFilters) emptyList()
        else state.entries.filter { it.finishedAt != null }
            .sortedByDescending { it.finishedAt }.take(12)
    }
    val searchSuggestions = remember(state.entries, query) {
        val q = query.trim()
        if (q.length < 2) emptyList()
        else state.entries.map { it.title }
            .filter { it.contains(q, ignoreCase = true) }
            .distinct().sorted().take(6)
    }

    val context = LocalContext.current
    var pick by remember { mutableStateOf<EntryItem?>(null) }
    fun choosePick(excludeId: String? = null) {
        // Respect current filters: Done/Watching tabs pick from that tab (rewatch/continue),
        // otherwise pick from Want within the filtered list.
        val poolAll = if (tab == Status.DONE || tab == Status.WATCHING) filtered
            else filtered.filter { it.status == Status.WANT }
        val pool = poolAll.filter { it.id != excludeId }
        if (pool.isEmpty()) {
            Toast.makeText(context, "Nothing to pick in this view", Toast.LENGTH_SHORT).show()
        } else {
            pick = pool.random()
        }
    }

    fun handleTap(entry: EntryItem) {
        if (selecting) toggleSelected(entry.id) else onOpen(entry)
    }

    val selectedEntries = state.entries.filter { it.id in selectedIds }

    fun bulkDropWithUndo() {
        val snapshot = selectedEntries.toList()
        if (snapshot.isEmpty()) return
        snapshot.forEach { vm.setStatus(it.id, Status.DROPPED) }
        exitSelection()
        showUndo("Dropped ${snapshot.size} titles") { vm.restoreEntries(snapshot) }
    }
    fun bulkDeleteWithUndo() {
        val snapshot = selectedEntries.toList()
        if (snapshot.isEmpty()) return
        snapshot.forEach { vm.delete(it.id) }
        exitSelection()
        showUndo("Deleted ${snapshot.size} titles") { vm.restoreEntries(snapshot) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            // Compact single-row header to maximise list space.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .height(50.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selecting) {
                    IconButton(onClick = ::exitSelection) {
                        Icon(Icons.Filled.Close, contentDescription = "Close selection")
                    }
                    Text(
                        "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            selectedEntries.forEach { vm.setStatus(it.id, Status.DONE) }
                            exitSelection()
                        },
                        enabled = selectedIds.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text("Done") }
                    TextButton(
                        onClick = {
                            val target = !selectedEntries.all { it.favorite }
                            selectedEntries.forEach { vm.setFavorite(it.id, target) }
                            exitSelection()
                        },
                        enabled = selectedIds.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text("▲") }
                    TextButton(
                        onClick = { bulkDropWithUndo() },
                        enabled = selectedIds.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text("Drop") }
                    TextButton(
                        onClick = { bulkDeleteWithUndo() },
                        enabled = selectedIds.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                } else if (searchOpen) {
                    IconButton(
                        onClick = {
                            searchOpen = false
                            query = ""
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f).focusRequester(searchFocus),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            decorationBox = { inner ->
                                Box {
                                    if (query.isEmpty()) {
                                        Text(
                                            "Search your list",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                } else {
                    Text(
                        "Ringo List",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    OverflowMenu(
                        currentSort = state.sortMode,
                        gridView = state.gridView,
                        onToggleGrid = { vm.setGridView(!state.gridView) },
                        onPickSort = { vm.setSortMode(it) },
                        onSelect = { selecting = true },
                        onPick = { choosePick() }
                    )
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selecting) {
                androidx.compose.material3.FloatingActionButton(onClick = onAdd) {
                    Icon(Icons.Filled.Add, contentDescription = "Add title")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // One compact chip row: status filters | favourite/type filters.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = tab == null,
                    onClick = { tab = null },
                    label = { Text("All (${state.entries.size})") }
                )
                Status.values().forEach { st ->
                    FilterChip(
                        selected = tab == st,
                        onClick = { tab = st },
                        label = { Text("${st.label} (${counts[st] ?: 0})") }
                    )
                }
                Box(
                    Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                FilterChip(
                    selected = favOnly,
                    onClick = { favOnly = !favOnly },
                    label = { Text("▲ Recommended (${state.entries.count { it.favorite }})") }
                )
                FilterChip(
                    selected = typeFilter == null,
                    onClick = { typeFilter = null },
                    label = { Text("All types (${state.entries.size})") }
                )
                EntryType.values().filter { (typeCounts[it] ?: 0) > 0 }.forEach { t ->
                    FilterChip(
                        selected = typeFilter == t,
                        onClick = { typeFilter = t },
                        label = { Text("${t.label} (${typeCounts[t] ?: 0})") }
                    )
                }
            }

            if (searchOpen && searchSuggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    searchSuggestions.forEach { title ->
                        FilterChip(
                            selected = false,
                            onClick = { query = title },
                            label = { Text(title) }
                        )
                    }
                }
            }

            if (genreCounts.isNotEmpty() || tagCounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    genreCounts.take(20).forEach { (genre, count) ->
                        FilterChip(
                            selected = genreFilter == genre,
                            onClick = { genreFilter = if (genreFilter == genre) null else genre },
                            label = { Text("$genre ($count)") }
                        )
                    }
                    tagCounts.take(20).forEach { (tag, count) ->
                        FilterChip(
                            selected = tagFilter == tag,
                            onClick = { tagFilter = if (tagFilter == tag) null else tag },
                            label = { Text("#$tag ($count)") }
                        )
                    }
                }
            }

            if (continueEntries.isNotEmpty()) {
                Shelf(
                    title = "Continue watching",
                    entries = continueEntries,
                    selecting = selecting,
                    selectedIds = selectedIds,
                    onTap = ::handleTap,
                    subtext = { e -> if (e.total > e.progress) "${e.total - e.progress} left" else e.progressText() }
                )
            }
            if (finishedEntries.size >= 2) {
                Shelf(
                    title = "Recently finished",
                    entries = finishedEntries,
                    selecting = selecting,
                    selectedIds = selectedIds,
                    onTap = ::handleTap,
                    subtext = { e ->
                        e.finishedAt?.let { "Finished ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it))}" }
                            ?: e.progressText()
                    }
                )
            }
            if (recentEntries.isNotEmpty()) {
                Shelf(
                    title = "Recently added",
                    entries = recentEntries,
                    selecting = selecting,
                    selectedIds = selectedIds,
                    onTap = ::handleTap
                )
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.AutoMirrored.Filled.List,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (state.entries.isEmpty()) "Your list is empty.\nTap + to add your first anime, show or manga."
                            else "Nothing here matches.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (state.gridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 110.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    gridItems(filtered, key = { it.id }) { entry ->
                        GridCard(
                            entry = entry,
                            selecting = selecting,
                            selected = entry.id in selectedIds,
                            onTap = { handleTap(entry) },
                            onToggleSelect = { toggleSelected(entry.id) },
                            onIncrement = { vm.incrementProgress(entry.id) },
                            onToggleFavorite = { vm.setFavorite(entry.id, !entry.favorite) },
                            onSetStatus = { vm.setStatus(entry.id, it) },
                            onDrop = { dropWithUndo(entry) },
                            onComplete = { vm.completeEntry(entry.id) },
                            onDelete = { deleteWithUndo(entry) },
                            onEdit = { onOpen(entry) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        EntryRow(
                            entry = entry,
                            selecting = selecting,
                            selected = entry.id in selectedIds,
                            onTap = { handleTap(entry) },
                            onToggleSelect = { toggleSelected(entry.id) },
                            onIncrement = { vm.incrementProgress(entry.id) },
                            onToggleFavorite = { vm.setFavorite(entry.id, !entry.favorite) },
                            onSetStatus = { vm.setStatus(entry.id, it) },
                            onDrop = { dropWithUndo(entry) },
                            onComplete = { vm.completeEntry(entry.id) },
                            onDelete = { deleteWithUndo(entry) },
                            onEdit = { onOpen(entry) }
                        )
                    }
                }
            }
        }
    }

    pick?.let { picked ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text("How about this?", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CoverImage(
                        url = picked.coverUrl,
                        title = picked.title,
                        modifier = Modifier.size(width = 104.dp, height = 152.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        picked.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        buildString {
                            append(picked.type.label)
                            picked.year?.let { append(" • $it") }
                            append(" • ${picked.status.label}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    val blurb = picked.synopsis.ifBlank { picked.note }
                    if (blurb.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    when (picked.status) {
                        Status.DONE -> vm.startRewatch(picked.id)
                        Status.WATCHING -> onOpen(picked)
                        Status.DROPPED -> vm.setStatus(picked.id, Status.WANT)
                        Status.WANT -> vm.setStatus(picked.id, Status.WATCHING)
                    }
                    pick = null
                }) {
                    Text(
                        when (picked.status) {
                            Status.DONE -> "Start rewatch"
                            Status.WATCHING -> "Continue"
                            Status.DROPPED -> "Move to Want"
                            Status.WANT -> "Start watching"
                        }
                    )
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { choosePick(excludeId = picked.id) }) { Text("Pick another") }
                    TextButton(onClick = { pick = null }) { Text("Close") }
                }
            }
        )
    }

}

@Composable
private fun Shelf(
    title: String,
    entries: List<EntryItem>,
    selecting: Boolean,
    selectedIds: Set<String>,
    onTap: (EntryItem) -> Unit,
    subtext: (EntryItem) -> String = { it.progressText() }
) {
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(entries, key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .width(204.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .clickable { onTap(entry) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        CoverImage(
                            url = entry.coverUrl,
                            title = entry.title,
                            modifier = Modifier.size(width = 42.dp, height = 62.dp).clip(RoundedCornerShape(8.dp))
                        )
                        if (entry.favorite) {
                            FavoriteBadge(
                                modifier = Modifier.align(Alignment.TopStart).padding(2.dp),
                                size = 16.dp,
                                fontSize = 9.sp
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (selecting && entry.id in selectedIds) "Selected"
                            else subtext(entry),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Header overflow menu: sort modes, view toggle, multi-select entry point, and Pick-for-me. */
@Composable
private fun OverflowMenu(
    currentSort: SortMode,
    gridView: Boolean,
    onToggleGrid: () -> Unit,
    onPickSort: (SortMode) -> Unit,
    onSelect: () -> Unit,
    onPick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMode.values().forEach { mode ->
                DropdownMenuItem(
                    text = { Text(if (mode == currentSort) "✓ Sort: ${mode.label}" else "Sort: ${mode.label}") },
                    onClick = {
                        onPickSort(mode)
                        expanded = false
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (gridView) "List view" else "Grid view") },
                onClick = {
                    onToggleGrid()
                    expanded = false
                }
            )
            DropdownMenuItem(
                text = { Text("Select titles") },
                onClick = {
                    onSelect()
                    expanded = false
                }
            )
            DropdownMenuItem(
                text = { Text("Pick for me") },
                onClick = {
                    onPick()
                    expanded = false
                }
            )
        }
    }
}

@Composable
private fun EntryActionsMenu(
    expanded: Boolean,
    entry: EntryItem,
    showIncrement: Boolean,
    onDismiss: () -> Unit,
    onIncrement: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetStatus: (Status) -> Unit,
    onDrop: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit
) {
    val noun = if (entry.type.isReadType) "chapter" else "episode"
    val haptic = LocalHapticFeedback.current
    fun act(block: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        block()
        onDismiss()
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (showIncrement) {
            DropdownMenuItem(
                text = { Text(if (entry.type == EntryType.MOVIE) "Mark watched" else "+1 $noun (${entry.progressText()})") },
                onClick = { act(onIncrement) }
            )
        }
        DropdownMenuItem(
            text = { Text(if (entry.favorite) "Remove ▲ Recommended" else "Mark ▲ Recommended") },
            onClick = { act(onToggleFavorite) }
        )
        if (entry.status != Status.WATCHING) {
            DropdownMenuItem(
                text = { Text("Mark Watching") },
                onClick = { act { onSetStatus(Status.WATCHING) } }
            )
        }
        if (entry.status != Status.DONE) {
            DropdownMenuItem(
                text = { Text("Mark Done") },
                onClick = { act { onSetStatus(Status.DONE) } }
            )
        }
        if (entry.total > 0 && !entry.isComplete) {
            DropdownMenuItem(
                text = { Text(if (entry.type.isReadType) "Mark all read" else "Mark all watched") },
                onClick = { act(onComplete) }
            )
        }
        if (entry.status != Status.DROPPED) {
            DropdownMenuItem(
                text = { Text("Drop") },
                onClick = { act(onDrop) }
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Edit details") },
            onClick = { act(onEdit) }
        )
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            onClick = { act(onDelete) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: EntryItem,
    selecting: Boolean,
    selected: Boolean,
    onTap: () -> Unit,
    onToggleSelect: () -> Unit,
    onIncrement: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetStatus: (Status) -> Unit,
    onDrop: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit
) {
    val showIncrement = !entry.isComplete && entry.status != Status.DROPPED && entry.status != Status.DONE
    var menuExpanded by remember(entry.id) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = onTap,
                    onLongClick = { if (selecting) onToggleSelect() else menuExpanded = true }
                )
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
                Spacer(Modifier.width(2.dp))
            }
            Box {
                CoverImage(
                    url = entry.coverUrl,
                    title = entry.title,
                    modifier = Modifier.size(width = 52.dp, height = 76.dp).clip(RoundedCornerShape(8.dp))
                )
                if (entry.favorite) {
                    FavoriteBadge(
                        modifier = Modifier.align(Alignment.TopStart).padding(3.dp),
                        size = 18.dp,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(entry.type.label)
                        entry.year?.let { append(" • $it") }
                        append(" • ${entry.status.label}")
                        if (entry.rewatches > 0) append(" • Rewatch ×${entry.rewatches}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.rating > 0) {
                    Spacer(Modifier.height(2.dp))
                    StarRow(entry.rating, small = true)
                }
                if (entry.total > 0 || entry.progress > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { entry.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        entry.progressText(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                entry.finishedAt?.let { finished ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Finished ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(finished))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (entry.note.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (entry.tags.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.tags.joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (showIncrement && !selecting) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onIncrement()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Increment progress",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        EntryActionsMenu(
            expanded = menuExpanded,
            entry = entry,
            showIncrement = showIncrement && !selecting,
            onDismiss = { menuExpanded = false },
            onIncrement = onIncrement,
            onToggleFavorite = onToggleFavorite,
            onSetStatus = onSetStatus,
            onDrop = onDrop,
            onComplete = onComplete,
            onDelete = onDelete,
            onEdit = onEdit
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCard(
    entry: EntryItem,
    selecting: Boolean,
    selected: Boolean,
    onTap: () -> Unit,
    onToggleSelect: () -> Unit,
    onIncrement: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetStatus: (Status) -> Unit,
    onDrop: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit
) {
    val showIncrement = !entry.isComplete && entry.status != Status.DROPPED && entry.status != Status.DONE
    var menuExpanded by remember(entry.id) { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClick = onTap,
                    onLongClick = { if (selecting) onToggleSelect() else menuExpanded = true }
                )
                .padding(6.dp)
        ) {
            Box {
                CoverImage(
                    url = entry.coverUrl,
                    title = entry.title,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.68f).clip(RoundedCornerShape(8.dp))
                )
                if (entry.favorite) {
                    FavoriteBadge(
                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                        size = 20.dp,
                        fontSize = 11.sp
                    )
                }
                if (selecting && selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                entry.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(48.dp)
            )
            Text(
                "${entry.type.label} • ${entry.status.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.rating > 0) {
                Spacer(Modifier.height(2.dp))
                StarRow(entry.rating, small = true)
            }
            if (entry.total > 0 || entry.progress > 0) {
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { entry.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    entry.progressText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        EntryActionsMenu(
            expanded = menuExpanded,
            entry = entry,
            showIncrement = showIncrement && !selecting,
            onDismiss = { menuExpanded = false },
            onIncrement = onIncrement,
            onToggleFavorite = onToggleFavorite,
            onSetStatus = onSetStatus,
            onDrop = onDrop,
            onComplete = onComplete,
            onDelete = onDelete,
            onEdit = onEdit
        )
    }
}
