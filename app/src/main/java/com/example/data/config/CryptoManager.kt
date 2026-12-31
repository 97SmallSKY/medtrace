package com.example.data.config

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 基于 Android Keystore (AES-256-GCM) 的本地敏感 Token 加密工具。
 * 密钥仅保存在系统安全硬件/Keystore 内，严禁明文落盘或写入日志。
 */
object CryptoManager {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val KEY_ALIAS = "medtrace_secure_config_aes_key"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_LENGTH_BITS = 128
  private const val IV_SEPARATOR = ":"

  private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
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

  fun encrypt(plainText: String): String {
    if (plainText.isEmpty()) return ""
    return try {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val ivBase64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
      val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
      val cipherBase64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
      "$ivBase64$IV_SEPARATOR$cipherBase64"
    } catch (_: Exception) {
      ""
    }
  }

  fun decrypt(encryptedPayload: String): String {
    if (encryptedPayload.isBlank()) return ""
    val parts = encryptedPayload.split(IV_SEPARATOR, limit = 2)
    if (parts.size != 2) return ""
    return try {
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
      String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    } catch (_: Exception) {
      ""
    }
  }
}
