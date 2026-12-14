@file:JvmName("DesktopDaosKt")
package com.lucent.app.data

import kotlinx.coroutines.flow.Flow
import java.sql.ResultSet

private fun noteOf(rs: ResultSet) = Note(
    id = rs.getLong("id"),
    title = rs.getString("title"),
    body = rs.getString("body"),
    updatedAt = rs.getLong("updatedAt"),
    tags = rs.getString("tags"),
    attachments = rs.getString("attachments"),
    archived = rs.getInt("archived") != 0,
    archivedAt = rs.longOrNull("archivedAt"),
    pinned = rs.getInt("pinned") != 0,
    color = rs.getString("color"),
    isChecklist = rs.getInt("isChecklist") != 0,
    checklist = rs.getString("checklist"),
    trashedAt = rs.longOrNull("trashedAt"),
    manualOrder = rs.getInt("manualOrder"),
    isDraft = rs.getInt("isDraft") != 0,
    draftSavedAt = rs.longOrNull("draftSavedAt"),
    hidden = rs.getInt("hidden") != 0,
    isDoodle = rs.getInt("isDoodle") != 0,
    doodle = rs.getString("doodle"),
    bodySpans = rs.getString("bodySpans") ?: "",
    formatOverride = rs.stringOrNull("formatOverride")
)

private fun noteEmbeddingOf(rs: ResultSet) = NoteEmbedding(
    noteId = rs.getLong("noteId"),
    model = rs.getString("model"),
    dim = rs.getInt("dim"),
    vec = rs.getBytes("vec"),
    updatedAt = rs.getLong("updatedAt")
)

private fun taskOf(rs: ResultSet) = Task(
    id = rs.getLong("id"),
    title = rs.getString("title"),
    isDone = rs.getInt("isDone") != 0,
    createdAt = rs.getLong("createdAt"),
    attachments = rs.getString("attachments"),
    dueAt = rs.longOrNull("dueAt"),
    notes = rs.getString("notes"),
    completedAt = rs.longOrNull("completedAt"),
    priority = rs.getInt("priority"),
    pinned = rs.getInt("pinned") != 0,
    subtasks = rs.getString("subtasks"),
    repeatRule = rs.getString("repeatRule"),
    reminderEnabled = rs.getInt("reminderEnabled") != 0,
    trashedAt = rs.longOrNull("trashedAt"),
    manualOrder = rs.getInt("manualOrder"),
    isDraft = rs.getInt("isDraft") != 0,
    draftSavedAt = rs.longOrNull("draftSavedAt"),
    hidden = rs.getInt("hidden") != 0,
    notesSpans = rs.getString("notesSpans") ?: "",
    formatOverride = rs.stringOrNull("formatOverride")
)

private fun versionOf(rs: ResultSet) = NoteVersion(
    id = rs.getLong("id"),
    noteId = rs.getLong("noteId"),
    title = rs.getString("title"),
    body = rs.getString("body"),
    tags = rs.getString("tags"),
    isChecklist = rs.getInt("isChecklist") != 0,
    checklist = rs.getString("checklist"),
    savedAt = rs.getLong("savedAt")
)

private fun messageOf(rs: ResultSet) = ChatMessage(
    id = rs.getLong("id"),
    role = rs.getString("role"),
    content = rs.getString("content"),
    timestamp = rs.getLong("timestamp"),
    attachmentMime = rs.stringOrNull("attachmentMime"),
    attachmentData = rs.stringOrNull("attachmentData"),
    attachmentName = rs.stringOrNull("attachmentName"),
    attachmentList = rs.stringOrNull("attachmentList"),
    conversationId = rs.getLong("conversationId"),
    tokens = rs.getInt("tokens"),
    replyToId = rs.getLong("replyToId"),
    agentTrace = rs.stringOrNull("agentTrace"),
    reasoningBlocks = rs.stringOrNull("reasoningBlocks"),
    reasoningText = rs.stringOrNull("reasoningText"),
    quotedRole = rs.stringOrNull("quotedRole"),
    quotedText = rs.stringOrNull("quotedText"),
    batchId = rs.stringOrNull("batchId")
)

private fun conversationOf(rs: ResultSet) = ChatConversation(
    id = rs.getLong("id"),
    title = rs.getString("title"),
    createdAt = rs.getLong("createdAt"),
    updatedAt = rs.getLong("updatedAt")
)

class DesktopNoteDao internal constructor(private val db: Db) : NoteDao {

    override fun getAll(): Flow<List<Note>> = db.watch("notes") { getAllActiveOnce() }

