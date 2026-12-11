package com.example.github

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureTokenStore(context: Context) {
  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun saveToken(token: String, username: String) {
    val cleanToken = token.trim()
    val encrypted = encrypt(cleanToken)
    prefs
      .edit()
      .putString(KEY_TOKEN_ENC, encrypted.first)
      .putString(KEY_TOKEN_IV, encrypted.second)
      .putString(KEY_USERNAME, username)
      .apply()
  }

  fun getToken(): String? {
    val enc = prefs.getString(KEY_TOKEN_ENC, null) ?: return null
    val iv = prefs.getString(KEY_TOKEN_IV, null) ?: return null
    return runCatching { decrypt(enc, iv) }.getOrElse {
      clear()
      null
    }
  }

  fun getUsername(): String? = prefs.getString(KEY_USERNAME, null)

  fun clear() {
    prefs.edit().clear().apply()
  }

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    generator.init(spec)
    return generator.generateKey()
  }

  private fun encrypt(plainText: String): Pair<String, String> {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
    return Base64.encodeToString(cipherBytes, Base64.NO_WRAP) to
      Base64.encodeToString(iv, Base64.NO_WRAP)
  }

  private fun decrypt(cipherBase64: String, ivBase64: String): String {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
    val cipherBytes = Base64.decode(cipherBase64, Base64.NO_WRAP)
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
    return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
  }

  companion object {
    private const val PREFS_NAME = "dexforge_github_secure_prefs"
    private const val KEY_ALIAS = "dexforge_github_pat_aes_key"
    private const val KEY_TOKEN_ENC = "pat_cipher"
    private const val KEY_TOKEN_IV = "pat_iv"
    private const val KEY_USERNAME = "gh_username"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
  }
}
