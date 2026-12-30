package com.ringo.list.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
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

@OptIn(ExperimentalMaterial3Api::class)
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
    var query by remember { mutableStateOf("") }

    val counts = remember(state.entries) {
        Status.values().associateWith { st -> state.entries.count { it.status == st } }
    }
    val tabs = listOf(null) + Status.values().toList()
    val selectedIndex = tabs.indexOf(tab).coerceAtLeast(0)

    val typeCounts = remember(state.entries) {
        EntryType.values().associateWith { t -> state.entries.count { it.type == t } }
    }

    val filtered = remember(state.entries, tab, typeFilter, favOnly, query, state.sortMode) {
        val q = query.trim()
        val base = state.entries.filter { e ->
            (tab == null || e.status == tab) &&
                (typeFilter == null || e.type == typeFilter) &&
                (!favOnly || e.favorite) &&
                (q.isEmpty() || e.title.contains(q, ignoreCase = true) || e.note.contains(q, ignoreCase = true))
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

    Scaffold(
        topBar = {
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
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add title")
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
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

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Search your list") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SortMenu(current = state.sortMode, onPick = { vm.setSortMode(it) })
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { choosePick() }) {
                    Text("Pick for me", fontWeight = FontWeight.SemiBold)
                }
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
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        EntryRow(
                            entry = entry,
                            onClick = { onOpen(entry) },
                            onIncrement = { vm.incrementProgress(entry.id) }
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
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        buildString {
                            append(picked.type.label)
                            picked.year?.let { append(" • $it") }
                            append(" • ${picked.status.label}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    val blurb = picked.synopsis.ifBlank { picked.note }
                    if (blurb.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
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
private fun EntryRow(entry: EntryItem, onClick: () -> Unit, onIncrement: () -> Unit) {
    val showIncrement = !entry.isComplete && entry.status != Status.DROPPED && entry.status != Status.DONE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(
            url = entry.coverUrl,
            title = entry.title,
            modifier = Modifier.size(width = 52.dp, height = 76.dp).clip(RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.favorite) {
                    Text(
                        "▲",
                        color = androidx.compose.ui.graphics.Color(0xFFF2A93B),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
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
        }
        if (showIncrement) {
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
}