    override fun getArchived(): Flow<List<Note>> = db.watch("notes") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM notes WHERE archived = 1 AND trashedAt IS NULL AND isDraft = 0 AND hidden = 0 " +
                    "ORDER BY COALESCE(archivedAt, updatedAt) DESC"
            ) { it.mapAll(::noteOf) }
        }
    }

    override fun getTrashed(): Flow<List<Note>> = db.watch("notes") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM notes WHERE trashedAt IS NOT NULL AND isDraft = 0 ORDER BY trashedAt DESC"
            ) { it.mapAll(::noteOf) }
        }
    }

    private suspend fun getAllActiveOnce(): List<Note> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM notes WHERE archived = 0 AND trashedAt IS NULL AND isDraft = 0 AND hidden = 0 ORDER BY updatedAt DESC"
        ) { it.mapAll(::noteOf) }
    }

    override suspend fun getAllOnce(): List<Note> = db.use { c ->
        c.queryPrepared("SELECT * FROM notes ORDER BY updatedAt DESC") { it.mapAll(::noteOf) }
    }

    override suspend fun getByIdOnce(id: Long): Note? = db.use { c ->
        c.queryPrepared("SELECT * FROM notes WHERE id = ?", { it.setLong(1, id) }) {
            it.mapAll(::noteOf).firstOrNull()
        }
    }

    override suspend fun getByIds(ids: List<Long>): List<Note> {
        val unique = ids.distinct()
        if (unique.isEmpty()) return emptyList()
        return db.use { c ->
            unique.chunked(500).flatMap { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                c.queryPrepared(
                    "SELECT * FROM notes WHERE id IN ($placeholders)",
                    { ps -> chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) } }
                ) { it.mapAll(::noteOf) }
            }
        }
    }

    override suspend fun searchNotes(text: String, tag: String, archived: Int, trashed: Int, limit: Int): List<Note> {
        val escText = escapeLikePattern(text)
        val escTag = escapeLikePattern(tag)
        return db.use { c ->
            c.queryPrepared(
                """
                SELECT * FROM notes
                WHERE (? = ''
                        OR title LIKE '%' || ? || '%' ESCAPE '\'
                        OR body LIKE '%' || ? || '%' ESCAPE '\'
                        OR tags LIKE '%' || ? || '%' ESCAPE '\'
                        OR checklist LIKE '%' || ? || '%' ESCAPE '\')
                  AND (? = '' OR tags LIKE '%' || ? || '%' ESCAPE '\')
                  AND isDraft = 0
                  AND hidden = 0
                  AND (? = -1 OR archived = ?)
                  AND (? = -1
                        OR (? = 1 AND trashedAt IS NOT NULL)
                        OR (? = 0 AND trashedAt IS NULL))
                ORDER BY pinned DESC, updatedAt DESC
                LIMIT ?
                """.trimIndent(),
                { ps ->
                    ps.setString(1, escText); ps.setString(2, escText); ps.setString(3, escText)
                    ps.setString(4, escText); ps.setString(5, escText)
                    ps.setString(6, escTag); ps.setString(7, escTag)
                    ps.setInt(8, archived); ps.setInt(9, archived)
                    ps.setInt(10, trashed); ps.setInt(11, trashed); ps.setInt(12, trashed)
                    ps.setInt(13, limit)
                }
            ) { it.mapAll(::noteOf) }
        }
    }

    override fun getDrafts(): Flow<List<Note>> = db.watch("notes") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM notes WHERE isDraft = 1 AND trashedAt IS NULL " +
                    "ORDER BY COALESCE(draftSavedAt, updatedAt) DESC"
            ) { it.mapAll(::noteOf) }
        }
    }

    override fun getHidden(): Flow<List<Note>> = db.watch("notes") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM notes WHERE hidden = 1 AND isDraft = 0 AND trashedAt IS NULL ORDER BY updatedAt DESC"
            ) { it.mapAll(::noteOf) }
        }
    }

    override suspend fun draftCountOnce(): Int = db.use { c ->
        c.queryPrepared("SELECT COUNT(*) FROM notes WHERE isDraft = 1 AND trashedAt IS NULL") { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
    }

    override suspend fun maxManualOrderOnce(): Int = db.use { c ->
        c.queryPrepared("SELECT COALESCE(MAX(manualOrder), 0) FROM notes") { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
    }

    override suspend fun insert(note: Note): Long = db.write("notes") { c ->
        c.insertReturningId(
            "INSERT INTO notes (title, body, updatedAt, tags, attachments, archived, archivedAt, " +
                "pinned, color, isChecklist, checklist, trashedAt, manualOrder, isDraft, " +
                "draftSavedAt, hidden, isDoodle, doodle, bodySpans, formatOverride) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setString(1, note.title); ps.setString(2, note.body); ps.setLong(3, note.updatedAt)
            ps.setString(4, note.tags); ps.setString(5, note.attachments)
            ps.setInt(6, if (note.archived) 1 else 0); ps.bindLongOrNull(7, note.archivedAt)
            ps.setInt(8, if (note.pinned) 1 else 0); ps.setString(9, note.color)
            ps.setInt(10, if (note.isChecklist) 1 else 0); ps.setString(11, note.checklist)
            ps.bindLongOrNull(12, note.trashedAt)
            ps.setInt(13, note.manualOrder); ps.setInt(14, if (note.isDraft) 1 else 0)
            ps.bindLongOrNull(15, note.draftSavedAt); ps.setInt(16, if (note.hidden) 1 else 0)
            ps.setInt(17, if (note.isDoodle) 1 else 0); ps.setString(18, note.doodle)
            ps.setString(19, note.bodySpans); ps.bindStringOrNull(20, note.formatOverride)
        }
    }

    override suspend fun update(note: Note) {
        db.write("notes") { c ->
            c.execPrepared(
                "UPDATE notes SET title=?, body=?, updatedAt=?, tags=?, attachments=?, archived=?, " +
                    "archivedAt=?, pinned=?, color=?, isChecklist=?, checklist=?, trashedAt=?, " +
                    "manualOrder=?, isDraft=?, draftSavedAt=?, hidden=?, isDoodle=?, doodle=?, " +
                    "bodySpans=?, formatOverride=? WHERE id=?"
            ) { ps ->
                ps.setString(1, note.title); ps.setString(2, note.body); ps.setLong(3, note.updatedAt)
                ps.setString(4, note.tags); ps.setString(5, note.attachments)
                ps.setInt(6, if (note.archived) 1 else 0); ps.bindLongOrNull(7, note.archivedAt)
                ps.setInt(8, if (note.pinned) 1 else 0); ps.setString(9, note.color)
                ps.setInt(10, if (note.isChecklist) 1 else 0); ps.setString(11, note.checklist)
                ps.bindLongOrNull(12, note.trashedAt)
                ps.setInt(13, note.manualOrder); ps.setInt(14, if (note.isDraft) 1 else 0)
                ps.bindLongOrNull(15, note.draftSavedAt); ps.setInt(16, if (note.hidden) 1 else 0)
                ps.setInt(17, if (note.isDoodle) 1 else 0); ps.setString(18, note.doodle)
                ps.setString(19, note.bodySpans); ps.bindStringOrNull(20, note.formatOverride)
                ps.setLong(21, note.id)
            }
        }
    }

    override suspend fun setPinned(id: Long, pinned: Boolean) {
        db.write("notes") { c ->
            c.execPrepared("UPDATE notes SET pinned=? WHERE id=?") { ps ->
                ps.setInt(1, if (pinned) 1 else 0)
                ps.setLong(2, id)
            }
        }
    }

    override suspend fun setManualOrder(id: Long, order: Int) {
        db.write("notes") { c ->
            c.execPrepared("UPDATE notes SET manualOrder=? WHERE id=?") { ps ->
                ps.setInt(1, order)
                ps.setLong(2, id)
            }
        }
    }

    override suspend fun delete(note: Note) {
        db.write("notes") { c ->
            c.execPrepared("DELETE FROM notes WHERE id=?") { it.setLong(1, note.id) }
        }
    }

    override suspend fun clearAll() {
        db.write("notes") { c -> c.createStatement().use { it.executeUpdate("DELETE FROM notes") } }
    }

    override suspend fun rebuildFts(): List<String> {
        db.use { c ->
            runCatching {
                c.createStatement().use { st ->
                    st.executeUpdate("INSERT INTO notes_fts(notes_fts) VALUES('rebuild')")
                }
            }
        }
        return emptyList()
    }
}

class DesktopNoteEmbeddingDao internal constructor(private val db: Db) : NoteEmbeddingDao {

    override suspend fun upsert(embedding: NoteEmbedding) {
        db.write("note_embeddings") { c ->
            c.execPrepared(
                "INSERT OR REPLACE INTO note_embeddings (noteId, model, dim, vec, updatedAt) VALUES (?, ?, ?, ?, ?)"
            ) { ps ->
                ps.setLong(1, embedding.noteId)
                ps.setString(2, embedding.model)
                ps.setInt(3, embedding.dim)
                ps.setBytes(4, embedding.vec)
                ps.setLong(5, embedding.updatedAt)
            }
        }
    }

    override suspend fun getForModel(model: String): List<NoteEmbedding> = db.use { c ->
        c.queryPrepared("SELECT * FROM note_embeddings WHERE model = ?", { it.setString(1, model) }) {
            it.mapAll(::noteEmbeddingOf)
        }
    }

    override suspend fun getForNote(noteId: Long): List<NoteEmbedding> = db.use { c ->
        c.queryPrepared("SELECT * FROM note_embeddings WHERE noteId = ?", { it.setLong(1, noteId) }) {
            it.mapAll(::noteEmbeddingOf)
        }
    }

    override suspend fun delete(noteId: Long, model: String) {
        db.write("note_embeddings") { c ->
            c.execPrepared("DELETE FROM note_embeddings WHERE noteId = ? AND model = ?") { ps ->
                ps.setLong(1, noteId)
                ps.setString(2, model)
            }
        }
    }

    override suspend fun deleteAllForModel(model: String) {
        db.write("note_embeddings") { c ->
            c.execPrepared("DELETE FROM note_embeddings WHERE model = ?") { it.setString(1, model) }
        }
    }

    override suspend fun clearAll() {
        db.write("note_embeddings") { c ->
            c.createStatement().use { st -> st.executeUpdate("DELETE FROM note_embeddings") }
        }
    }
}

class DesktopNoteVersionDao internal constructor(private val db: Db) : NoteVersionDao {

    override fun getForNote(noteId: Long): Flow<List<NoteVersion>> = db.watch("note_versions") { getForNoteOnce(noteId) }

    override suspend fun getForNoteOnce(noteId: Long): List<NoteVersion> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM note_versions WHERE noteId = ? ORDER BY savedAt DESC",
            { it.setLong(1, noteId) }
        ) { it.mapAll(::versionOf) }
    }

    override suspend fun getAllOnce(): List<NoteVersion> = db.use { c ->
        c.queryPrepared("SELECT * FROM note_versions ORDER BY savedAt DESC") { it.mapAll(::versionOf) }
    }

    override suspend fun countForNote(noteId: Long): Int = db.use { c ->
        c.queryPrepared(
            "SELECT COUNT(*) FROM note_versions WHERE noteId = ?",
            { it.setLong(1, noteId) }
        ) { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }

    override suspend fun insert(version: NoteVersion): Long = db.write("note_versions") { c ->
        c.insertReturningId(
            "INSERT INTO note_versions (noteId, title, body, tags, isChecklist, checklist, savedAt) " +
                "VALUES (?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setLong(1, version.noteId); ps.setString(2, version.title); ps.setString(3, version.body)
            ps.setString(4, version.tags); ps.setInt(5, if (version.isChecklist) 1 else 0)
            ps.setString(6, version.checklist); ps.setLong(7, version.savedAt)
        }
    }

    override suspend fun delete(version: NoteVersion) {
        db.write("note_versions") { c ->
            c.execPrepared("DELETE FROM note_versions WHERE id=?") { it.setLong(1, version.id) }
        }
    }

    override suspend fun deleteForNote(noteId: Long) {
        db.write("note_versions") { c ->
            c.execPrepared("DELETE FROM note_versions WHERE noteId=?") { it.setLong(1, noteId) }
        }
    }

    override suspend fun deleteById(id: Long) {
        db.write("note_versions") { c ->
            c.execPrepared("DELETE FROM note_versions WHERE id=?") { it.setLong(1, id) }
        }
    }

    override suspend fun trimTo(noteId: Long, keep: Int) {
        db.write("note_versions") { c ->
            c.execPrepared(
                "DELETE FROM note_versions WHERE noteId = ? AND id NOT IN (" +
                    "SELECT id FROM note_versions WHERE noteId = ? ORDER BY savedAt DESC LIMIT ?)"
            ) { ps ->
                ps.setLong(1, noteId)
                ps.setLong(2, noteId)
                ps.setInt(3, keep)
            }
        }
    }

    override suspend fun pruneOrphaned() {
        db.write("note_versions") { c ->
            c.createStatement().use {
                it.executeUpdate("DELETE FROM note_versions WHERE noteId NOT IN (SELECT id FROM notes)")
            }
        }
    }

    override suspend fun clearAll() {
        db.write("note_versions") { c -> c.createStatement().use { it.executeUpdate("DELETE FROM note_versions") } }
    }
}

