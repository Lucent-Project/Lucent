package com.lucent.app.data

import okio.Buffer
import okio.IOException
import okio.Sink
import okio.Source
import okio.buffer

object BackupCrypto {

    private val MAGIC = "LCNTBAK1".encodeToByteArray()

    private const val VERSION: Byte = 1
    private const val VERSION_WITH_RECOVERY: Byte = 2
    const val VERSION_MULTI_PASSWORD: Byte = 3
    const val VERSION_AUTH_HEADER: Byte = 4

    private const val HEADER_KIND_SINGLE: Byte = 0
    private const val HEADER_KIND_SLOTS: Byte = 1
    private val V4_SLOT_AAD = "lucent-backup-slot-v4".encodeToByteArray()

    private const val SALT_LEN = 16
    private const val KEY_BITS = 256
    private const val HEADER_LEN = 8 + 1 + 1 + 4 + SALT_LEN

    const val PASSWORD_ITERATIONS = 210_000

    private const val APP_KEY_ITERATIONS = 10_000

    private val APP_PASSPHRASE = "Lucent-backup-passphrase-v2".toCharArray()

    enum class Mode(val id: Byte) {
        APP_KEY(0),
        PASSWORD(1);

        companion object {
            fun fromId(id: Byte): Mode? = entries.firstOrNull { it.id == id }
        }
    }

