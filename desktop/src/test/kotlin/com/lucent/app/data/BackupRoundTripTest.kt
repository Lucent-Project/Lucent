package com.lucent.app.data
import com.lucent.app.platform.DesktopPlatformContext

import com.lucent.app.platform.PlatformContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import okio.buffer
import okio.use

class BackupRoundTripTest {

    private class TestContext(dir: File) : DesktopPlatformContext() {
        override val filesDir: File = dir
        override val cacheDir: File = File(dir, "cache").apply { mkdirs() }
    }

    private class TestHarnessHost(private val dir: File) : com.lucent.app.harness.HarnessHost {
        override val android: Boolean = false
        override fun defaultWorkspacePath(): String { val f = File(dir, "Lucent"); f.mkdirs(); return f.path }
        override fun filesDirPath(): String { dir.mkdirs(); return dir.path }
        override fun cacheDirPath(): String { val f = File(dir, "cache"); f.mkdirs(); return f.path }
    }

    private fun freshDir(): File =
        File(System.getProperty("java.io.tmpdir"), "lucent-backup-test-${System.nanoTime()}")
            .apply { mkdirs() }

    private suspend fun use(dir: File, block: suspend () -> Unit) {
        LocalSecrets.filesDirOverride = dir
        LocalSecrets.resetForTesting()
        DataKeys.resetCacheForTesting()
        try {
            block()
        } finally {
            LocalSecrets.filesDirOverride = null
            LocalSecrets.resetForTesting()
            DataKeys.resetCacheForTesting()
        }
    }

    private fun seedDb(db: AppDatabase) = runBlocking {
        db.noteDao.insert(
            Note(title = "Osaka trip", body = "Takoyaki and a very determined pigeon", updatedAt = 1700000000000)
        )
        db.taskDao.insert(
            Task(title = "Book shinkansen", isDone = false, createdAt = 1700000001000, notes = "window seat")
        )
        db.chatConversationDao.insert(ChatConversation(title = "Trip chat", createdAt = 1700000002000))
        db.chatDao.insert(
            ChatMessage(role = "user", content = "where is the best okonomiyaki?", timestamp = 1700000003000)
        )
        db.chatDao.insert(
            ChatMessage(
                role = "assistant",
                content = "Osaka, obviously.",
                timestamp = 1700000004000,
                reasoningBlocks = """[{"type":"thinking","thinking":"keep it short","signature":"sig"}]""",
                reasoningText = "the person wants a city"
            )
        )
    }

    @Test
    fun exportImportRoundTripPreservesContent() = runBlocking {
        val dir = freshDir()
        use(dir) {
            val context = TestContext(dir)
            val db = DesktopAppDatabase.createForTesting(context)
            seedDb(db)
            val settings = createSettingsRepository(context)
            settings.setThemeMode("dark")
            settings.setPalette("OCEAN")
            settings.setAppLanguage("zh")
            settings.setSplashStyle("avatar")

            val notes = db.noteDao.getAllOnce()
            val tasks = db.taskDao.getAllOnce()
            val chats = db.chatDao.getAllOnce()
            val conversations = db.chatConversationDao.getAllOnce()

            val manifest = BackupManifestBuilder.build(
                context = context,
                notes = notes,
                tasks = tasks,
                noteVersions = emptyList(),
                taskVersions = emptyList(),
                chats = chats,
                conversations = conversations,
                settings = settings,
                inlineAttachments = false,
                modules = BackupManager.DEFAULT_MODULES
            ).toString()

            val dir2 = freshDir()
            use(dir2) {
                val context2 = TestContext(dir2)
                val db2 = DesktopAppDatabase.createForTesting(context2)
                val settings2 = createSettingsRepository(context2)
                BackupImporter.import(context2, db2, settings2, manifest)

                val restoredNotes = db2.noteDao.getAllOnce()
                assertEquals(1, restoredNotes.size)
                assertEquals("Osaka trip", restoredNotes[0].title)
                assertEquals("Takoyaki and a very determined pigeon", restoredNotes[0].body)

                val restoredTasks = db2.taskDao.getAllOnce()
                assertEquals(1, restoredTasks.size)
                assertEquals("Book shinkansen", restoredTasks[0].title)
                assertEquals("window seat", restoredTasks[0].notes)

                val restoredChats = db2.chatDao.getAllOnce()
                assertEquals(2, restoredChats.size)
                assertEquals(
                    "the person wants a city",
                    restoredChats.first { it.role == "assistant" }.reasoningText
                )
                assertTrue(
                    restoredChats.first { it.role == "assistant" }
                        .reasoningBlocks.orEmpty().contains("keep it short")
                )
                assertEquals(1, db2.chatConversationDao.getAllOnce().size)

                assertEquals("dark", settings2.themeMode.first())
                assertEquals("OCEAN", settings2.palette.first())
                assertEquals("zh", settings2.appLanguage.first())
                assertEquals("avatar", settings2.splashStyle.first())
            }
        }
    }

