package com.hermes.dashboard.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidKeystoreSensitiveDataProtectorTest {
    @Test
    fun keystoreEncryptionUsesRandomizedCiphertextAndRestoresCleartext() {
        val protector = AndroidKeystoreSensitiveDataProtector(KEY_ALIAS)
        val cleartext = "private task content and C:/private/worktree".encodeToByteArray()

        val first = protector.protect(cleartext)
        val second = protector.protect(cleartext)

        assertNotEquals(first.toList(), second.toList())
        assertFalse(first.decodeToString().contains("private task content"))
        assertArrayEquals(cleartext, protector.unprotect(first))
        assertArrayEquals(cleartext, protector.unprotect(second))
    }

    companion object {
        private const val KEY_ALIAS = "hermes-dashboard-test-snapshot-key"
    }
}
