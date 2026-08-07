package com.hermes.dashboard.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SensitiveDataProtector {
    fun protect(cleartext: ByteArray): ByteArray
    fun unprotect(protectedData: ByteArray): ByteArray
}

class AndroidKeystoreSensitiveDataProtector(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : SensitiveDataProtector {
    override fun protect(cleartext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(cleartext)
        val initializationVector = cipher.iv
        require(initializationVector.size <= UByte.MAX_VALUE.toInt())
        return ByteBuffer.allocate(HEADER_BYTES + initializationVector.size + ciphertext.size)
            .putInt(FORMAT_MAGIC)
            .put(initializationVector.size.toByte())
            .put(initializationVector)
            .put(ciphertext)
            .array()
    }

    override fun unprotect(protectedData: ByteArray): ByteArray {
        require(protectedData.size > HEADER_BYTES) { "Protected snapshot payload is truncated" }
        val buffer = ByteBuffer.wrap(protectedData)
        require(buffer.int == FORMAT_MAGIC) { "Unsupported protected snapshot format" }
        val initializationVectorSize = buffer.get().toInt() and 0xff
        require(initializationVectorSize in 1 until buffer.remaining()) {
            "Protected snapshot initialization vector is invalid"
        }
        val initializationVector = ByteArray(initializationVectorSize).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKey(),
            GCMParameterSpec(AUTHENTICATION_TAG_BITS, initializationVector),
        )
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateKey(): SecretKey = synchronized(KEY_LOCK) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                        keyAlias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build(),
                )
            }
            .generateKey()
    }

    companion object {
        private const val DEFAULT_KEY_ALIAS = "hermes-dashboard-snapshot-key-v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AUTHENTICATION_TAG_BITS = 128
        private const val HEADER_BYTES = Int.SIZE_BYTES + Byte.SIZE_BYTES
        private const val FORMAT_MAGIC = 0x48445331
        private val KEY_LOCK = Any()
    }
}
