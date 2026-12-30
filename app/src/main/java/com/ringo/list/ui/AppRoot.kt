package com.ringo.list.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ringo.list.data.EntryItem

sealed interface Screen {
    data object Home : Screen
    data class Edit(val entryId: String?) : Screen
    data object Settings : Screen
}

@Composable
fun AppRoot(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

    BackHandler(enabled = screen !is Screen.Home) {
        screen = Screen.Home
    }

    when (val s = screen) {
        is Screen.Home -> HomeScreen(
            vm = vm,
            state = state,
            onOpen = { entry -> screen = Screen.Edit(entry.id) },
            onAdd = { screen = Screen.Edit(null) },
            onSettings = { screen = Screen.Settings }
        )
        is Screen.Edit -> {
            val existing: EntryItem? = s.entryId?.let { id -> state.entries.firstOrNull { it.id == id } }
            EditScreen(
                vm = vm,
                state = state,
                existing = existing,
                onDone = { screen = Screen.Home }
            )
        }
        is Screen.Settings -> SettingsScreen(
            vm = vm,
            state = state,
            onBack = { screen = Screen.Home }
        )
    }
}
