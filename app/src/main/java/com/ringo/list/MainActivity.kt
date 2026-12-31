package com.ringo.list

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ringo.list.ui.AppRoot
import com.ringo.list.ui.MainViewModel
import com.ringo.list.ui.RingoTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds text shared into the app ("Add to Ringo List" share-sheet target). */
object ShareHolder {
    val text = MutableStateFlow<String?>(null)
    fun offer(value: String?) {
        val cleaned = value?.trim()?.take(500)
        if (!cleaned.isNullOrBlank()) text.value = cleaned
    }
    fun clear() { text.value = null }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent {
            val vm: MainViewModel = viewModel()
            RingoTheme {
                AppRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            ShareHolder.offer(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }
}
