package dev.blahaj.apollo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStoreTest {
    private class FakeSecretStore : SecretStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) {
            values[key] = value
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class FakeCipher : SessionCipher {
        var failDecrypt = false
        override fun encrypt(plaintext: ByteArray): EncryptedPayload =
            EncryptedPayload(byteArrayOf(7, 8, 9), plaintext.reversedArray())

        override fun decrypt(payload: EncryptedPayload): ByteArray {
            if (failDecrypt) error("bad ciphertext")
            return payload.ciphertext.reversedArray()
        }
    }

    @Test
    fun tokenIsEncryptedAndRoundTrips() {
        val secrets = FakeSecretStore()
        val store = SessionStore(secrets, FakeCipher())
        store.saveToken("secret-token-123")
        assertTrue(secrets.values.values.none { it.contains("secret-token-123") })
        assertEquals("secret-token-123", store.getToken())
        store.clearToken()
        assertNull(store.getToken())
        assertTrue(secrets.values.isEmpty())
    }

    @Test
    fun decryptFailureClearsToken() {
        val secrets = FakeSecretStore()
        val cipher = FakeCipher()
        val store = SessionStore(secrets, cipher)
        store.saveToken("secret-token-123")
        cipher.failDecrypt = true
        assertNull(store.getToken())
        assertTrue(secrets.values.isEmpty())
        cipher.failDecrypt = false
        assertNull(store.getToken())
    }

    @Test
    fun pendingOAuthIsSingleUseAndExpires() {
        val secrets = FakeSecretStore()
        val store = SessionStore(secrets, FakeCipher())
        val now = 1_000_000L
        val pending = PendingOAuth(state = "st", verifier = "ver", nonce = "nonce", createdAtMs = now)
        store.savePendingOAuth(pending)
        val taken = store.takePendingOAuth(now + 1_000)
        assertNotNull(taken)
        assertEquals("st", taken?.state)
        assertEquals("ver", taken?.verifier)
        assertEquals("nonce", taken?.nonce)
        assertNull(store.takePendingOAuth(now + 2_000))
        assertTrue(secrets.values.isEmpty())

        store.savePendingOAuth(pending)
        assertNull(store.takePendingOAuth(now + SessionStore.PENDING_EXPIRY_MS + 1))
        assertTrue(secrets.values.isEmpty())
    }

    @Test
    fun corruptPendingOAuthIsCleared() {
        val secrets = FakeSecretStore()
        val cipher = FakeCipher()
        val store = SessionStore(secrets, cipher)
        store.savePendingOAuth(PendingOAuth("s", "v", "n", 100))
        cipher.failDecrypt = true
        assertNull(store.takePendingOAuth(100))
        assertTrue(secrets.values.isEmpty())
        assertFalse(secrets.values.isNotEmpty())
    }
}
