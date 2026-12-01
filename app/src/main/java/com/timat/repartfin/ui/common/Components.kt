package com.timat.repartfin.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.BoxWithConstraints
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE)

fun YearMonth.displayName(): String =
    format(MonthFormatter).replaceFirstChar { it.titlecase(Locale.FRANCE) }

fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}

@Composable
fun AccountBadge(accountType: String, modifier: Modifier = Modifier) {
    val isPea = accountType == "PEA"
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = if (isPea) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = accountType,
            style = MaterialTheme.typography.labelSmall,
            color = if (isPea) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * Horizontal bar: filled part = [valueBps], thin marker = [targetBps]. Scale is 0..max(value, target)
 * rounded up so small lines stay readable.
 */
@Composable
fun AllocationBar(
    valueBps: Int,
    targetBps: Int,
    modifier: Modifier = Modifier,
    scaleBps: Int = 10_000,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val fillColor = MaterialTheme.colorScheme.primary
    val markerColor = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(trackColor),
    ) {
        val fraction = (valueBps.toFloat() / scaleBps).coerceIn(0f, 1f)
        val targetFraction = (targetBps.toFloat() / scaleBps).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(RoundedCornerShape(4.dp))
                .background(fillColor),
        )
        val markerOffset = with(LocalDensity.current) { (maxWidth.toPx() * targetFraction).toDp() - 1.dp }
        Box(
            Modifier
                .offset(x = markerOffset.coerceAtLeast(0.dp))
                .width(2.dp)
                .fillMaxHeight()
                .background(markerColor),
        )
    }
}