private fun taskVersionOf(rs: ResultSet) = TaskVersion(
    id = rs.getLong("id"),
    taskId = rs.getLong("taskId"),
    title = rs.getString("title"),
    notes = rs.getString("notes"),
    subtasks = rs.getString("subtasks"),
    priority = rs.getInt("priority"),
    dueAt = rs.longOrNull("dueAt"),
    savedAt = rs.getLong("savedAt")
)

class DesktopTaskVersionDao internal constructor(private val db: Db) : TaskVersionDao {

    override fun getForTask(taskId: Long): Flow<List<TaskVersion>> = db.watch("task_versions") { getForTaskOnce(taskId) }

    override suspend fun getForTaskOnce(taskId: Long): List<TaskVersion> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM task_versions WHERE taskId = ? ORDER BY savedAt DESC",
            { it.setLong(1, taskId) }
        ) { it.mapAll(::taskVersionOf) }
    }

    override suspend fun getAllOnce(): List<TaskVersion> = db.use { c ->
        c.queryPrepared("SELECT * FROM task_versions ORDER BY savedAt DESC") { it.mapAll(::taskVersionOf) }
    }

    override suspend fun countForTask(taskId: Long): Int = db.use { c ->
        c.queryPrepared(
            "SELECT COUNT(*) FROM task_versions WHERE taskId = ?",
            { it.setLong(1, taskId) }
        ) { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }

    override suspend fun insert(version: TaskVersion): Long = db.write("task_versions") { c ->
        c.insertReturningId(
            "INSERT INTO task_versions (taskId, title, notes, subtasks, priority, dueAt, savedAt) " +
                "VALUES (?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setLong(1, version.taskId); ps.setString(2, version.title); ps.setString(3, version.notes)
            ps.setString(4, version.subtasks); ps.setInt(5, version.priority)
            ps.bindLongOrNull(6, version.dueAt); ps.setLong(7, version.savedAt)
        }
    }

    override suspend fun delete(version: TaskVersion) {
        db.write("task_versions") { c ->
            c.execPrepared("DELETE FROM task_versions WHERE id=?") { it.setLong(1, version.id) }
        }
    }

    override suspend fun deleteForTask(taskId: Long) {
        db.write("task_versions") { c ->
            c.execPrepared("DELETE FROM task_versions WHERE taskId=?") { it.setLong(1, taskId) }
        }
    }

    override suspend fun deleteById(id: Long) {
        db.write("task_versions") { c ->
            c.execPrepared("DELETE FROM task_versions WHERE id=?") { it.setLong(1, id) }
        }
    }

    override suspend fun trimTo(taskId: Long, keep: Int) {
        db.write("task_versions") { c ->
            c.execPrepared(
                "DELETE FROM task_versions WHERE taskId = ? AND id NOT IN (" +
                    "SELECT id FROM task_versions WHERE taskId = ? ORDER BY savedAt DESC LIMIT ?)"
            ) { ps ->
                ps.setLong(1, taskId)
                ps.setLong(2, taskId)
                ps.setInt(3, keep)
            }
        }
    }

    override suspend fun pruneOrphaned() {
        db.write("task_versions") { c ->
            c.createStatement().use { it.executeUpdate("DELETE FROM task_versions WHERE taskId NOT IN (SELECT id FROM tasks)") }
        }
    }

    override suspend fun clearAll() {
        db.write("task_versions") { c -> c.createStatement().use { it.executeUpdate("DELETE FROM task_versions") } }
    }
}

