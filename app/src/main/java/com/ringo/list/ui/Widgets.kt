package com.ringo.list.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun StarRow(rating: Int, small: Boolean = false) {
    if (rating <= 0) return
    Row {
        repeat(5) { i ->
            Text(
                text = if (i < rating) "★" else "☆",
                fontSize = if (small) 13.sp else 16.sp,
                color = if (i < rating) Color(0xFFF2A93B) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Tappable 0-5 star picker used in the edit form. Tapping the current rating clears it. */
@Composable
fun StarPicker(rating: Int, onPick: (Int) -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        repeat(5) { i ->
            val value = i + 1
            Text(
                text = if (i < rating) "★" else "☆",
                fontSize = 30.sp,
                color = if (i < rating) Color(0xFFF2A93B) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(40.dp)
                    .clickable {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onPick(if (rating == value) 0 else value)
                    }
                    .padding(top = 2.dp)
            )
        }
    }
}
