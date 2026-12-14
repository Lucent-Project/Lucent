package com.lucent.app.data

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
object UserKeyRecovery {

    private const val PREFIX = "u1:"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val KEY_BITS = 256
    private const val ITERATIONS = 210_000
    private val AAD = "lucent-user-key-recovery-v1".encodeToByteArray()

    fun isUserWrapped(stored: String): Boolean = stored.trim().startsWith(PREFIX)

    fun wrap(passphrase: String, rawKey: ByteArray): String {
        if (passphrase.isEmpty() || rawKey.size != 32) return ""
        val salt = secureRandomBytes(SALT_LEN)
        val iv = secureRandomBytes(IV_LEN)
        val kek = pbkdf2Sha256(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val sealed = aesGcmEncrypt(kek, iv, rawKey, AAD)
        return PREFIX + Base64.encode(salt + iv + sealed)
    }

    fun unwrap(passphrase: String, stored: String): ByteArray? {
        if (passphrase.isEmpty()) return null
        val trimmed = stored.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        return try {
            val combined = Base64.decode(trimmed.removePrefix(PREFIX))
            if (combined.size <= SALT_LEN + IV_LEN + 16) return null
            val salt = combined.copyOfRange(0, SALT_LEN)
            val iv = combined.copyOfRange(SALT_LEN, SALT_LEN + IV_LEN)
            val sealed = combined.copyOfRange(SALT_LEN + IV_LEN, combined.size)
            val kek = pbkdf2Sha256(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
            val raw = aesGcmDecrypt(kek, iv, sealed, AAD)
            if (raw.size == 32) raw else null
        } catch (_: Throwable) {
            null
        }
    }
}