class DesktopTaskDao internal constructor(private val db: Db) : TaskDao {

    override fun getAll(): Flow<List<Task>> = db.watch("tasks") { getAllOnce() }

    override suspend fun getAllOnce(): List<Task> = db.use { c ->
        c.queryPrepared("SELECT * FROM tasks ORDER BY createdAt DESC") { it.mapAll(::taskOf) }
    }

    override suspend fun getByIdOnce(id: Long): Task? = db.use { c ->
        c.queryPrepared("SELECT * FROM tasks WHERE id = ?", { it.setLong(1, id) }) {
            it.mapAll(::taskOf).firstOrNull()
        }
    }

    override suspend fun getByIds(ids: List<Long>): List<Task> {
        val unique = ids.distinct()
        if (unique.isEmpty()) return emptyList()
        return db.use { c ->
            unique.chunked(500).flatMap { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                c.queryPrepared(
                    "SELECT * FROM tasks WHERE id IN ($placeholders)",
                    { ps -> chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) } }
                ) { it.mapAll(::taskOf) }
            }
        }
    }

    override suspend fun searchTasks(
        text: String,
        done: Int,
        trashed: Int,
        minPriority: Int,
        dueBefore: Long,
        dueAfter: Long,
        limit: Int
    ): List<Task> {
        val escText = escapeLikePattern(text)
        return db.use { c ->
            c.queryPrepared(
                """
                SELECT * FROM tasks
                WHERE (? = ''
                        OR title LIKE '%' || ? || '%' ESCAPE '\'
                        OR notes LIKE '%' || ? || '%' ESCAPE '\'
                        OR subtasks LIKE '%' || ? || '%' ESCAPE '\')
                  AND isDraft = 0
                  AND hidden = 0
                  AND (? = -1 OR isDone = ?)
                  AND (? = -1
                        OR (? = 1 AND trashedAt IS NOT NULL)
                        OR (? = 0 AND trashedAt IS NULL))
                  AND (? = -1 OR priority >= ?)
                  AND (? = -1 OR (dueAt IS NOT NULL AND dueAt <= ?))
                  AND (? = -1 OR (dueAt IS NOT NULL AND dueAt >= ?))
                ORDER BY pinned DESC, priority DESC, COALESCE(dueAt, 9223372036854775807) ASC, createdAt DESC
                LIMIT ?
                """.trimIndent(),
                { ps ->
                    ps.setString(1, escText); ps.setString(2, escText); ps.setString(3, escText); ps.setString(4, escText)
                    ps.setInt(5, done); ps.setInt(6, done)
                    ps.setInt(7, trashed); ps.setInt(8, trashed); ps.setInt(9, trashed)
                    ps.setInt(10, minPriority); ps.setInt(11, minPriority)
                    ps.setLong(12, dueBefore); ps.setLong(13, dueBefore)
                    ps.setLong(14, dueAfter); ps.setLong(15, dueAfter)
                    ps.setInt(16, limit)
                }
            ) { it.mapAll(::taskOf) }
        }
    }

    override fun getActive(): Flow<List<Task>> = db.watch("tasks") {
        db.use { c ->
            c.queryPrepared("SELECT * FROM tasks WHERE isDone = 0 AND trashedAt IS NULL AND isDraft = 0 AND hidden = 0 ORDER BY createdAt DESC") {
                it.mapAll(::taskOf)
            }
        }
    }

    override suspend fun activeCountOnce(): Int = db.use { c ->
        c.queryPrepared("SELECT COUNT(*) FROM tasks WHERE isDone = 0 AND trashedAt IS NULL AND isDraft = 0 AND hidden = 0") { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
    }

    override fun getCompleted(): Flow<List<Task>> = db.watch("tasks") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM tasks WHERE isDone = 1 AND trashedAt IS NULL AND isDraft = 0 AND hidden = 0 " +
                    "ORDER BY COALESCE(completedAt, createdAt) DESC"
            ) { it.mapAll(::taskOf) }
        }
    }

    override fun getTrashed(): Flow<List<Task>> = db.watch("tasks") {
        db.use { c ->
            c.queryPrepared("SELECT * FROM tasks WHERE trashedAt IS NOT NULL AND isDraft = 0 ORDER BY trashedAt DESC") {
                it.mapAll(::taskOf)
            }
        }
    }

    override fun getDrafts(): Flow<List<Task>> = db.watch("tasks") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM tasks WHERE isDraft = 1 AND trashedAt IS NULL " +
                    "ORDER BY COALESCE(draftSavedAt, createdAt) DESC"
            ) { it.mapAll(::taskOf) }
        }
    }

    override fun getHidden(): Flow<List<Task>> = db.watch("tasks") {
        db.use { c ->
            c.queryPrepared(
                "SELECT * FROM tasks WHERE hidden = 1 AND isDraft = 0 AND trashedAt IS NULL ORDER BY createdAt DESC"
            ) { it.mapAll(::taskOf) }
        }
    }

    override suspend fun draftCountOnce(): Int = db.use { c ->
        c.queryPrepared("SELECT COUNT(*) FROM tasks WHERE isDraft = 1 AND trashedAt IS NULL") { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
    }

    override suspend fun maxManualOrderOnce(): Int = db.use { c ->
        c.queryPrepared("SELECT COALESCE(MAX(manualOrder), 0) FROM tasks") { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
    }

    override suspend fun insert(task: Task): Long = db.write("tasks") { c ->
        c.insertReturningId(
            "INSERT INTO tasks (title, isDone, createdAt, attachments, dueAt, notes, completedAt, " +
                "priority, pinned, subtasks, repeatRule, reminderEnabled, trashedAt, manualOrder, " +
                "isDraft, draftSavedAt, hidden, notesSpans, formatOverride) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setString(1, task.title); ps.setInt(2, if (task.isDone) 1 else 0); ps.setLong(3, task.createdAt)
            ps.setString(4, task.attachments); ps.bindLongOrNull(5, task.dueAt); ps.setString(6, task.notes)
            ps.bindLongOrNull(7, task.completedAt); ps.setInt(8, task.priority)
            ps.setInt(9, if (task.pinned) 1 else 0); ps.setString(10, task.subtasks)
            ps.setString(11, task.repeatRule); ps.setInt(12, if (task.reminderEnabled) 1 else 0)
            ps.bindLongOrNull(13, task.trashedAt)
            ps.setInt(14, task.manualOrder); ps.setInt(15, if (task.isDraft) 1 else 0)
            ps.bindLongOrNull(16, task.draftSavedAt); ps.setInt(17, if (task.hidden) 1 else 0)
            ps.setString(18, task.notesSpans); ps.bindStringOrNull(19, task.formatOverride)
        }
    }

    override suspend fun update(task: Task) {
        db.write("tasks") { c ->
            c.execPrepared(
                "UPDATE tasks SET title=?, isDone=?, createdAt=?, attachments=?, dueAt=?, notes=?, " +
                    "completedAt=?, priority=?, pinned=?, subtasks=?, repeatRule=?, reminderEnabled=?, " +
                    "trashedAt=?, manualOrder=?, isDraft=?, draftSavedAt=?, hidden=?, " +
                    "notesSpans=?, formatOverride=? WHERE id=?"
            ) { ps ->
                ps.setString(1, task.title); ps.setInt(2, if (task.isDone) 1 else 0); ps.setLong(3, task.createdAt)
                ps.setString(4, task.attachments); ps.bindLongOrNull(5, task.dueAt); ps.setString(6, task.notes)
                ps.bindLongOrNull(7, task.completedAt); ps.setInt(8, task.priority)
                ps.setInt(9, if (task.pinned) 1 else 0); ps.setString(10, task.subtasks)
                ps.setString(11, task.repeatRule); ps.setInt(12, if (task.reminderEnabled) 1 else 0)
                ps.bindLongOrNull(13, task.trashedAt)
                ps.setInt(14, task.manualOrder); ps.setInt(15, if (task.isDraft) 1 else 0)
                ps.bindLongOrNull(16, task.draftSavedAt); ps.setInt(17, if (task.hidden) 1 else 0)
                ps.setString(18, task.notesSpans); ps.bindStringOrNull(19, task.formatOverride)
                ps.setLong(20, task.id)
            }
        }
    }

    override suspend fun setPinned(id: Long, pinned: Boolean) {
        db.write("tasks") { c ->
            c.execPrepared("UPDATE tasks SET pinned=? WHERE id=?") { ps ->
                ps.setInt(1, if (pinned) 1 else 0)
                ps.setLong(2, id)
            }
        }
    }

    override suspend fun setManualOrder(id: Long, order: Int) {
        db.write("tasks") { c ->
            c.execPrepared("UPDATE tasks SET manualOrder=? WHERE id=?") { ps ->
                ps.setInt(1, order)
                ps.setLong(2, id)
            }
        }
    }

    override suspend fun delete(task: Task) {
        db.write("tasks") { c ->
            c.execPrepared("DELETE FROM tasks WHERE id=?") { it.setLong(1, task.id) }
        }
    }

    override suspend fun clearAll() {
        db.write("tasks") { c -> c.createStatement().use { it.executeUpdate("DELETE FROM tasks") } }
    }

    override suspend fun rebuildFts(): List<String> {
        db.use { c ->
            runCatching {
                c.createStatement().use { st ->
                    st.executeUpdate("INSERT INTO tasks_fts(tasks_fts) VALUES('rebuild')")
                }
            }
        }
        return emptyList()
    }
}

class DesktopChatDao internal constructor(private val db: Db) : ChatDao {

    override fun getAll(): Flow<List<ChatMessage>> = db.watch("chat_messages") { getAllOnce() }

    override suspend fun getAllOnce(): List<ChatMessage> = db.use { c ->
        c.queryPrepared("SELECT * FROM chat_messages ORDER BY timestamp ASC") { it.mapAll(::messageOf) }
    }

    override fun getForConversation(conversationId: Long): Flow<List<ChatMessage>> =
        db.watch("chat_messages") { getForConversationOnce(conversationId) }

    override suspend fun getForConversationOnce(conversationId: Long): List<ChatMessage> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM chat_messages WHERE conversationId = ? ORDER BY timestamp ASC",
            { it.setLong(1, conversationId) }
        ) { it.mapAll(::messageOf) }
    }

    override suspend fun countInConversation(conversationId: Long): Int = db.use { c ->
        c.queryPrepared(
            "SELECT COUNT(*) FROM chat_messages WHERE conversationId = ?",
            { it.setLong(1, conversationId) }
        ) { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }

    override suspend fun conversationContents(): List<ConversationContent> = db.use { c ->
        c.queryPrepared(
            "SELECT conversationId AS conversationId, GROUP_CONCAT(content, ' ') AS content " +
                "FROM chat_messages GROUP BY conversationId"
        ) { it.mapAll { rs -> ConversationContent(rs.getLong("conversationId"), rs.stringOrNull("content")) } }
    }

    override suspend fun insert(message: ChatMessage): Long = db.write("chat_messages") { c ->
        c.insertReturningId(
            "INSERT INTO chat_messages (role, content, timestamp, attachmentMime, attachmentData, " +
                "attachmentName, attachmentList, conversationId, tokens, replyToId, agentTrace, " +
                "reasoningBlocks, reasoningText, quotedRole, quotedText, batchId) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setString(1, message.role); ps.setString(2, message.content); ps.setLong(3, message.timestamp)
            ps.bindStringOrNull(4, message.attachmentMime); ps.bindStringOrNull(5, message.attachmentData)
            ps.bindStringOrNull(6, message.attachmentName); ps.bindStringOrNull(7, message.attachmentList)
            ps.setLong(8, message.conversationId); ps.setInt(9, message.tokens); ps.setLong(10, message.replyToId)
            ps.bindStringOrNull(11, message.agentTrace)
            ps.bindStringOrNull(12, message.reasoningBlocks); ps.bindStringOrNull(13, message.reasoningText)
            ps.bindStringOrNull(14, message.quotedRole); ps.bindStringOrNull(15, message.quotedText)
            ps.bindStringOrNull(16, message.batchId)
        }
    }

    override suspend fun deleteByIds(ids: List<Long>) {
        val unique = ids.distinct()
        if (unique.isEmpty()) return
        db.write("chat_messages") { c ->
            c.inTransaction { conn ->
                unique.chunked(500).forEach { chunk ->
                    val placeholders = chunk.joinToString(",") { "?" }
                    conn.execPrepared("DELETE FROM chat_messages WHERE id IN ($placeholders)") { ps ->
                        chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) }
                    }
                }
            }
        }
    }

    override suspend fun clearConversation(conversationId: Long) {
        db.write("chat_messages") { c ->
            c.execPrepared("DELETE FROM chat_messages WHERE conversationId = ?") {
                it.setLong(1, conversationId)
            }
        }
    }

    override suspend fun clearAll() {
        db.write("chat_messages") { c -> c.createStatement().use { it.executeUpdate("DELETE FROM chat_messages") } }
    }
}