    @Test
    fun truncatedManifestIsRefusedWithoutPartialApply() = runBlocking {
        val dir = freshDir()
        use(dir) {
            val context = TestContext(dir)
            val db = DesktopAppDatabase.createForTesting(context)
            seedDb(db)

            val truncated = """{"version":1,"notes":["""
            assertFailsWith<SerializationException> {
                BackupImporter.import(context, db, createSettingsRepository(context), truncated)
            }

            assertEquals(1, db.noteDao.getAllOnce().size)
            assertEquals(1, db.taskDao.getAllOnce().size)
            assertEquals(2, db.chatDao.getAllOnce().size)
        }
    }

    @Test
    fun harnessHomeRoundTripsThroughBackupAndRestore() = runBlocking {
        val dir = freshDir()
        use(dir) {
            val context = TestContext(dir)
            val previousHost = com.lucent.app.harness.HarnessRuntime.host
            com.lucent.app.harness.HarnessRuntime.host = TestHarnessHost(dir)
            try {
                val db = DesktopAppDatabase.createForTesting(context)
                val settings = createSettingsRepository(context)
                val harnessHome = java.io.File(com.lucent.app.harness.HarnessRuntime.homePath())
                File(harnessHome, "todos").mkdirs()
                File(harnessHome, "todos").resolve("today.json").writeText("""{"items":["buy milk"]}""")
                File(harnessHome, "memory").mkdirs()
                File(harnessHome, "memory").resolve("notes.md").writeText("the assistant remembers")
                File(harnessHome, "harness_audit.jsonl").writeText("""{"event":"started"}""" + "\n")

                assertTrue(harnessHome.resolve("todos/today.json").exists())

                val payload = okio.Buffer()
                BackupManager.exportEncrypted(
                    context, db, settings, payload, null,
                    BackupManager.BackupSelection(modules = BackupManager.DEFAULT_MODULES)
                )

                File(harnessHome, "todos").deleteRecursively()
                File(harnessHome, "memory").deleteRecursively()
                File(harnessHome, "harness_audit.jsonl").delete()
                assertTrue(!harnessHome.resolve("todos/today.json").exists())

                val dir2 = freshDir()
                use(dir2) {
                    val context2 = TestContext(dir2)
                    com.lucent.app.harness.HarnessRuntime.host = TestHarnessHost(dir2)
                    val db2 = DesktopAppDatabase.createForTesting(context2)
                    val settings2 = createSettingsRepository(context2)
                    val bytes = payload.readByteArray()

                    val preview = BackupManager.inspect(context2, bytes, null)
                    assertEquals(3, preview.harnessFiles)
                    assertTrue(preview.harnessBytes > 0L)
                    assertTrue(BackupManager.BackupModule.HARNESS in preview.modules)

                    BackupManager.commit(
                        context2, db2, settings2, preview,
                        modules = setOf(BackupManager.BackupModule.HARNESS),
                        source = BackupManager.BackupSource { okio.Buffer().write(bytes) }
                    )

                    val restoredHome = java.io.File(com.lucent.app.harness.HarnessRuntime.homePath())
                    assertEquals(
                        """{"items":["buy milk"]}""",
                        restoredHome.resolve("todos/today.json").readText()
                    )
                    assertEquals(
                        "the assistant remembers",
                        restoredHome.resolve("memory/notes.md").readText()
                    )
                    assertEquals(
                        """{"event":"started"}""" + "\n",
                        restoredHome.resolve("harness_audit.jsonl").readText()
                    )
                }
            } finally {
                com.lucent.app.harness.HarnessRuntime.host = previousHost
            }
        }
    }

