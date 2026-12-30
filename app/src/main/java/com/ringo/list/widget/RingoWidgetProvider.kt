package com.ringo.list.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ringo.list.MainActivity
import com.ringo.list.R
import com.ringo.list.data.EntryRepository
import com.ringo.list.data.RepoHolder
import com.ringo.list.data.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RingoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = runCatching { RepoHolder.repo }.getOrElse { EntryRepository(context) }
                val state = repo.awaitLoaded()
                val pick = state.entries.filter { it.status == Status.WATCHING }
                    .maxByOrNull { it.updatedAt }
                    ?: state.entries.filter { it.status == Status.WANT }.randomOrNull()
                    ?: state.entries.filter { it.favorite }.randomOrNull()
                val title = pick?.title ?: "Tap + to add a title"
                val subtitle = if (pick == null) {
                    "Your list is empty"
                } else {
                    val want = state.entries.count { it.status == Status.WANT }
                    "${pick.type.label} • ${pick.status.label} · ${state.entries.size} titles · $want to watch"
                }
                for (id in appWidgetIds) {
                    manager.updateAppWidget(id, buildViews(context, title, subtitle))
                }
            } catch (_: Exception) {
                // Leave the widget as-is on failure; it'll refresh on the next period.
            } finally {
                pending.finish()
            }
        }
    }

    private fun buildViews(context: Context, title: String, subtitle: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_ringo)
        views.setTextViewText(R.id.widget_pick, title)
        views.setTextViewText(R.id.widget_sub, subtitle)
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
        return views
    }
}