class DesktopChatConversationDao internal constructor(private val db: Db) : ChatConversationDao {

    override fun getAll(): Flow<List<ChatConversation>> = db.watch("chat_conversations") { getAllOnce() }

    override suspend fun getAllOnce(): List<ChatConversation> = db.use { c ->
        c.queryPrepared("SELECT * FROM chat_conversations ORDER BY updatedAt DESC") {
            it.mapAll(::conversationOf)
        }
    }

    override suspend fun getById(id: Long): ChatConversation? = db.use { c ->
        c.queryPrepared("SELECT * FROM chat_conversations WHERE id = ?", { it.setLong(1, id) }) {
            it.mapAll(::conversationOf).firstOrNull()
        }
    }

    override suspend fun insert(conversation: ChatConversation): Long = db.write("chat_conversations") { c ->
        c.insertReturningId(
            "INSERT INTO chat_conversations (title, createdAt, updatedAt) VALUES (?,?,?)"
        ) { ps ->
            ps.setString(1, conversation.title)
            ps.setLong(2, conversation.createdAt)
            ps.setLong(3, conversation.updatedAt)
        }
    }

    override suspend fun update(conversation: ChatConversation) {
        db.write("chat_conversations") { c ->
            c.execPrepared("UPDATE chat_conversations SET title=?, createdAt=?, updatedAt=? WHERE id=?") { ps ->
                ps.setString(1, conversation.title)
                ps.setLong(2, conversation.createdAt)
                ps.setLong(3, conversation.updatedAt)
                ps.setLong(4, conversation.id)
            }
        }
    }