    @Test
    fun harnessEntriesStayOutOfTheRestoreWhenTheModuleIsAbsent() = runBlocking {
        val dir = freshDir()
        use(dir) {
            val context = TestContext(dir)
            val previousHost = com.lucent.app.harness.HarnessRuntime.host
            com.lucent.app.harness.HarnessRuntime.host = TestHarnessHost(dir)
            try {
                val db = DesktopAppDatabase.createForTesting(context)
                val settings = createSettingsRepository(context)
                val harnessHome = java.io.File(com.lucent.app.harness.HarnessRuntime.homePath())
                File(harnessHome, "todos").mkdirs()
                File(harnessHome, "todos").resolve("today.json").writeText("original")

                val payload = okio.Buffer()
                BackupManager.exportEncrypted(
                    context, db, settings, payload, null,
                    BackupManager.BackupSelection(modules = BackupManager.DEFAULT_MODULES)
                )

                File(harnessHome, "todos/today.json").writeText("local edit")

                val dir2 = freshDir()
                use(dir2) {
                    val context2 = TestContext(dir2)
                    com.lucent.app.harness.HarnessRuntime.host = TestHarnessHost(dir2)
                    val db2 = DesktopAppDatabase.createForTesting(context2)
                    val settings2 = createSettingsRepository(context2)
                    val bytes = payload.readByteArray()
                    val preview = BackupManager.inspect(context2, bytes, null)

                    BackupManager.commit(
                        context2, db2, settings2, preview,
                        modules = setOf(BackupManager.BackupModule.NOTES),
                        source = BackupManager.BackupSource { okio.Buffer().write(bytes) }
                    )

                    val restoredHome = java.io.File(com.lucent.app.harness.HarnessRuntime.homePath())
                    assertTrue(!restoredHome.resolve("todos/today.json").exists())
                }
            } finally {
                com.lucent.app.harness.HarnessRuntime.host = previousHost
            }
        }
    }

    @Test
    fun backupManifestCoversEverySettingsKey() {
        val backable = setOf(
            "themeMode", "palette", "dynamicColorEnabled", "font", "fontLibrary",
            "splashEnabled", "splashStyle",
            "assistantName", "assistantStyle",
            "memoryTier", "memoryTierLocal", "webSearchEnabled", "typingHaptics", "markdownEnabled",
            "agentMode", "reasoning", "webSearchEngine",
            "linksEnabled", "backgroundAnimationEnabled", "appLanguage", "notesSort",
            "tasksSort", "notebooksSort", "systemIntegrationEnabled", "startupLoggingEnabled",
            "savedSearches", "customTemplates", "templateDraft", "hiddenTemplates",
            "cloudEnabled", "cloudProvider", "cloudUrl", "cloudUser", "cloudPasswordEnc",
            "cloudFolder", "cloudAutoBackup",
            "noteHistoryEnabled", "taskHistoryEnabled",
            "pwFirstRoundLimit", "pwLaterRoundLimit",
            "pwSelfDestructEnabled", "pwSelfDestructThreshold",
            "richTextEnabled", "openLinksExternally",
            "assistantConfirmToolsEnabled", "smallModelModeEnabled",
            "crashShieldEnabled", "blackoutEnabled",
            "autoUpdateEnabled", "privilegedEnabled",
            "localModelEnabled", "localToolsEnabled", "localGpuEnabled",
            "localBackgroundReply", "localModelManifest",
            "baseUrl", "apiSpec", "apiKeyEncrypted", "model", "apiProfiles", "apiProfileSelected"
        )
        val manifestSource = listOf(
            File("shared/src/commonMain/kotlin/com/lucent/app/data/BackupManifest.kt"),
            File("../shared/src/commonMain/kotlin/com/lucent/app/data/BackupManifest.kt"),
            File("${System.getProperty("user.dir")}/../shared/src/commonMain/kotlin/com/lucent/app/data/BackupManifest.kt")
        ).firstOrNull { it.exists() } ?: error("cannot locate BackupManifest.kt from ${System.getProperty("user.dir")}")
        val source = manifestSource.readText()
        for (key in backable) {
            assertTrue(
                source.contains(".put(\"$key\"") || source.contains("\"$key\""),
                "settings key '$key' is not written by BackupManifestBuilder — a restore would silently reset it (Working Guide rule 5)"
            )
        }
    }

