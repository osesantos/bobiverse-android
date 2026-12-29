package com.osesantos.bobiverse.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the API token lives. It is never logged and never leaves this store except as the bearer header. */
interface TokenStore {
    fun get(): String?
    fun set(token: String)
    fun clear()
}

/**
 * Encrypts the token with an AES-GCM key held by the Android Keystore (the key never leaves it) and keeps
 * only the ciphertext in app-private preferences. Backups are off in the manifest.
 */
class KeystoreTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("secure", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    override fun get(): String? = runCatching {
        val blob = Base64.decode(prefs.getString(FIELD, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, IV))
        String(cipher.doFinal(blob, IV, blob.size - IV))
    }.getOrNull()

    override fun set(token: String) {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val blob = cipher.iv + cipher.doFinal(token.toByteArray())
        prefs.edit { putString(FIELD, Base64.encodeToString(blob, Base64.NO_WRAP)) }
    }

    override fun clear() {
        prefs.edit { remove(FIELD) }
    }

    private companion object {
        const val ALIAS = "bobiverse-token"
        const val FIELD = "token"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

/** For tests and previews. */
class MemoryTokenStore(private var token: String? = null) : TokenStore {
    override fun get() = token
    override fun set(token: String) {
        this.token = token
    }
    override fun clear() {
        token = null
    }
}
