package com.hermes.dashboard.data

import com.hermes.dashboard.security.SensitiveDataProtector
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

class ProtectedSnapshotMapper<T>(
    private val serializer: KSerializer<T>,
    private val protector: SensitiveDataProtector,
    private val json: Json,
) {
    fun encode(value: T): ByteArray = protector.protect(
        json.encodeToString(serializer, value).encodeToByteArray(),
    )

    fun decode(protectedPayload: ByteArray): T = json.decodeFromString(
        serializer,
        protector.unprotect(protectedPayload).decodeToString(),
    )
}
