package dev.blahaj.apollo.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.blahaj.apollo.client.ApolloJson
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

data class EncryptedPayload(val iv: ByteArray, val ciphertext: ByteArray)

interface SessionCipher {
    fun encrypt(plaintext: ByteArray): EncryptedPayload
    fun decrypt(payload: EncryptedPayload): ByteArray
}

interface SecretStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

@Serializable
data class PendingOAuth(
    val state: String,
    val verifier: String,
    val nonce: String,
    val createdAtMs: Long,
)

class PrefsSecretStore(context: Context) : SecretStore {
    private val prefs = context.applicationContext.getSharedPreferences("apollo_session", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

class AndroidKeyStoreCipher : SessionCipher {
    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey {
        val store = keyStore()
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): EncryptedPayload {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return EncryptedPayload(cipher.iv, cipher.doFinal(plaintext))
    }

    override fun decrypt(payload: EncryptedPayload): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, payload.iv))
        return cipher.doFinal(payload.ciphertext)
    }

    private companion object {
        const val KEY_ALIAS = "apollo_session_key"
    }
}

class SessionStore(
    private val secrets: SecretStore,
    private val cipher: SessionCipher,
) {
    constructor(context: Context) : this(PrefsSecretStore(context), AndroidKeyStoreCipher())

    fun getToken(): String? = readSecret(KEY_TOKEN)?.toString(Charsets.UTF_8)

    fun saveToken(token: String) {
        writeSecret(KEY_TOKEN, token.toByteArray(Charsets.UTF_8))
    }

    fun clearToken() {
        clearSecret(KEY_TOKEN)
    }

    fun savePendingOAuth(pending: PendingOAuth) {
        writeSecret(KEY_PENDING, ApolloJson.encodeToString(pending).toByteArray(Charsets.UTF_8))
    }

    fun peekPendingOAuth(nowMs: Long): PendingOAuth? {
        val raw = readSecret(KEY_PENDING) ?: return null
        val pending = try {
            ApolloJson.decodeFromString<PendingOAuth>(raw.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            return null
        }
        val age = nowMs - pending.createdAtMs
        return if (age in 0..PENDING_EXPIRY_MS) pending else null
    }

    @Synchronized
    fun takePendingOAuth(nowMs: Long): PendingOAuth? = peekPendingOAuth(nowMs).also { clearSecret(KEY_PENDING) }

    fun clearPendingOAuth() {
        clearSecret(KEY_PENDING)
    }

    fun clearAll() {
        clearToken()
        clearPendingOAuth()
    }

    private fun writeSecret(name: String, plaintext: ByteArray) {
        val payload = cipher.encrypt(plaintext)
        val encoder = Base64.getEncoder()
        secrets.put("$name.iv", encoder.encodeToString(payload.iv))
        secrets.put("$name.ct", encoder.encodeToString(payload.ciphertext))
    }

    private fun readSecret(name: String): ByteArray? {
        val iv = secrets.get("$name.iv")
        val ct = secrets.get("$name.ct")
        if (iv == null || ct == null) {
            if (iv != null || ct != null) clearSecret(name)
            return null
        }
        return try {
            val decoder = Base64.getDecoder()
            cipher.decrypt(EncryptedPayload(decoder.decode(iv), decoder.decode(ct)))
        } catch (_: Exception) {
            clearSecret(name)
            null
        }
    }

    private fun clearSecret(name: String) {
        secrets.remove("$name.iv")
        secrets.remove("$name.ct")
    }

    companion object {
        const val PENDING_EXPIRY_MS = 10 * 60 * 1000L
        private const val KEY_TOKEN = "token"
        private const val KEY_PENDING = "pending_oauth"
    }
}
