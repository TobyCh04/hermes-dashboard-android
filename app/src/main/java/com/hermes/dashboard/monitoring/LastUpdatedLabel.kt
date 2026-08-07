package com.hermes.dashboard.monitoring

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun LastUpdatedLabel(
    state: MonitorUiState<*>,
    staleAfterMillis: Long,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val updatedAt = state.lastUpdatedMillis
    val stale = state.isStale(nowMillis, staleAfterMillis)
    val label = when {
        updatedAt == null && state.loading -> "Waiting for first update • Loading"
        updatedAt == null -> "Waiting for first update"
        else -> buildString {
            append("Updated ")
            append(formatAge(updatedAt, nowMillis))
            if (state.refreshing) append(" • Refreshing")
            if (stale) append(" • Stale")
        }
    }
    Text(
        text = label,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

fun formatMonitorTimestamp(value: String?): String {
    if (value.isNullOrBlank()) return "Not reported"
    return runCatching {
        val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
        formatter.format(Instant.parse(value).atZone(ZoneId.systemDefault()))
    }.getOrDefault(value)
}

fun formatMonitorBytes(value: Long): String {
    if (value < 1_024L) return "$value B"
    val units = listOf("KB", "MB", "GB", "TB")
    var amount = value.toDouble()
    var unitIndex = -1
    do {
        amount /= 1_024.0
        unitIndex += 1
    } while (amount >= 1_024.0 && unitIndex < units.lastIndex)
    val display = if (amount >= 10.0) amount.roundToInt().toString() else "%.1f".format(amount)
    return "$display ${units[unitIndex]}"
}

private fun formatAge(updatedAtMillis: Long, nowMillis: Long): String {
    val seconds = ((nowMillis - updatedAtMillis).coerceAtLeast(0L) / 1_000L)
    return when {
        seconds < 60 -> "just now"
        seconds < 3_600 -> "${seconds / 60}m ago"
        seconds < 86_400 -> "${seconds / 3_600}h ago"
        else -> "${seconds / 86_400}d ago"
    }
}