    override suspend fun delete(conversation: ChatConversation) {
        db.write("chat_conversations") { c ->
            c.execPrepared("DELETE FROM chat_conversations WHERE id=?") { it.setLong(1, conversation.id) }
        }
    }

    override suspend fun clearAll() {
        db.write("chat_conversations") { c ->
            c.createStatement().use { it.executeUpdate("DELETE FROM chat_conversations") }
        }
    }
}

private fun notebookOf(rs: ResultSet) = Notebook(
    id = rs.getLong("id"),
    title = rs.getString("title"),
    createdAt = rs.getLong("createdAt"),
    updatedAt = rs.getLong("updatedAt"),
    color = rs.getString("color") ?: "",
    manualOrder = rs.getInt("manualOrder"),
    trashedAt = rs.getLong("trashedAt").let { if (rs.wasNull()) null else it },
    pinned = rs.getInt("pinned") == 1
)

private fun notebookItemOf(rs: ResultSet) = NotebookItem(
    id = rs.getLong("id"),
    notebookId = rs.getLong("notebookId"),
    itemKind = rs.getString("itemKind"),
    itemId = rs.getLong("itemId"),
    addedAt = rs.getLong("addedAt")
)

class DesktopNotebookDao internal constructor(private val db: Db) : NotebookDao {

