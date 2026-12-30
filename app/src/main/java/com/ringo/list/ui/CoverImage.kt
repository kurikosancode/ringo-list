package com.ringo.list.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import com.ringo.list.data.SearchApi

private object CoverCache {
    private val map = mutableMapOf<String, ImageBitmap?>()
    @Synchronized fun get(url: String): ImageBitmap? = map[url]
    @Synchronized fun put(url: String, bmp: ImageBitmap?) { map[url] = bmp }
    @Synchronized fun contains(url: String): Boolean = map.containsKey(url)
}

/** Loads a cover URL with a tiny in-memory cache; falls back to a letter placeholder. */
@Composable
fun CoverImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(url) { mutableStateOf(url?.let { CoverCache.get(it) }) }
    LaunchedEffect(url) {
        if (!url.isNullOrBlank() && bitmap == null && !CoverCache.contains(url)) {
            val bytes = SearchApi.fetchCover(url)
            val decoded = bytes?.let { raw ->
                runCatching { BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap() }.getOrNull()
            }
            CoverCache.put(url, decoded)
            bitmap = decoded
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                text = title.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
