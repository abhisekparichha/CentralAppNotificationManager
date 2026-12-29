package io.github.abhisekparichha.canm.core.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates and stores a random 32-byte SQLCipher passphrase wrapped with an
 * Android Keystore AES-256-GCM key (PLAN.md §8b b). Zero third-party crypto wrappers.
 */
object DatabaseKeyProvider {
    private const val TAG = "DatabaseKeyProvider"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "canm_db_wrapping_key_v1"
    private const val PREFS_NAME = "canm_db_key_store"
    private const val PREF_CIPHERTEXT = "wrapped_passphrase"
    private const val PREF_IV = "wrapped_iv"
    private const val GCM_TAG_BITS = 128

    fun getOrCreatePassphrase(
        context: Context,
        onKeyReset: (() -> Unit)? = null
    ): ByteArray = synchronized(this) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingCipher = prefs.getString(PREF_CIPHERTEXT, null)
        val existingIv = prefs.getString(PREF_IV, null)

        if (existingCipher != null && existingIv != null) {
            try {
                val wrappingKey = getOrCreateWrappingKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val iv = Base64.decode(existingIv, Base64.NO_WRAP)
                cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                return@synchronized cipher.doFinal(Base64.decode(existingCipher, Base64.NO_WRAP))
            } catch (e: GeneralSecurityException) {
                Log.e(TAG, "Stored DB key could not be decrypted; resetting wrapping key.", e)
                resetKeystoreAndPrefs(prefs)
                onKeyReset?.invoke()
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Stored DB key encoding is corrupted; resetting wrapping key.", e)
                resetKeystoreAndPrefs(prefs)
                onKeyReset?.invoke()
            }
        }

        val wrappingKey = getOrCreateWrappingKey()
        val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
        val encrypted = cipher.doFinal(passphrase)
        val committed = prefs.edit()
            .putString(PREF_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit()
        if (!committed) {
            passphrase.fill(0)
            throw IllegalStateException("Failed to persist wrapped database passphrase synchronously")
        }
        return@synchronized passphrase
    }

    private fun resetKeystoreAndPrefs(prefs: android.content.SharedPreferences) {
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
        prefs.edit().remove(PREF_CIPHERTEXT).remove(PREF_IV).commit()
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
