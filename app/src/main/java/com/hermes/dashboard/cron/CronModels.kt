package com.hermes.dashboard.cron

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class CronSnapshot(
    val jobs: List<CronJob> = emptyList(),
    val source: String? = null,
)

@Serializable
data class CronJob(
    val id: String = "",
    val name: String = "Unnamed job",
    val schedule: CronSchedule? = null,
    val enabled: Boolean? = null,
    val status: String = "unknown",
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    val result: JsonElement? = null,
    @SerialName("last_result") val lastResult: JsonElement? = null,
    val error: JsonElement? = null,
    @SerialName("last_error") val lastError: JsonElement? = null,
) {
    val enabledState: Boolean?
        get() = enabled ?: when (status.lowercase()) {
            "active", "scheduled", "failed" -> true
            "disabled", "inactive", "paused" -> false
            else -> null
        }

    val resultSummary: String?
        get() = (lastResult ?: result).summaryText()

    val errorSummary: String?
        get() = (lastError ?: error).summaryText()

    val outcomeIsError: Boolean
        get() = errorSummary != null ||
            lastStatus.equals("error", ignoreCase = true) ||
            lastStatus.equals("failed", ignoreCase = true) ||
            status.equals("failed", ignoreCase = true)

    val outcomeSummary: String
        get() = errorSummary
            ?: resultSummary
            ?: lastStatus?.takeIf(String::isNotBlank)
            ?: status.takeIf { it.isNotBlank() && it != "unknown" }
            ?: "No result reported"
}

@Serializable
data class CronDeleteResponse(
    val deleted: Boolean = false,
    val id: String? = null,
)

@Serializable(with = CronScheduleSerializer::class)
data class CronSchedule(
    val kind: String? = null,
    val expr: String? = null,
    val display: String? = null,
) {
    val label: String
        get() = display?.takeIf(String::isNotBlank)
            ?: expr?.takeIf(String::isNotBlank)
            ?: kind?.takeIf(String::isNotBlank)
            ?: "Schedule not reported"
}

object CronScheduleSerializer : KSerializer<CronSchedule> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("CronSchedule")

    override fun deserialize(decoder: Decoder): CronSchedule {
        val jsonDecoder = decoder as? JsonDecoder
            ?: error("CronSchedule can only be decoded from JSON")
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> CronSchedule(display = element.contentOrNull)
            is JsonObject -> CronSchedule(
                kind = element.string("kind"),
                expr = element.string("expr"),
                display = element.string("display"),
            )
            else -> CronSchedule()
        }
    }

    override fun serialize(encoder: Encoder, value: CronSchedule) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: error("CronSchedule can only be encoded as JSON")
        jsonEncoder.encodeJsonElement(
            JsonObject(
                buildMap {
                    value.kind?.let { put("kind", JsonPrimitive(it)) }
                    value.expr?.let { put("expr", JsonPrimitive(it)) }
                    value.display?.let { put("display", JsonPrimitive(it)) }
                },
            ),
        )
    }
}

private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

private fun JsonElement?.summaryText(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> contentOrNull?.trim()?.takeIf(String::isNotEmpty)
    is JsonObject -> {
        val summaryKeys = listOf("summary", "message", "error", "result", "status", "detail")
        summaryKeys.firstNotNullOfOrNull { key -> this[key].summaryText() }
            ?: toString().takeIf { it != "{}" }?.take(180)
    }
    is JsonArray -> mapNotNull { it.summaryText() }.joinToString("; ").takeIf(String::isNotEmpty)
}
