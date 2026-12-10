package com.example.kyfein_frontend.domain

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * AES-256-GCM Encryption / Decryption helper for sensitive Master Data & Transaction fields
 * stored in Firebase Realtime Database.
 *
 * Format: "ENC_AES:<Base64(12-byte IV || ciphertext || 16-byte GCM tag)>"
 * Backward-compatible: legacy plaintext values without the "ENC_AES:" prefix pass through safely.
 */
@OptIn(ExperimentalEncodingApi::class)
object AesCryptoHelper {
    const val PREFIX = "ENC_AES:"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val KEY_MATERIAL = "KyfeinCafe::PML2026::AES256GCM::MasterAndTransaksiKey#v1"

    private val secureRandom = SecureRandom()

    private val secretKey: SecretKeySpec by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
        val keyBytes = digest.digest(KEY_MATERIAL.toByteArray(Charsets.UTF_8))
        SecretKeySpec(keyBytes, "AES")
    }

    fun isEncrypted(value: String?): Boolean = value?.startsWith(PREFIX) == true

    fun encrypt(plainText: String?): String? {
        if (plainText.isNullOrBlank()) return plainText
        if (isEncrypted(plainText)) return plainText
        val iv = ByteArray(IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        val encoded = Base64.encode(combined)
        return "$PREFIX$encoded"
    }

    fun decrypt(storedValue: String?): String? {
        if (storedValue == null) return null
        if (!isEncrypted(storedValue)) return storedValue
        return try {
            val raw = Base64.decode(storedValue.removePrefix(PREFIX))
            if (raw.size <= IV_LENGTH_BYTES) return storedValue
            val iv = raw.copyOfRange(0, IV_LENGTH_BYTES)
            val cipherBytes = raw.copyOfRange(IV_LENGTH_BYTES, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            storedValue
        }
    }

    fun encryptDouble(value: Double?): String? {
        if (value == null) return null
        return encrypt(value.toString())
    }

    fun decryptDouble(raw: Any?, fallback: Double = 0.0): Double {
        if (raw == null) return fallback
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> {
                val plain = decrypt(raw)?.trim()?.replace(",", ".")
                plain?.toDoubleOrNull() ?: fallback
            }
            else -> fallback
        }
    }

    fun decryptDoubleOrNull(raw: Any?): Double? {
        if (raw == null) return null
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> {
                val plain = decrypt(raw)?.trim()?.replace(",", ".")
                plain?.toDoubleOrNull()
            }
            else -> null
        }
    }
}
