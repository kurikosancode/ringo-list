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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ringo.list.data.AppState
import com.ringo.list.data.EntryItem
import com.ringo.list.data.EntryType
import com.ringo.list.data.SortMode
import com.ringo.list.data.Status
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SEED_BASE_TS = 1700000000000L
private val GOLD = Color(0xFFF2A93B)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    var query by remember { mutableStateOf("") }

    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkDelete by remember { mutableStateOf(false) }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }
    fun toggleSelected(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    BackHandler(enabled = selecting) { exitSelection() }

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
    val tabs = listOf(null) + Status.values().toList()
    val selectedIndex = tabs.indexOf(tab).coerceAtLeast(0)
    val noFilters = tab == null && typeFilter == null && !favOnly && tagFilter == null && query.isBlank()

    val filtered = remember(state.entries, tab, typeFilter, favOnly, tagFilter, query, state.sortMode) {
        val q = query.trim()
        val base = state.entries.filter { e ->
            (tab == null || e.status == tab) &&
                (typeFilter == null || e.type == typeFilter) &&
                (!favOnly || e.favorite) &&
                (tagFilter == null || tagFilter in e.tags) &&
                (q.isEmpty() || e.title.contains(q, ignoreCase = true) || e.note.contains(q, ignoreCase = true) ||
                    e.tags.any { it.contains(q, ignoreCase = true) })
        }
        when (state.sortMode) {
            // Recommended (▲) titles first, then most recently updated.
            SortMode.UPDATED -> base.sortedWith(
                compareByDescending<EntryItem> { it.favorite }.thenByDescending { it.updatedAt }
            )
            SortMode.TITLE -> base.sortedBy { it.title.lowercase() }
            SortMode.RATING -> base.sortedWith(compareByDescending<EntryItem> { it.rating }.thenByDescending { it.updatedAt })
            SortMode.PROGRESS -> base.sortedByDescending { it.progressFraction }
            SortMode.FINISHED -> base.sortedWith(
                compareByDescending<EntryItem> { it.favorite }
                    .thenByDescending { it.finishedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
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

    val context = LocalContext.current
    var pick by remember { mutableStateOf<EntryItem?>(null) }
    fun choosePick(excludeId: String? = null) {
        val pool = state.entries.filter { it.status == Status.WANT && it.id != excludeId }
        when {
            state.entries.none { it.status == Status.WANT } ->
                Toast.makeText(context, "Nothing in Want to pick from", Toast.LENGTH_SHORT).show()
            pool.isNotEmpty() -> pick = pool.random()
        }
    }

    fun handleTap(entry: EntryItem) {
        if (selecting) toggleSelected(entry.id) else onOpen(entry)
    }

    val selectedEntries = state.entries.filter { it.id in selectedIds }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${selectedIds.size} selected", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = ::exitSelection) {
                            Icon(Icons.Filled.Close, contentDescription = "Close selection")
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                selectedEntries.forEach { vm.setStatus(it.id, Status.DONE) }
                                exitSelection()
                            },
                            enabled = selectedIds.isNotEmpty()
                        ) { Text("Done") }
                        TextButton(
                            onClick = {
                                val target = !selectedEntries.all { it.favorite }
                                selectedEntries.forEach { vm.setFavorite(it.id, target) }
                                exitSelection()
                            },
                            enabled = selectedIds.isNotEmpty()
                        ) { Text("▲") }
                        TextButton(
                            onClick = {
                                selectedEntries.forEach { vm.setStatus(it.id, Status.DROPPED) }
                                exitSelection()
                            },
                            enabled = selectedIds.isNotEmpty()
                        ) { Text("Drop") }
                        TextButton(
                            onClick = { showBulkDelete = true },
                            enabled = selectedIds.isNotEmpty()
                        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("Ringo List", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "${state.entries.size} titles",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    }
                )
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
            ScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 12.dp) {
                tabs.forEach { st ->
                    val label = if (st == null) "All (${state.entries.size})" else "${st.label} (${counts[st] ?: 0})"
                    Tab(selected = tab == st, onClick = { tab = st }, text = { Text(label, maxLines = 1) })
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = typeFilter == null,
                    onClick = { typeFilter = null },
                    label = { Text("All types (${state.entries.size})") }
                )
                FilterChip(
                    selected = favOnly,
                    onClick = { favOnly = !favOnly },
                    label = { Text("▲ Recommended (${state.entries.count { it.favorite }})") }
                )
                EntryType.values().filter { (typeCounts[it] ?: 0) > 0 }.forEach { t ->
                    FilterChip(
                        selected = typeFilter == t,
                        onClick = { typeFilter = t },
                        label = { Text("${t.label} (${typeCounts[t] ?: 0})") }
                    )
                }
            }

            if (tagCounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tagCounts.take(20).forEach { (tag, count) ->
                        FilterChip(
                            selected = tagFilter == tag,
                            onClick = { tagFilter = if (tagFilter == tag) null else tag },
                            label = { Text("#$tag ($count)") }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Search your list") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SortMenu(current = state.sortMode, onPick = { vm.setSortMode(it) })
                Spacer(Modifier.weight(1f))
                if (!selecting) {
                    TextButton(onClick = { selecting = true }) { Text("Select") }
                }
                TextButton(onClick = { vm.setGridView(!state.gridView) }) {
                    Text(if (state.gridView) "List" else "Grid")
                }
                if (!selecting) {
                    TextButton(onClick = { choosePick() }) {
                        Text("Pick for me", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (continueEntries.isNotEmpty()) {
                Shelf(
                    title = "Continue watching",
                    entries = continueEntries,
                    selecting = selecting,
                    selectedIds = selectedIds,
                    onTap = ::handleTap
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
                    columns = GridCells.Fixed(3),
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
                    vm.setStatus(picked.id, Status.WATCHING)
                    pick = null
                }) { Text("Start watching") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { choosePick(excludeId = picked.id) }) { Text("Pick another") }
                    TextButton(onClick = { pick = null }) { Text("Close") }
                }
            }
        )
    }

    if (showBulkDelete) {
        AlertDialog(
            onDismissRequest = { showBulkDelete = false },
            title = { Text("Delete ${selectedIds.size} titles?") },
            text = { Text("This removes the selected titles from your list. This can't be undone (unless you have a backup).") },
            confirmButton = {
                TextButton(onClick = {
                    selectedIds.forEach { vm.delete(it) }
                    showBulkDelete = false
                    exitSelection()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDelete = false }) { Text("Cancel") }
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
    onTap: (EntryItem) -> Unit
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
                    CoverImage(
                        url = entry.coverUrl,
                        title = entry.title,
                        modifier = Modifier.size(width = 42.dp, height = 62.dp).clip(RoundedCornerShape(8.dp))
                    )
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
                            else entry.progressText(),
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

@Composable
private fun SortMenu(current: SortMode, onPick: (SortMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text("Sort: ${current.label}", maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMode.values().forEach { mode ->
                DropdownMenuItem(
                    text = { Text(if (mode == current) "✓ ${mode.label}" else mode.label) },
                    onClick = {
                        onPick(mode)
                        expanded = false
                    }
                )
            }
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
    onEdit: () -> Unit
) {
    val noun = if (entry.type.isReadType) "chapter" else "episode"
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (showIncrement) {
            DropdownMenuItem(
                text = { Text(if (entry.type == EntryType.MOVIE) "Mark watched" else "+1 $noun (${entry.progressText()})") },
                onClick = { onIncrement(); onDismiss() }
            )
        }
        DropdownMenuItem(
            text = { Text(if (entry.favorite) "Remove ▲ Recommended" else "Mark ▲ Recommended") },
            onClick = { onToggleFavorite(); onDismiss() }
        )
        if (entry.status != Status.WATCHING) {
            DropdownMenuItem(
                text = { Text("Mark Watching") },
                onClick = { onSetStatus(Status.WATCHING); onDismiss() }
            )
        }
        if (entry.status != Status.DONE) {
            DropdownMenuItem(
                text = { Text("Mark Done") },
                onClick = { onSetStatus(Status.DONE); onDismiss() }
            )
        }
        if (entry.status != Status.DROPPED) {
            DropdownMenuItem(
                text = { Text("Drop") },
                onClick = { onSetStatus(Status.DROPPED); onDismiss() }
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Edit details") },
            onClick = { onEdit(); onDismiss() }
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
    onEdit: () -> Unit
) {
    val showIncrement = !entry.isComplete && entry.status != Status.DROPPED && entry.status != Status.DONE
    var menuExpanded by remember(entry.id) { mutableStateOf(false) }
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
            CoverImage(
                url = entry.coverUrl,
                title = entry.title,
                modifier = Modifier.size(width = 52.dp, height = 76.dp).clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (entry.favorite) {
                        Text("▲", color = GOLD, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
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
                        .clickable(onClick = onIncrement),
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
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .clip(RoundedCornerShape(bottomEnd = 8.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text("▲", color = GOLD, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    }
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
                modifier = Modifier.height(38.dp)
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
            onEdit = onEdit
        )
    }
}
