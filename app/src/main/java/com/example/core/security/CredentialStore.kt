package com.example.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore-backed AES-256-GCM credential storage.
 * Excluded from Auto Backup & Device Transfer via backup_rules.xml / data_extraction_rules.xml.
 */
class CredentialStore(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator =
      KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }

  private fun encrypt(plaintext: String): String {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(1 + iv.size + ciphertext.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decrypt(encoded: String?): String? {
    if (encoded.isNullOrBlank()) return null
    return runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
      }
      .getOrNull()
  }

  @Synchronized
  fun saveManagementToken(backendOrigin: String, token: String) {
    prefs
      .edit()
      .putString(KEY_MANAGEMENT_TOKEN, encrypt(token))
      .putString(KEY_TOKEN_ORIGIN, backendOrigin)
      .apply()
  }

  @Synchronized
  fun getManagementToken(expectedOrigin: String): String? {
    val storedOrigin = prefs.getString(KEY_TOKEN_ORIGIN, null)
    if (storedOrigin != expectedOrigin) return null
    return decrypt(prefs.getString(KEY_MANAGEMENT_TOKEN, null))
  }

  @Synchronized
  fun hasManagementToken(expectedOrigin: String): Boolean =
    !getManagementToken(expectedOrigin).isNullOrBlank()

  @Synchronized
  fun saveOptInPublisherToken(backendOrigin: String, token: String) {
    prefs
      .edit()
      .putString(KEY_PUBLISHER_TOKEN, encrypt(token))
      .putString(KEY_PUBLISHER_ORIGIN, backendOrigin)
      .apply()
  }

  @Synchronized
  fun getOptInPublisherToken(expectedOrigin: String): String? {
    val storedOrigin = prefs.getString(KEY_PUBLISHER_ORIGIN, null)
    if (storedOrigin != expectedOrigin) return null
    return decrypt(prefs.getString(KEY_PUBLISHER_TOKEN, null))
  }

  @Synchronized
  fun clearPublisherToken() {
    prefs.edit().remove(KEY_PUBLISHER_TOKEN).remove(KEY_PUBLISHER_ORIGIN).apply()
  }

  @Synchronized
  fun clearAll() {
    prefs.edit().clear().apply()
  }

  companion object {
    private const val PREFS_NAME = "pushbridge_secure_prefs"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "pushbridge_credential_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val KEY_MANAGEMENT_TOKEN = "mgmt_token_enc"
    private const val KEY_TOKEN_ORIGIN = "mgmt_token_origin"
    private const val KEY_PUBLISHER_TOKEN = "pub_token_enc"
    private const val KEY_PUBLISHER_ORIGIN = "pub_token_origin"
  }
}
