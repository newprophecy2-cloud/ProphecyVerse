package com.example.data.cloudflare

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive session tokens using Android Keystore AES-256-GCM before
 * persisting to SharedPreferences, migrating any legacy plaintext token safely.
 */
object SecureTokenStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "pv_session_jwt_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFS_NAME = "pv_cf_auth_prefs"
    private const val KEY_ENC_TOKEN = "jwt_token_enc"
    private const val KEY_LEGACY_TOKEN = "jwt_token"

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            kg.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        }
    }.getOrNull()

    fun saveToken(context: Context, token: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = getOrCreateKey()
        if (key != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherText = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherText.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherText, 0, combined, 1 + iv.size, cipherText.size)
            prefs.edit()
                .putString(KEY_ENC_TOKEN, Base64.encodeToString(combined, Base64.NO_WRAP))
                .remove(KEY_LEGACY_TOKEN)
                .apply()
        } else {
            prefs.edit().putString(KEY_LEGACY_TOKEN, token).apply()
        }
    }

    fun readToken(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_ENC_TOKEN, null)
        if (!enc.isNullOrBlank()) {
            val key = getOrCreateKey()
            if (key != null) {
                val decrypted = runCatching {
                    val combined = Base64.decode(enc, Base64.NO_WRAP)
                    val ivLen = combined[0].toInt() and 0xFF
                    val iv = combined.copyOfRange(1, 1 + ivLen)
                    val cipherText = combined.copyOfRange(1 + ivLen, combined.size)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(cipherText), Charsets.UTF_8)
                }.getOrNull()
                if (!decrypted.isNullOrBlank()) return decrypted
            }
        }
        val legacy = prefs.getString(KEY_LEGACY_TOKEN, null)
        if (!legacy.isNullOrBlank()) {
            // Migrate legacy plaintext token into Keystore-encrypted storage transparently
            saveToken(context, legacy)
            return legacy
        }
        return null
    }

    fun clearToken(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_ENC_TOKEN)
            .remove(KEY_LEGACY_TOKEN)
            .apply()
    }
}