    @Test
    fun streamingAttachmentsCoverPhotoAndCloudPasswordRoundTrip() = runBlocking {
        val dir = freshDir()
        use(dir) {
            val context = TestContext(dir)
            val db = DesktopAppDatabase.createForTesting(context)
            val settings = createSettingsRepository(context)

            val attBytes = ByteArray(8192) { (it % 241).toByte() }
            val attId = AttachmentStore.importBytes(context, attBytes) ?: error("attachment import failed")
            val serializedAtts = Attachments.serialize(
                listOf(Attachment(mime = "application/pdf", data = attId, name = "report.pdf"))
            )
            db.noteDao.insert(
                Note(
                    title = "Streaming attachment note",
                    body = "Check attached report",
                    attachments = serializedAtts,
                    updatedAt = 1700000010000
                )
            )

            val coverBytes = "fake-notebook-cover-png-payload".encodeToByteArray()
            val coverId = AttachmentStore.importBytes(context, coverBytes) ?: error("cover import failed")
            db.notebookDao.insert(
                Notebook(
                    title = "Travel",
                    color = "photo:$coverId",
                    createdAt = 1700000011000,
                    updatedAt = 1700000011000
                )
            )

            val localCloudEnc = CloudPasswordCodec.encodeLocal("webdav-secret-99")
            assertEquals("webdav-secret-99", CloudPasswordCodec.decodeLocal(localCloudEnc))
            val portableCloudEnc = CloudPasswordCodec.encodeForBackup(localCloudEnc)
            assertTrue(portableCloudEnc.startsWith("p1:"))
            settings.setCloudPasswordEnc(localCloudEnc)

            val payload = okio.Buffer()
            BackupManager.exportEncrypted(
                context = context,
                db = db,
                settings = settings,
                sink = payload,
                password = "backup-pw-1",
                selection = BackupManager.BackupSelection(modules = BackupManager.DEFAULT_MODULES)
            )
            val bytes = payload.readByteArray()

            val dir2 = freshDir()
            use(dir2) {
                val context2 = TestContext(dir2)
                val db2 = DesktopAppDatabase.createForTesting(context2)
                val settings2 = createSettingsRepository(context2)
                val preview = BackupManager.inspect(context2, bytes, "backup-pw-1")
                assertTrue(preview.attachmentBytes >= attBytes.size.toLong())

                BackupManager.commit(
                    context = context2,
                    db = db2,
                    settings = settings2,
                    preview = preview,
                    modules = BackupManager.DEFAULT_MODULES,
                    source = BackupManager.BackupSource { okio.Buffer().write(bytes) }
                )

                val restoredNotes = db2.noteDao.getAllOnce()
                assertEquals(1, restoredNotes.size)
                val restoredAtt = Attachments.parse(restoredNotes[0].attachments).single()
                assertEquals("report.pdf", restoredAtt.name)
                val restoredByRead = AttachmentStore.readBytes(context2, restoredAtt.data)
                assertContentEquals(attBytes, restoredByRead)
                val restoredBySource = AttachmentStore.openSource(context2, restoredAtt.data)
                    ?.buffer()
                    ?.use { it.readByteArray() }
                assertContentEquals(attBytes, restoredBySource)

                val restoredNotebooks = db2.notebookDao.getAllOnce()
                assertEquals(1, restoredNotebooks.size)
                assertTrue(restoredNotebooks[0].color.startsWith("photo:"))
                val restoredCoverId = restoredNotebooks[0].color.removePrefix("photo:")
                assertContentEquals(coverBytes, AttachmentStore.readBytes(context2, restoredCoverId))

                assertEquals("webdav-secret-99", CloudPasswordCodec.decodeLocal(settings2.cloudPasswordEnc.first()))
            }
        }
    }
}