    override fun getAll(): Flow<List<Notebook>> = db.watch("notebooks") { getAllOnce() }

    override suspend fun getAllOnce(): List<Notebook> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM notebooks WHERE trashedAt IS NULL ORDER BY updatedAt DESC"
        ) { it.mapAll(::notebookOf) }
    }

    override suspend fun getAllIncludingTrashedOnce(): List<Notebook> = db.use { c ->
        c.queryPrepared("SELECT * FROM notebooks ORDER BY updatedAt DESC") { it.mapAll(::notebookOf) }
    }

    override fun getTrashed(): Flow<List<Notebook>> = db.watch("notebooks") { getTrashedOnce() }

    override suspend fun getTrashedOnce(): List<Notebook> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM notebooks WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC"
        ) { it.mapAll(::notebookOf) }
    }

    override suspend fun getByIdOnce(id: Long): Notebook? = db.use { c ->
        c.queryPrepared("SELECT * FROM notebooks WHERE id = ?", { it.setLong(1, id) }) {
            it.mapAll(::notebookOf).firstOrNull()
        }
    }

    override fun itemCounts(): Flow<List<NotebookCount>> = db.watch("notebook_items") {
        db.use { c ->
            c.createStatement().use { st ->
                st.executeQuery(
                    "SELECT notebookId AS notebookId, SUM(CASE WHEN itemKind = 'TASK' THEN 1 ELSE 0 END) AS tasks, SUM(CASE WHEN itemKind = 'NOTE' THEN 1 ELSE 0 END) AS notes FROM notebook_items GROUP BY notebookId"
                ).use { rs ->
                    rs.mapAll { NotebookCount(it.getLong("notebookId"), it.getInt("tasks"), it.getInt("notes")) }
                }
            }
        }
    }

    override fun getItems(notebookId: Long): Flow<List<NotebookItem>> =
        db.watch("notebook_items") { getItemsOnce(notebookId) }

    override suspend fun getItemsOnce(notebookId: Long): List<NotebookItem> = db.use { c ->
        c.queryPrepared(
            "SELECT * FROM notebook_items WHERE notebookId = ? ORDER BY addedAt DESC",
            { it.setLong(1, notebookId) }
        ) { it.mapAll(::notebookItemOf) }
    }

    override suspend fun getItemsByKindOnce(kind: String): List<NotebookItem> = db.use { c ->
        c.queryPrepared("SELECT * FROM notebook_items WHERE itemKind = ?", { it.setString(1, kind) }) {
            it.mapAll(::notebookItemOf)
        }
    }

    override suspend fun getAllItemsOnce(): List<NotebookItem> = db.use { c ->
        c.queryPrepared("SELECT * FROM notebook_items") { it.mapAll(::notebookItemOf) }
    }

    override suspend fun membershipExistsOnce(notebookId: Long, kind: String, itemId: Long): Int = db.use { c ->
        c.queryPrepared(
            "SELECT COUNT(*) FROM notebook_items WHERE notebookId = ? AND itemKind = ? AND itemId = ?",
            { ps ->
                ps.setLong(1, notebookId)
                ps.setString(2, kind)
                ps.setLong(3, itemId)
            }
        ) { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }

    override suspend fun insert(notebook: Notebook): Long = db.write("notebooks", "notebook_items") { c ->
        c.insertReturningId(
            "INSERT INTO notebooks (title, createdAt, updatedAt, color, manualOrder, trashedAt, pinned) VALUES (?,?,?,?,?,?,?)"
        ) { ps ->
            ps.setString(1, notebook.title)
            ps.setLong(2, notebook.createdAt)
            ps.setLong(3, notebook.updatedAt)
            ps.setString(4, notebook.color)
            ps.setInt(5, notebook.manualOrder)
            ps.bindLongOrNull(6, notebook.trashedAt)
            ps.setInt(7, if (notebook.pinned) 1 else 0)
        }
    }

    override suspend fun update(notebook: Notebook) {
        db.write("notebooks") { c ->
            c.execPrepared(
                "UPDATE notebooks SET title=?, createdAt=?, updatedAt=?, color=?, manualOrder=?, trashedAt=?, pinned=? WHERE id=?"
            ) { ps ->
                ps.setString(1, notebook.title)
                ps.setLong(2, notebook.createdAt)
                ps.setLong(3, notebook.updatedAt)
                ps.setString(4, notebook.color)
                ps.setInt(5, notebook.manualOrder)
                ps.bindLongOrNull(6, notebook.trashedAt)
                ps.setInt(7, if (notebook.pinned) 1 else 0)
                ps.setLong(8, notebook.id)
            }
        }
    }

    override suspend fun purgeTrashedBefore(cutoff: Long) {
        db.write("notebooks", "notebook_items") { c ->
            c.inTransaction { conn ->
                val expiredIds = conn.queryPrepared(
                    "SELECT id FROM notebooks WHERE trashedAt IS NOT NULL AND trashedAt < ?",
                    { it.setLong(1, cutoff) }
                ) { rs -> rs.mapAll { it.getLong("id") } }
                expiredIds.chunked(500).forEach { chunk ->
                    val placeholders = chunk.joinToString(",") { "?" }
                    conn.execPrepared("DELETE FROM notebook_items WHERE notebookId IN ($placeholders)") { ps ->
                        chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) }
                    }
                    conn.execPrepared("DELETE FROM notebooks WHERE id IN ($placeholders)") { ps ->
                        chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) }
                    }
                }
            }
        }
    }

    override suspend fun insertItem(item: NotebookItem): Long = db.write("notebook_items", "notebooks") { c ->
        c.insertReturningId(
            "INSERT INTO notebook_items (notebookId, itemKind, itemId, addedAt) VALUES (?,?,?,?)"
        ) { ps ->
            ps.setLong(1, item.notebookId)
            ps.setString(2, item.itemKind)
            ps.setLong(3, item.itemId)
            ps.setLong(4, item.addedAt)
        }
    }

    override suspend fun deleteItemById(itemId: Long) {
        db.write("notebook_items", "notebooks") { c ->
            c.execPrepared("DELETE FROM notebook_items WHERE id=?") { it.setLong(1, itemId) }
        }
    }

    override suspend fun deleteItemsForNotebook(notebookId: Long) {
        db.write("notebook_items", "notebooks") { c ->
            c.execPrepared("DELETE FROM notebook_items WHERE notebookId=?") { it.setLong(1, notebookId) }
        }
    }

    override suspend fun deleteById(id: Long) {
        db.write("notebooks") { c ->
            c.execPrepared("DELETE FROM notebooks WHERE id=?") { it.setLong(1, id) }
        }
    }

    override suspend fun clearAll() {
        db.write("notebooks", "notebook_items") { c ->
            c.inTransaction { conn ->
                conn.createStatement().use {
                    it.executeUpdate("DELETE FROM notebook_items")
                    it.executeUpdate("DELETE FROM notebooks")
                }
            }
        }
    }

    override suspend fun clearAllItems() {
        db.write("notebook_items") { c ->
            c.createStatement().use { it.executeUpdate("DELETE FROM notebook_items") }
        }
    }
}
