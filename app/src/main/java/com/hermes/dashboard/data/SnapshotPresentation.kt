package com.hermes.dashboard.data

fun snapshotAgeLabel(
    label: String,
    source: SnapshotSource,
    capturedAtMillis: Long,
    nowMillis: Long,
    refreshing: Boolean = false,
    stale: Boolean = false,
): String = buildString {
    append(label)
    append(if (source == SnapshotSource.CACHE) " cached " else " live ")
    append(snapshotAge(capturedAtMillis, nowMillis))
    if (refreshing) append(" • Refreshing")
    if (stale) append(" • Stale")
}

private fun snapshotAge(capturedAtMillis: Long, nowMillis: Long): String {
    val seconds = (nowMillis - capturedAtMillis).coerceAtLeast(0L) / 1_000L
    return when {
        seconds < 60 -> "just now"
        seconds < 3_600 -> "${seconds / 60}m ago"
        seconds < 86_400 -> "${seconds / 3_600}h ago"
        else -> "${seconds / 86_400}d ago"
    }
}
