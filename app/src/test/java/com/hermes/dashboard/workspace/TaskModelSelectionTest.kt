package com.hermes.dashboard.workspace

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskModelSelectionTest {
    @Test
    fun workerModelCatalogUsesServerProvidedModelsAndReasoningLevels() {
        val worker = Worker(
            id = "worker-1",
            name = "Mini PC",
            metadata = buildJsonObject {
                putJsonArray("available_models") {
                    add(
                        buildJsonObject {
                            put("id", "openai-codex::gpt-5.6-sol")
                            put("provider", "openai-codex")
                            put("model", "gpt-5.6-sol")
                            put("label", "gpt-5.6-sol · OpenAI Codex")
                        },
                    )
                    add(buildJsonObject { put("label", "malformed-without-id") })
                }
                put("reasoning_levels", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("none"))
                    add(kotlinx.serialization.json.JsonPrimitive("max"))
                })
            },
        )

        assertEquals(
            listOf(
                WorkerModelOption(
                    id = "openai-codex::gpt-5.6-sol",
                    provider = "openai-codex",
                    model = "gpt-5.6-sol",
                    label = "gpt-5.6-sol · OpenAI Codex",
                ),
            ),
            worker.modelCatalog().models,
        )
        assertEquals(listOf("none", "max"), worker.modelCatalog().reasoningLevels)
    }

    @Test
    fun workerModelCatalogKeepsProviderlessOpaqueIdsAndDerivesMissingLabels() {
        val worker = Worker(
            id = "worker-local",
            name = "Local worker",
            metadata = buildJsonObject {
                putJsonArray("available_models") {
                    add(
                        buildJsonObject {
                            put("id", "local-runtime::qwen3")
                            put("provider", "")
                            put("model", "qwen3")
                            put("label", "Qwen 3 local")
                        },
                    )
                    add(buildJsonObject { put("id", "opaque-local-model") })
                }
            },
        )

        assertEquals(
            listOf(
                WorkerModelOption(
                    id = "local-runtime::qwen3",
                    provider = "",
                    model = "qwen3",
                    label = "Qwen 3 local",
                ),
                WorkerModelOption(
                    id = "opaque-local-model",
                    provider = "",
                    model = "opaque-local-model",
                    label = "opaque-local-model",
                ),
            ),
            worker.modelCatalog().models,
        )
    }

    @Test
    fun selectingWorkerClearsOnlyUnsupportedModelAndReasoningValues() {
        val original = TaskCreateDraft(
            workerId = "worker-a",
            modelId = "openai-codex::gpt-5.6-sol",
            reasoningLevel = "max",
        )
        val incompatibleWorker = workerWithCatalog(
            id = "worker-b",
            modelIds = listOf("deepseek::deepseek-v4-flash"),
            reasoningLevels = listOf("high"),
        )
        val compatibleWorker = workerWithCatalog(
            id = "worker-c",
            modelIds = listOf("openai-codex::gpt-5.6-sol"),
            reasoningLevels = listOf("max"),
        )

        assertEquals(
            original.copy(workerId = "worker-b", modelId = "", reasoningLevel = ""),
            original.selectWorker(incompatibleWorker),
        )
        assertEquals(
            original.copy(workerId = "worker-c"),
            original.selectWorker(compatibleWorker),
        )
    }

    @Test
    fun preferredTaskWorkerUsesTheFirstWorkerWithAModelCatalog() {
        val noCatalog = workerWithCatalog(
            id = "worker-a",
            modelIds = emptyList(),
            reasoningLevels = emptyList(),
        )
        val withCatalog = workerWithCatalog(
            id = "worker-b",
            modelIds = listOf("openai-codex::gpt-5.6-sol"),
            reasoningLevels = listOf("max"),
        )

        assertEquals("worker-b", preferredTaskWorker(listOf(noCatalog, withCatalog))?.id)
        assertEquals("worker-a", preferredTaskWorker(listOf(noCatalog))?.id)
    }

    private fun workerWithCatalog(
        id: String,
        modelIds: List<String>,
        reasoningLevels: List<String>,
    ): Worker = Worker(
        id = id,
        name = id,
        machine = "mini-pc",
        metadata = buildJsonObject {
            putJsonArray("available_models") {
                modelIds.forEach { modelId ->
                    val (provider, model) = modelId.split("::", limit = 2)
                    add(
                        buildJsonObject {
                            put("id", modelId)
                            put("provider", provider)
                            put("model", model)
                            put("label", model)
                        },
                    )
                }
            }
            putJsonArray("reasoning_levels") {
                reasoningLevels.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            }
        },
    )
}
