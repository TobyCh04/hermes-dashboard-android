package com.hermes.dashboard.monitoring

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hermes.dashboard.data.SnapshotSource
import com.hermes.dashboard.data.snapshotAgeLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun LastUpdatedLabel(
    state: MonitorUiState<*>,
    staleAfterMillis: Long,
    label: String = "Snapshot",
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val updatedAt = state.lastUpdatedMillis
    val stale = state.isStale(nowMillis, staleAfterMillis)
    val label = when {
        updatedAt == null && state.loading -> "Waiting for first update • Loading"
        updatedAt == null -> "Waiting for first update"
        else -> snapshotAgeLabel(
            label = label,
            source = state.source ?: SnapshotSource.LIVE,
            capturedAtMillis = updatedAt,
            nowMillis = nowMillis,
            refreshing = state.refreshing,
            stale = stale,
        )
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


