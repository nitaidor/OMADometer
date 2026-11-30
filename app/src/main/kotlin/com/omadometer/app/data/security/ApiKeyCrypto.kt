package com.omadometer.app.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedSecret(
    val ciphertextBase64: String,
    val ivBase64: String
)

interface SecretCipher {
    fun encrypt(plainText: String): EncryptedSecret
    fun decrypt(ciphertextBase64: String, ivBase64: String): String
}

class ApiKeyCrypto(
    private val keyAlias: String = DEFAULT_ALIAS
) : SecretCipher {

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plainText: String): EncryptedSecret {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return EncryptedSecret(
            ciphertextBase64 = encoder.encodeToString(encrypted),
            ivBase64 = encoder.encodeToString(iv)
        )
    }

    override fun decrypt(ciphertextBase64: String, ivBase64: String): String {
        val decoder = Base64.getDecoder()
        val ciphertext = decoder.decode(ciphertextBase64)
        val iv = decoder.decode(ivBase64)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val decrypted = cipher.doFinal(ciphertext)
        return String(decrypted, Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_ALIAS = "omadometer_gemini_keys_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128

        fun maskApiKey(plainKey: String): String {
            val trimmed = plainKey.trim()
            if (trimmed.isEmpty()) return "\u2022\u2022\u2022\u2022"
            if (trimmed.length <= 8) {
                return "\u2022\u2022\u2022\u2022${trimmed.takeLast(minOf(4, trimmed.length))}"
            }
            return "${trimmed.take(4)}\u2022\u2022\u2022\u2022${trimmed.takeLast(4)}"
        }
    }
}