package com.lucent.app.data
import com.lucent.app.platform.applicationContext
import com.lucent.app.platform.filesDir

import com.lucent.app.platform.PlatformContext
import java.io.File
import java.security.SecureRandom

actual object DataKeys {

    private const val KEY_DIR = "keys"
    private const val ATTACHMENT_KEY_FILE = "attachments.key"
    private const val DATABASE_KEY_FILE = "database.key"
    private const val RECOVERY_SUFFIX = ".recovery"
    private const val KEY_BYTES = 32

    private val lock = Any()
    @Volatile private var attachmentKey: ByteArray? = null
    @Volatile private var databaseKeyHex: String? = null

    private fun keyDir(context: PlatformContext): File =
        File(context.applicationContext.filesDir, KEY_DIR).apply { if (!exists()) mkdirs() }

    private fun decodeKey(base64: String): ByteArray? {
        if (base64.isEmpty()) return null
        val bytes = try {
            android.util.Base64.decode(base64, android.util.Base64.NO_WRAP)
        } catch (t: Throwable) {
            null
        }
        return if (bytes != null && bytes.size == KEY_BYTES) bytes else null
    }

    private fun atomicWrite(file: File, contents: String): Boolean {
        val temp = File(file.parentFile, "${file.name}.tmp")
        return try {
            temp.writeText(contents)
            if (temp.renameTo(file)) true else { temp.delete(); false }
        } catch (t: Throwable) {
            temp.delete()
            false
        }
    }

    private fun readPrimaryKey(appContext: PlatformContext, fileName: String): ByteArray? {
        val file = File(keyDir(appContext), fileName)
        if (!file.exists()) return null
        val stored = try { file.readText() } catch (t: Throwable) { "" }
        return decodeKey(LocalSecrets.decrypt(stored))
    }

    private fun getOrCreate(context: PlatformContext, fileName: String): ByteArray {
        val appContext = context.applicationContext
        val file = File(keyDir(appContext), fileName)
        val recoveryFile = File(keyDir(appContext), fileName + RECOVERY_SUFFIX)

        if (file.exists() || recoveryFile.exists()) {
            val primaryBytes = readPrimaryKey(appContext, fileName)

            if (primaryBytes != null) {
                if (recoveryFile.exists()) {
                    val existing = try { recoveryFile.readText() } catch (_: Throwable) { "" }
                    if (!UserKeyRecovery.isUserWrapped(existing)) {
                        recoveryFile.delete()
                    }
                }
                return primaryBytes
            }

            val storedRecovery = if (recoveryFile.exists()) {
                try { recoveryFile.readText() } catch (_: Throwable) { "" }
            } else ""

            if (storedRecovery.isNotEmpty() && !UserKeyRecovery.isUserWrapped(storedRecovery)) {
                val legacyBytes = decodeKey(RecoverableSecret.decrypt(appContext, storedRecovery))
                if (legacyBytes != null) {
                    val rewrapped = LocalSecrets.encrypt(
                        android.util.Base64.encodeToString(legacyBytes, android.util.Base64.NO_WRAP)
                    )
                    if (rewrapped.isNotEmpty() && atomicWrite(file, rewrapped)) {
                        recoveryFile.delete()
                    }
                    return legacyBytes
                }
            }

            throw IllegalStateException(
                "The encryption key in $fileName could not be read by the Keystore. " +
                    "Unlock with your App Lock password to recover it, or restore from a .lcb backup."
            )
        }

        val fresh = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val freshBase64 = android.util.Base64.encodeToString(fresh, android.util.Base64.NO_WRAP)
        if (!atomicWrite(file, LocalSecrets.encrypt(freshBase64))) {
            throw IllegalStateException("Could not store the encryption key")
        }
        return fresh
    }

    actual fun attachmentKey(context: PlatformContext): ByteArray {
        attachmentKey?.let { return it }
        synchronized(lock) {
            attachmentKey?.let { return it }
            val key = getOrCreate(context, ATTACHMENT_KEY_FILE)
            attachmentKey = key
            return key
        }
    }

    actual fun databasePassphrase(context: PlatformContext): String {
        databaseKeyHex?.let { return it }
        synchronized(lock) {
            databaseKeyHex?.let { return it }
            val bytes = getOrCreate(context, DATABASE_KEY_FILE)
            val hex = bytes.joinToString("") { "%02x".format(it) }
            val passphrase = "x'$hex'"
            databaseKeyHex = passphrase
            return passphrase
        }
    }

    actual fun hasDatabaseKey(context: PlatformContext): Boolean =
        File(keyDir(context.applicationContext), DATABASE_KEY_FILE).exists()

    actual fun bindRecoveryPassphrase(context: PlatformContext, passphrase: String) {
        if (passphrase.isEmpty()) return
        val appContext = context.applicationContext
        synchronized(lock) {
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                val keyBytes = runCatching {
                    val file = File(keyDir(appContext), fileName)
                    if (file.exists()) readPrimaryKey(appContext, fileName) else getOrCreate(appContext, fileName)
                }.getOrNull() ?: continue
                val wrapped = UserKeyRecovery.wrap(passphrase, keyBytes)
                if (wrapped.isNotEmpty()) {
                    val recoveryFile = File(keyDir(appContext), fileName + RECOVERY_SUFFIX)
                    atomicWrite(recoveryFile, wrapped)
                }
            }
        }
    }

    actual fun clearRecoveryPassphrase(context: PlatformContext) {
        val appContext = context.applicationContext
        synchronized(lock) {
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                File(keyDir(appContext), fileName + RECOVERY_SUFFIX).delete()
            }
        }
    }

    actual fun recoverWithPassphrase(context: PlatformContext, passphrase: String): Boolean {
        if (passphrase.isEmpty()) return false
        val appContext = context.applicationContext
        var recoveredAny = false
        synchronized(lock) {
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                val file = File(keyDir(appContext), fileName)
                val recoveryFile = File(keyDir(appContext), fileName + RECOVERY_SUFFIX)
                val primaryBytes = readPrimaryKey(appContext, fileName)
                if (primaryBytes != null) {
                    val existing = if (recoveryFile.exists()) {
                        try { recoveryFile.readText() } catch (_: Throwable) { "" }
                    } else ""
                    if (!UserKeyRecovery.isUserWrapped(existing)) {
                        val wrapped = UserKeyRecovery.wrap(passphrase, primaryBytes)
                        if (wrapped.isNotEmpty()) atomicWrite(recoveryFile, wrapped)
                    }
                    continue
                }
                if (!recoveryFile.exists()) continue
                val stored = try { recoveryFile.readText() } catch (_: Throwable) { "" }
                val unwrapped = UserKeyRecovery.unwrap(passphrase, stored) ?: continue
                val b64 = android.util.Base64.encodeToString(unwrapped, android.util.Base64.NO_WRAP)
                val rewrapped = LocalSecrets.encrypt(b64)
                if (rewrapped.isNotEmpty() && atomicWrite(file, rewrapped)) {
                    if (fileName == ATTACHMENT_KEY_FILE) attachmentKey = unwrapped
                    if (fileName == DATABASE_KEY_FILE) {
                        val hex = unwrapped.joinToString("") { "%02x".format(it) }
                        databaseKeyHex = "x'$hex'"
                    }
                    recoveredAny = true
                }
            }
        }
        return recoveredAny
    }

    actual fun resetCacheForTesting() {
        synchronized(lock) {
            attachmentKey = null
            databaseKeyHex = null
        }
    }
}
