package com.lucent.app.data
import okio.sink
import okio.Path.Companion.toPath
import com.lucent.app.platform.applicationContext

import com.lucent.app.AppScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.lucent.app.platform.PlatformContext

actual object AutoBackupRunner {

    private const val CHECK_INTERVAL_MS = 15L * 60L * 1000L

    private var loop: Job? = null

    actual fun ensureStarted(context: PlatformContext) {
        if (loop?.isActive == true) return
        val appContext = context.applicationContext
        loop = AppScope.io.launch {
            while (true) {
                try {
                    val settings = createSettingsRepository(appContext)
                    val state = settings.autoBackupOnce()
                    if (AutoBackup.isDue(state)) runOnce(appContext, settings, state)
                } catch (_: Throwable) {
                }
                delay(CHECK_INTERVAL_MS)
            }
        }
    }

    actual suspend fun runNow(context: PlatformContext): String? {
        val appContext = context.applicationContext
        val settings = createSettingsRepository(appContext)
        val state = settings.autoBackupOnce()
        if (state.folderUri.isBlank()) return "no folder"
        return runOnce(appContext, settings, state)
    }

    private suspend fun runOnce(
        appContext: PlatformContext,
        settings: SettingsRepository,
        state: AutoBackup.State
    ): String? {
        val now = System.currentTimeMillis()
        val name = AutoBackup.fileNameFor(now)
        return try {
            writeBackup(appContext, state.folderUri, name)
            val existing = listOurFiles(appContext, state.folderUri)
            AutoBackup.filesToDelete(existing, state.keep).forEach {
                runCatching { deleteFile(appContext, state.folderUri, it) }
            }
            settings.setAutoBackup(state.copy(lastRunAt = now, lastError = ""))
            null
        } catch (t: Throwable) {
            val reason = t.message ?: t::class.java.simpleName
            settings.setAutoBackup(state.copy(lastError = reason))
            reason
        }
    }
}


private suspend fun writeBackup(context: PlatformContext, folderUri: String, name: String) {
    val tree = android.net.Uri.parse(folderUri)
    val resolver = context.contentResolver
    val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(
        tree, android.provider.DocumentsContract.getTreeDocumentId(tree)
    )
    val file = android.provider.DocumentsContract.createDocument(
        resolver, parent, "application/octet-stream", name
    ) ?: throw java.io.IOException("could not create $name")
    val db = createAppDatabase(context)
    val settings = createSettingsRepository(context)
    resolver.openOutputStream(file)?.use { out ->
        val passwords = settings.autoBackupPasswordsOnce()
        val staging = java.io.File(java.io.File(context.getCacheDir().toString()).apply { mkdirs() }, "autobackup-${System.nanoTime()}.lcb.tmp")
        try {
            java.io.FileOutputStream(staging).use { stageOut ->
                if (passwords.isNotEmpty()) {
                    val q = settings.autoBackupRecoveryQuestionOnce()
                    val a = settings.autoBackupRecoveryAnswerOnce()
                    val dek = secureRandomBytes(32)
                    val envelope = if (q.isNotBlank() && a.isNotBlank()) BackupRecovery.createForKey(q, a, dek) else null
                    BackupManager.exportEncrypted(context, db, settings, stageOut.sink(), password = null, passwords = passwords, recovery = envelope, dek = dek)
                } else {
                    BackupManager.exportEncrypted(context, db, settings, stageOut.sink(), null)
                }
            }
            java.io.FileInputStream(staging).use { input -> input.copyTo(out, 1 shl 16) }
            out.flush()
            uploadAutoBackupToCloud(context, name, staging, passwords.isNotEmpty())
        } finally {
            staging.delete()
        }
    } ?: throw java.io.IOException("could not open $name")
}

private fun listOurFiles(context: PlatformContext, folderUri: String): List<String> {
    val tree = android.net.Uri.parse(folderUri)
    val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
        tree, android.provider.DocumentsContract.getTreeDocumentId(tree)
    )
    val out = ArrayList<String>()
    context.contentResolver.query(
        children,
        arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null, null, null
    )?.use { c -> while (c.moveToNext()) out.add(c.getString(0) ?: "") }
    return out
}

private fun deleteFile(context: PlatformContext, folderUri: String, name: String) {
    val tree = android.net.Uri.parse(folderUri)
    val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
        tree, android.provider.DocumentsContract.getTreeDocumentId(tree)
    )
    context.contentResolver.query(
        children,
        arrayOf(
            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
        ),
        null, null, null
    )?.use { c ->
        while (c.moveToNext()) {
            if (c.getString(1) == name) {
                val doc = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                android.provider.DocumentsContract.deleteDocument(context.contentResolver, doc)
                return
            }
        }
    }
}

private suspend fun uploadAutoBackupToCloud(context: PlatformContext, name: String, file: java.io.File, passwordProtected: Boolean) {
    val repo = createSettingsRepository(context)
    val cloudOn = runCatching {
        repo.cloudEnabled.first() && repo.cloudAutoBackup.first() &&
            repo.cloudUrl.first().isNotBlank() && repo.cloudUser.first().isNotBlank()
    }.getOrDefault(false)
    if (!cloudOn) return
    if (!passwordProtected) {
        StartupLog.event(context, "autobackup: cloud upload skipped because no backup password is set")
        return
    }
    val result = runCatching {
        val cfg = CloudSync.Config(
            url = repo.cloudUrl.first(),
            user = repo.cloudUser.first(),
            password = CloudPasswordCodec.decodeLocal(repo.cloudPasswordEnc.first()),
            folder = repo.cloudFolder.first().ifBlank { "Lucent" }
        )
        CloudSync.uploadFile(cfg, name, file.absolutePath.toPath()).getOrThrow()
    }
    result.exceptionOrNull()?.let { StartupLog.event(context, "autobackup: cloud upload failed (${it.message})") }
}
