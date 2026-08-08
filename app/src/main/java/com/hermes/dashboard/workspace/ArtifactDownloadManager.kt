package com.hermes.dashboard.workspace

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import android.os.Environment
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class ArtifactDownloadManager(
    context: Context,
    private val connectivity: MutationConnectivity,
) {
    private val applicationContext = context.applicationContext
    private val manager = applicationContext.getSystemService(DownloadManager::class.java)

    fun enqueue(origin: String, artifact: Artifact): Long {
        if (!connectivity.isOnline.value) throw OfflineMutationException()
        val url = resolveArtifactDownloadUrl(origin, artifact.downloadUrl)
            ?: throw IllegalArgumentException("Artifact download URL is not on the configured dashboard origin")
        val metadataName = artifact.metadata["filename"]?.jsonPrimitive?.contentOrNull
        val fileName = safeDownloadName(metadataName ?: "${artifact.id}.artifact")
        val request = DownloadManager.Request(url.toUri())
            .setTitle(fileName)
            .setDescription("Hermes task evidence")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Hermes/$fileName")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        artifact.metadata["content_type"]?.jsonPrimitive?.contentOrNull?.let(request::setMimeType)
        return manager.enqueue(request)
    }

    private fun safeDownloadName(value: String): String {
        val safe = value
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .map { character ->
                if (character.isLetterOrDigit() || character in "._- ") character else '_'
            }
            .joinToString("")
            .trim()
            .take(180)
        return safe.ifBlank { "hermes-artifact" }
    }
}