    data class Slot(
        val salt: ByteArray,
        val iterations: Int,
        val iv: ByteArray,
        val wrapped: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Slot) return false
            return iterations == other.iterations &&
                salt.contentEquals(other.salt) &&
                iv.contentEquals(other.iv) &&
                wrapped.contentEquals(other.wrapped)
        }

        override fun hashCode(): Int {
            var h = iterations * 31 + salt.contentHashCode()
            h = h * 31 + iv.contentHashCode()
            h = h * 31 + wrapped.contentHashCode()
            return h
        }
    }

    data class Header(
        val mode: Mode,
        val iterations: Int,
        val salt: ByteArray,
        val recovery: BackupRecovery.Envelope? = null,
        val byteLength: Int = HEADER_LEN,
        val version: Byte = VERSION,
        val slots: List<Slot> = emptyList(),
        val headerBytes: ByteArray = ByteArray(0)
    ) {
        val needsPassword: Boolean get() = mode == Mode.PASSWORD

        val hasRecovery: Boolean get() = needsPassword && recovery != null

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Header) return false
            return mode == other.mode && iterations == other.iterations &&
                salt.contentEquals(other.salt) && recovery == other.recovery &&
                byteLength == other.byteLength && version == other.version &&
                slots == other.slots && headerBytes.contentEquals(other.headerBytes)
        }

        override fun hashCode(): Int {
            var h = (mode.hashCode() * 31 + iterations) * 31 + salt.contentHashCode()
            h = h * 31 + (recovery?.hashCode() ?: 0)
            h = h * 31 + byteLength
            h = h * 31 + version
            h = h * 31 + slots.hashCode()
            h = h * 31 + headerBytes.contentHashCode()
            return h
        }
    }


    fun looksEncrypted(bytes: ByteArray): Boolean =
        bytes.size >= HEADER_LEN && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    private fun readIntBe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun readSlotsHeader(bytes: ByteArray, startOffset: Int, mode: Mode, version: Byte): Header? {
        if (mode != Mode.PASSWORD) return null
        if (bytes.size < startOffset + 1) return null
        val slotCount = bytes[startOffset].toInt() and 0xFF
        if (slotCount !in 1..3) return null
        var p = startOffset + 1
        val slots = mutableListOf<Slot>()
        for (i in 0 until slotCount) {
            if (bytes.size < p + SALT_LEN + 4 + 12 + 4) return null
            val salt = bytes.copyOfRange(p, p + SALT_LEN)
            p += SALT_LEN
            val iter = readIntBe(bytes, p)
            p += 4
            if (iter <= 0) return null
            val iv = bytes.copyOfRange(p, p + 12)
            p += 12
            val wrappedLen = readIntBe(bytes, p)
            p += 4
            if (wrappedLen <= 0 || bytes.size < p + wrappedLen) return null
            val wrapped = bytes.copyOfRange(p, p + wrappedLen)
            p += wrappedLen
            slots.add(Slot(salt, iter, iv, wrapped))
        }
        if (bytes.size < p + 4) return null
        val envLen = readIntBe(bytes, p)
        p += 4
        if (envLen < 0 || bytes.size < p + envLen) return null
        val envelope = if (envLen == 0) null else BackupRecovery.fromJson(
            bytes.copyOfRange(p, p + envLen).decodeToString()
        )
        val totalLen = p + envLen
        val firstSlot = slots.first()
        return Header(
            mode = mode,
            iterations = firstSlot.iterations,
            salt = firstSlot.salt,
            recovery = envelope,
            byteLength = totalLen,
            version = version,
            slots = slots,
            headerBytes = bytes.copyOfRange(0, totalLen)
        )
    }

    fun readHeader(bytes: ByteArray): Header? {
        if (!looksEncrypted(bytes)) return null
        val version = bytes[MAGIC.size]
        if (version != VERSION && version != VERSION_WITH_RECOVERY &&
            version != VERSION_MULTI_PASSWORD && version != VERSION_AUTH_HEADER
        ) return null
        val mode = Mode.fromId(bytes[MAGIC.size + 1]) ?: return null
        if (version == VERSION_MULTI_PASSWORD) {
            return readSlotsHeader(bytes, MAGIC.size + 2, mode, version)
        }
        if (version == VERSION_AUTH_HEADER) {
            if (bytes.size < MAGIC.size + 3) return null
            val kind = bytes[MAGIC.size + 2]
            if (kind == HEADER_KIND_SLOTS) {
                return readSlotsHeader(bytes, MAGIC.size + 3, mode, version)
            }
            if (kind != HEADER_KIND_SINGLE) return null
            var p = MAGIC.size + 3
            if (bytes.size < p + 4 + SALT_LEN + 4) return null
            val iterations = readIntBe(bytes, p)
            p += 4
            if (iterations <= 0) return null
            val salt = bytes.copyOfRange(p, p + SALT_LEN)
            p += SALT_LEN
            val envLen = readIntBe(bytes, p)
            p += 4
            if (envLen < 0 || bytes.size < p + envLen) return null
            val envelope = if (envLen == 0) null else BackupRecovery.fromJson(
                bytes.copyOfRange(p, p + envLen).decodeToString()
            )
            val totalLen = p + envLen
            return Header(
                mode = mode,
                iterations = iterations,
                salt = salt,
                recovery = envelope,
                byteLength = totalLen,
                version = version,
                headerBytes = bytes.copyOfRange(0, totalLen)
            )
        }
        var p = MAGIC.size + 2
        val iterations = readIntBe(bytes, p)
        p += 4
        if (iterations <= 0 || bytes.size < p + SALT_LEN) return null
        val salt = bytes.copyOfRange(p, p + SALT_LEN)
        p += SALT_LEN
        if (version == VERSION) {
            return Header(
                mode = mode,
                iterations = iterations,
                salt = salt,
                version = version,
                headerBytes = bytes.copyOfRange(0, HEADER_LEN)
            )
        }

        if (bytes.size < p + 4) return null
        val envLen = readIntBe(bytes, p)
        p += 4
        if (envLen < 0 || bytes.size < p + envLen) return null
        val envelope = if (envLen == 0) null else BackupRecovery.fromJson(
            bytes.copyOfRange(p, p + envLen).decodeToString()
        )
        val totalLen = p + envLen
        return Header(
            mode = mode,
            iterations = iterations,
            salt = salt,
            recovery = envelope,
            byteLength = totalLen,
            version = version,
            headerBytes = bytes.copyOfRange(0, totalLen)
        )
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        return pbkdf2Sha256(passphrase, salt, iterations, KEY_BITS)
    }

    private fun keyFor(header: Header, password: String?): ByteArray = when (header.mode) {
        Mode.APP_KEY -> deriveKey(APP_PASSPHRASE, header.salt, header.iterations)
        Mode.PASSWORD -> {
            require(!password.isNullOrEmpty()) { "This backup needs a password" }
            deriveKey(password.toCharArray(), header.salt, header.iterations)
        }
    }

    private fun unwrapDekWithPassword(header: Header, password: String): ByteArray? {
        val slotAad = if (header.version == VERSION_AUTH_HEADER) V4_SLOT_AAD else null
        for (slot in header.slots) {
            try {
                val kek = deriveKey(password.toCharArray(), slot.salt, slot.iterations)
                return aesGcmDecrypt(kek, slot.iv, slot.wrapped, slotAad)
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun encryptingSink(
        sink: Sink,
        password: String?,
        recovery: BackupRecovery.Envelope? = null
    ): Sink {
        val usePassword = !password.isNullOrEmpty()
        val mode = if (usePassword) Mode.PASSWORD else Mode.APP_KEY
        val iterations = if (usePassword) PASSWORD_ITERATIONS else APP_KEY_ITERATIONS
        val salt = secureRandomBytes(SALT_LEN)
        val envelope = if (usePassword) recovery else null
        val envelopeBytes = envelope
            ?.let { BackupRecovery.toJson(it).encodeToByteArray() }

        val headerBuf = Buffer()
        headerBuf.write(MAGIC)
        headerBuf.writeByte(VERSION_AUTH_HEADER.toInt())
        headerBuf.writeByte(mode.id.toInt())
        headerBuf.writeByte(HEADER_KIND_SINGLE.toInt())
        headerBuf.writeInt(iterations)
        headerBuf.write(salt)
        if (envelopeBytes != null) {
            headerBuf.writeInt(envelopeBytes.size)
            headerBuf.write(envelopeBytes)
        } else {
            headerBuf.writeInt(0)
        }
        val headerBytes = headerBuf.readByteArray()

        val buffered = sink.buffer()
        buffered.write(headerBytes)
        buffered.flush()

        val key = keyFor(Header(mode, iterations, salt), password)
        return FileCrypto.encryptingSink(sink, key, headerBytes)
    }

    fun encrypt(
        payload: ByteArray,
        password: String?,
        recovery: BackupRecovery.Envelope? = null
    ): ByteArray {
        val buffer = Buffer()
        encryptingSink(buffer, password, recovery).buffer().use { it.write(payload) }
        return buffer.readByteArray()
    }

    fun encryptingSinkMultiPassword(
        sink: Sink,
        passwords: List<String>,
        recovery: BackupRecovery.Envelope? = null,
        dek: ByteArray = secureRandomBytes(32)
    ): Sink {
        require(passwords.isNotEmpty()) { "At least one password required" }
        val validPasswords = passwords.filter { it.isNotEmpty() }.take(3)
        require(validPasswords.isNotEmpty()) { "At least one non-empty password required" }

        val envelopeBytes = recovery?.let { BackupRecovery.toJson(it).encodeToByteArray() }

        val headerBuf = Buffer()
        headerBuf.write(MAGIC)
        headerBuf.writeByte(VERSION_AUTH_HEADER.toInt())
        headerBuf.writeByte(Mode.PASSWORD.id.toInt())
        headerBuf.writeByte(HEADER_KIND_SLOTS.toInt())
        headerBuf.writeByte(validPasswords.size)

        for (password in validPasswords) {
            val salt = secureRandomBytes(SALT_LEN)
            val iv = secureRandomBytes(12)
            val kek = deriveKey(password.toCharArray(), salt, PASSWORD_ITERATIONS)
            val wrapped = aesGcmEncrypt(kek, iv, dek, V4_SLOT_AAD)
            headerBuf.write(salt)
            headerBuf.writeInt(PASSWORD_ITERATIONS)
            headerBuf.write(iv)
            headerBuf.writeInt(wrapped.size)
            headerBuf.write(wrapped)
        }

        if (envelopeBytes != null) {
            headerBuf.writeInt(envelopeBytes.size)
            headerBuf.write(envelopeBytes)
        } else {
            headerBuf.writeInt(0)
        }
        val headerBytes = headerBuf.readByteArray()

        val buffered = sink.buffer()
        buffered.write(headerBytes)
        buffered.flush()

        return FileCrypto.encryptingSink(sink, dek, headerBytes)
    }

    fun encryptMultiPassword(
        payload: ByteArray,
        passwords: List<String>,
        recovery: BackupRecovery.Envelope? = null,
        dek: ByteArray = secureRandomBytes(32)
    ): ByteArray {
        val buffer = Buffer()
        encryptingSinkMultiPassword(buffer, passwords, recovery, dek).buffer().use { it.write(payload) }
        return buffer.readByteArray()
    }

    private fun streamAadFor(header: Header): ByteArray =
        if (header.version == VERSION_AUTH_HEADER) header.headerBytes else ByteArray(0)

    fun decrypt(bytes: ByteArray, password: String?): ByteArray {
        val header = readHeader(bytes) ?: throw IOException("Not a Lucent backup")
        if (header.needsPassword && password.isNullOrEmpty()) throw WrongPasswordException()
        val streamAad = streamAadFor(header)

        if (header.slots.isNotEmpty()) {
            val key = unwrapDekWithPassword(header, password!!)
                ?: throw WrongPasswordException()
            val sourceBuffer = Buffer().write(bytes)
            sourceBuffer.skip(header.byteLength.toLong())

            return try {
                FileCrypto.decryptingSource(sourceBuffer, key, streamAad).buffer().use { it.readByteArray() }
            } catch (t: Throwable) {
                throw WrongPasswordException()
            }
        }

        val key = keyFor(header, password)
        val sourceBuffer = Buffer().write(bytes)
        sourceBuffer.skip(header.byteLength.toLong())

        return try {
            FileCrypto.decryptingSource(sourceBuffer, key, streamAad).buffer().use { it.readByteArray() }
        } catch (t: Throwable) {
            if (header.needsPassword) throw WrongPasswordException() else throw IOException("Backup file is damaged", t)
        }
    }

    fun decryptWithAnswer(bytes: ByteArray, answer: String): ByteArray? {
        val header = readHeader(bytes) ?: return null
        val envelope = header.recovery ?: return null
        val streamAad = streamAadFor(header)
        if (header.slots.isNotEmpty()) {
            val dek = BackupRecovery.recoverKey(envelope, answer) ?: return null
            val sourceBuffer = Buffer().write(bytes)
            sourceBuffer.skip(header.byteLength.toLong())
            return try {
                FileCrypto.decryptingSource(sourceBuffer, dek, streamAad).buffer().use { it.readByteArray() }
            } catch (_: Throwable) {
                null
            }
        } else {
            val recoveredPassword = BackupRecovery.recover(envelope, answer) ?: return null
            return try {
                decrypt(bytes, recoveredPassword)
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun decryptingSource(source: Source, header: Header, password: String?): Source {
        if (header.needsPassword && password.isNullOrEmpty()) throw WrongPasswordException()
        val key = if (header.slots.isNotEmpty()) {
            unwrapDekWithPassword(header, password!!) ?: throw WrongPasswordException()
        } else {
            keyFor(header, password)
        }
        return FileCrypto.decryptingSource(source, key, streamAadFor(header))
    }

    fun decryptingSourceWithAnswer(source: Source, header: Header, answer: String): Source {
        val envelope = header.recovery ?: throw WrongPasswordException()
        val key = if (header.slots.isNotEmpty()) {
            BackupRecovery.recoverKey(envelope, answer) ?: throw WrongPasswordException()
        } else {
            val pw = BackupRecovery.recover(envelope, answer) ?: throw WrongPasswordException()
            keyFor(header, pw)
        }
        return FileCrypto.decryptingSource(source, key, streamAadFor(header))
    }

    class WrongPasswordException : IOException("Wrong backup password")
}
