package com.lucent.app.data
import com.lucent.app.platform.filesDir

import com.lucent.app.platform.PlatformContext
import okio.Path.Companion.toPath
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

    private fun keyDir(context: PlatformContext): okio.Path =
        (context.filesDir / KEY_DIR).also { okio.FileSystem.SYSTEM.createDirectories(it) }

    private fun decodeKey(base64: String): ByteArray? {
        if (base64.isEmpty()) return null
        val bytes = try {
            java.util.Base64.getDecoder().decode(base64)
        } catch (t: Throwable) {
            null
        }
        return if (bytes != null && bytes.size == KEY_BYTES) bytes else null
    }

    private fun atomicWrite(file: File, contents: String): Boolean {
        val temp = java.io.File(file.parent, "${file.name}.tmp")
        return try {
            java.io.FileOutputStream(temp).use { out ->
                out.write(contents.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (AtomicFiles.replace(temp, file)) true else { okio.FileSystem.SYSTEM.delete(temp.toString().toPath()); false }
        } catch (t: Throwable) {
            okio.FileSystem.SYSTEM.delete(temp.toString().toPath())
            false
        }
    }

    private fun readPrimaryKey(context: PlatformContext, fileName: String): ByteArray? {
        val file = java.io.File(keyDir(context).toString(), fileName)
        if (!okio.FileSystem.SYSTEM.exists(file.toString().toPath())) return null
        val stored = try { file.readText() } catch (_: Throwable) { "" }
        return decodeKey(LocalSecrets.decrypt(stored))
    }

    private fun getOrCreate(context: PlatformContext, fileName: String): ByteArray {
        val file = java.io.File(keyDir(context).toString(), fileName)
        if (okio.FileSystem.SYSTEM.exists(file.toString().toPath())) {
            val stored = try { file.readText() } catch (t: Throwable) { "" }
            decodeKey(LocalSecrets.decrypt(stored))?.let { return it }
            throw IllegalStateException(
                "The encryption key in $fileName could not be read. Data protected by it cannot " +
                    "be decrypted on this machine; restore from a .lcb backup."
            )
        }
        val fresh = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val freshBase64 = java.util.Base64.getEncoder().encodeToString(fresh)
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
        java.io.File(keyDir(context).toString(), DATABASE_KEY_FILE).exists()

    actual fun bindRecoveryPassphrase(context: PlatformContext, passphrase: String) {
        if (passphrase.isEmpty()) return
        synchronized(lock) {
            val dir = keyDir(context).toString()
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                val keyBytes = runCatching {
                    val file = java.io.File(dir, fileName)
                    if (file.exists()) readPrimaryKey(context, fileName) else getOrCreate(context, fileName)
                }.getOrNull() ?: continue
                val wrapped = UserKeyRecovery.wrap(passphrase, keyBytes)
                if (wrapped.isNotEmpty()) {
                    atomicWrite(java.io.File(dir, fileName + RECOVERY_SUFFIX), wrapped)
                }
            }
        }
    }

    actual fun clearRecoveryPassphrase(context: PlatformContext) {
        synchronized(lock) {
            val dir = keyDir(context).toString()
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                java.io.File(dir, fileName + RECOVERY_SUFFIX).delete()
            }
        }
    }

    actual fun recoverWithPassphrase(context: PlatformContext, passphrase: String): Boolean {
        if (passphrase.isEmpty()) return false
        var recoveredAny = false
        synchronized(lock) {
            val dir = keyDir(context).toString()
            for (fileName in listOf(DATABASE_KEY_FILE, ATTACHMENT_KEY_FILE)) {
                val file = java.io.File(dir, fileName)
                val recoveryFile = java.io.File(dir, fileName + RECOVERY_SUFFIX)
                val primaryBytes = readPrimaryKey(context, fileName)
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
                val b64 = java.util.Base64.getEncoder().encodeToString(unwrapped)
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
