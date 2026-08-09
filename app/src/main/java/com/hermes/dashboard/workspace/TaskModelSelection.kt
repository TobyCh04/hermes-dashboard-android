package com.hermes.dashboard.workspace

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class WorkerModelOption(
    val id: String,
    val provider: String,
    val model: String,
    val label: String,
)

data class WorkerModelCatalog(
    val models: List<WorkerModelOption> = emptyList(),
    val reasoningLevels: List<String> = emptyList(),
)

/**
 * Projects the coordinator-normalized selector catalog from extensible worker metadata.
 * Malformed entries are ignored without making the entire worker response undecodable.
 */
internal fun Worker.modelCatalog(): WorkerModelCatalog {
    val models = (metadata["available_models"] as? JsonArray)
        .orEmpty()
        .mapNotNull { element ->
            val value = element as? JsonObject ?: return@mapNotNull null
            fun optionalString(key: String): String? =
                (value[key] as? JsonPrimitive)
                    ?.contentOrNull
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)

            val id = optionalString("id") ?: return@mapNotNull null
            val model = optionalString("model") ?: id
            WorkerModelOption(
                id = id,
                provider = optionalString("provider").orEmpty(),
                model = model,
                label = optionalString("label") ?: model,
            )
        }
        .distinctBy(WorkerModelOption::id)

    val reasoningLevels = (metadata["reasoning_levels"] as? JsonArray)
        .orEmpty()
        .mapNotNull { element ->
            (element as? JsonPrimitive)
                ?.contentOrNull
                ?.trim()
                ?.takeIf(String::isNotEmpty)
        }
        .distinct()

    return WorkerModelCatalog(models = models, reasoningLevels = reasoningLevels)
}

internal fun preferredTaskWorker(workers: List<Worker>): Worker? =
    workers.firstOrNull { it.modelCatalog().models.isNotEmpty() } ?: workers.firstOrNull()

/** Selects a worker while preserving only choices advertised by that worker. */
internal fun TaskCreateDraft.selectWorker(worker: Worker): TaskCreateDraft {
    val catalog = worker.modelCatalog()
    return copy(
        workerId = worker.id,
        modelId = modelId.takeIf { selected -> catalog.models.any { it.id == selected } }.orEmpty(),
        reasoningLevel = reasoningLevel.takeIf(catalog.reasoningLevels::contains).orEmpty(),
    )
}
