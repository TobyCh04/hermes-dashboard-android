package com.hermes.dashboard.syncthing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SyncthingSnapshot(
    val available: Boolean? = null,
    val error: String? = null,
    val message: String? = null,
    @SerialName("last_sync_at") val lastSyncAt: String? = null,
    @SerialName("last_sync") val legacyLastSyncAt: String? = null,
    val local: SyncthingLocal? = null,
    val transfer: SyncthingTransfer? = null,
    val devices: List<SyncthingDevice> = emptyList(),
    val folders: List<SyncthingFolder> = emptyList(),
) {
    val availabilityError: String?
        get() = error?.takeIf(String::isNotBlank) ?: message?.takeIf(String::isNotBlank)

    val displayedLastSyncAt: String?
        get() = lastSyncAt ?: legacyLastSyncAt ?: folders.mapNotNull { it.displayedLastSyncAt }.maxOrNull()
}

@Serializable
data class SyncthingLocal(
    val uptime: Long = 0,
    val alloc: Long = 0,
    val sys: Long = 0,
)

@Serializable
data class SyncthingTransfer(
    @SerialName("in_bytes_total") val inBytesTotal: Long = 0,
    @SerialName("out_bytes_total") val outBytesTotal: Long = 0,
)

@Serializable
data class SyncthingDevice(
    @SerialName("device_id") val id: String = "",
    val name: String? = null,
    val connected: Boolean? = null,
    val paused: Boolean = false,
    val type: String? = null,
    val rate: Long = 0,
    val address: String? = null,
    val addresses: List<String> = emptyList(),
    @SerialName("in_bytes") val inBytes: Long = 0,
    @SerialName("out_bytes") val outBytes: Long = 0,
) {
    val displayName: String
        get() = name?.takeIf(String::isNotBlank) ?: id.take(12).ifBlank { "Unnamed device" }
}

@Serializable
data class SyncthingFolder(
    val id: String = "",
    val label: String? = null,
    val paused: Boolean = false,
    val state: String = "unknown",
    @SerialName("need_files") val needFiles: Int? = null,
    @SerialName("need_bytes") val needBytes: Long? = null,
    @SerialName("global_files") val globalFiles: Int? = null,
    val completion: Double? = null,
    @SerialName("sync_progress") val syncProgress: Double? = null,
    @SerialName("last_sync_at") val lastSyncAt: String? = null,
    @SerialName("last_synced_at") val lastSyncedAt: String? = null,
    val error: String? = null,
    val errors: List<String> = emptyList(),
) {
    val displayName: String
        get() = label?.takeIf(String::isNotBlank) ?: id.ifBlank { "Unnamed folder" }

    val progressFraction: Float?
        get() {
            val reported = syncProgress ?: completion
            if (reported != null) {
                val normalized = if (reported > 1.0) reported / 100.0 else reported
                return normalized.coerceIn(0.0, 1.0).toFloat()
            }
            val totalFiles = globalFiles
            val pendingFiles = needFiles
            if (totalFiles != null && pendingFiles != null) {
                if (totalFiles > 0) {
                    return ((totalFiles - pendingFiles).coerceAtLeast(0).toFloat() / totalFiles)
                        .coerceIn(0f, 1f)
                }
                if (totalFiles == 0 && pendingFiles == 0) return 1f
            }
            return null
        }

    val displayedLastSyncAt: String?
        get() = lastSyncAt ?: lastSyncedAt

    val errorSummary: String?
        get() = (listOfNotNull(error) + errors)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .joinToString("; ")
            .takeIf(String::isNotEmpty)
}
