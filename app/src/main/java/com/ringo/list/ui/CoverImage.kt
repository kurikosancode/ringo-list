package com.ringo.list.ui

import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.ringo.list.data.SearchApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private object CoverMemoryCache {
    private val map = mutableMapOf<String, ImageBitmap?>()
    @Synchronized fun get(url: String): ImageBitmap? = map[url]
    @Synchronized fun put(url: String, bmp: ImageBitmap?) { map[url] = bmp }
    @Synchronized fun contains(url: String): Boolean = map.containsKey(url)
}

private object CoverDiskCache {
    private fun dir(context: Context): File =
        File(context.cacheDir, "covers").apply { mkdirs() }

    private fun fileFor(context: Context, url: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir(context), hash)
    }

    fun read(context: Context, url: String): ByteArray? = runCatching {
        val f = fileFor(context, url)
        if (f.exists() && f.length() > 0) f.readBytes() else null
    }.getOrNull()

    fun write(context: Context, url: String, bytes: ByteArray) {
        runCatching { fileFor(context, url).writeBytes(bytes) }
    }
}

/** Decodes with a power-of-two sample size so huge covers don't blow memory in grids. */
private fun decodeSampled(bytes: ByteArray, maxDim: Int = 900): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
}

/** Loads a cover: memory cache → disk cache → network. Letter placeholder on failure. */
@Composable
fun CoverImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center
) {
    val context = LocalContext.current.applicationContext
    var bitmap by remember(url) { mutableStateOf(url?.let { CoverMemoryCache.get(it) }) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank() || bitmap != null || CoverMemoryCache.contains(url)) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            val bytes = CoverDiskCache.read(context, url)
                ?: SearchApi.fetchCover(url)?.also { CoverDiskCache.write(context, url, it) }
            bytes?.let { raw -> runCatching { decodeSampled(raw) }.getOrNull() }
        }
        CoverMemoryCache.put(url, decoded)
        bitmap = decoded
    }
    // Placeholder tint hashed from the title so letter tiles aren't all the same beige.
    val placeholderColors = listOf(
        androidx.compose.ui.graphics.Color(0xFFF6D9D9),
        androidx.compose.ui.graphics.Color(0xFFDCEBD9),
        androidx.compose.ui.graphics.Color(0xFFD9E4F5),
        androidx.compose.ui.graphics.Color(0xFFF5EAD9),
        androidx.compose.ui.graphics.Color(0xFFE7DFF5),
        androidx.compose.ui.graphics.Color(0xFFD9F0ED)
    )
    val placeholderColor = placeholderColors[
        kotlin.math.abs(title.lowercase().hashCode()) % placeholderColors.size
    ]
    Box(
        modifier = modifier.background(
            if (bitmap == null) placeholderColor else MaterialTheme.colorScheme.surfaceVariant
        ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = alignment
            )
        } else {
            Text(
                text = title.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color(0xFF55484B)
            )
        }
    }
}
