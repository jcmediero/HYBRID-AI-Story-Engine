package com.hybridai.storyengine.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Minimal atomic key/value contract so archive failure semantics can be JVM-tested. */
internal interface MessageArchiveStorage {
    fun getString(key: String): String?
    fun commit(updates: Map<String, Any>, removals: Set<String> = emptySet()): Boolean
    fun keysWithPrefix(prefix: String): Set<String>
    fun allKeys(): Set<String>
}

internal class SharedPreferencesMessageArchiveStorage(
    private val preferences: SharedPreferences
) : MessageArchiveStorage {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun commit(updates: Map<String, Any>, removals: Set<String>): Boolean {
        val editor = preferences.edit()
        updates.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                else -> throw IllegalArgumentException(
                    "Unsupported archive metadata type for key '$key': ${value::class.java.simpleName}"
                )
            }
        }
        removals.forEach(editor::remove)
        return editor.commit()
    }

    override fun keysWithPrefix(prefix: String): Set<String> =
        preferences.all.keys.filterTo(linkedSetOf()) { it.startsWith(prefix) }

    override fun allKeys(): Set<String> = preferences.all.keys.toSet()
}

/**
 * Encrypted, immutable-chunk message archive.
 *
 * New chunk ciphertext is committed and read back before the manifest is published.
 * The manifest update is the only operation that makes a new archive version visible.
 * Old chunks are removed only after that commit succeeds, so an interrupted write
 * leaves the previously committed history readable.
 */
internal class MessageArchiveDiagnosticKeyUnavailableException : Exception()

internal data class MessageArchiveDiagnosticSnapshot(
    val manifestPresent: Boolean,
    val manifestDecrypted: Boolean,
    val schemaValue: String?,
    val archiveIdPresent: Boolean,
    val declaredMessageCount: Int?,
    val declaredChunkCount: Int?,
    val validChunkReferenceCount: Int,
    val existingReferencedChunkCount: Int,
    val missingReferencedChunkCount: Int,
    val storedChunkCount: Int,
    val legacyBlobPresent: Boolean,
    val issue: String?,
    val alternateStoryChunkKeyCount: Int = 0,
    val storyRelatedArchiveKeyCount: Int = 0,
    val globalMessageChunkKeyCount: Int = 0,
    val alternateReferencedChunkKeyMatchCount: Int = 0,
    val fileBackedDirectoryPresent: Boolean = false,
    val fileBackedStoredChunkCount: Int = 0,
    val fileBackedReferencedChunkCount: Int = 0,
    val fileBackedMissingReferencedChunkCount: Int = 0,
    val fileBackedInvalidEntryCount: Int = 0,
    val fileBackedTransactionJournalPresent: Boolean = false,
    val fileBackedIssue: String? = null,
    val readOnlyRecoveryStatus: String? = null,
    val readOnlyVerifiedMessageCount: Int = 0,
    val readOnlyVerifiedChunkCount: Int = 0
) {
    // Kept outside the data-class constructor so generated toString/copy output
    // cannot accidentally expose opaque chunk IDs in diagnostics or logs.
    internal var referencedChunkIdsForInspection: List<String> = emptyList()

    private fun normalReaderCompatibilityStatus(): String = when {
        readOnlyRecoveryStatus != "VALIDATED" -> "NO DETERMINADA; la validación histórica no ha confirmado el archivo completo"
        declaredChunkCount != null &&
            existingReferencedChunkCount < declaredChunkCount &&
            fileBackedReferencedChunkCount == declaredChunkCount &&
            fileBackedMissingReferencedChunkCount == 0 ->
            "NO COMPATIBLE CON BLOQUES SOLO EN ARCHIVOS PRIVADOS; el lector normal usa SharedPreferences"
        existingReferencedChunkCount == declaredChunkCount ->
            "ALMACENAMIENTO PRESENTE EN SharedPreferences; lectura funcional aún no probada"
        else -> "NO DETERMINADA; requiere prueba funcional de lectura"
    }

    fun toSafeReport(storyId: String): String = buildString {
        appendLine("HYBRID AI · Diagnóstico de archivo de mensajes (solo lectura)")
        appendLine("ID de historia (prefijo): ${storyId.take(8)}")
        appendLine("Manifiesto presente: $manifestPresent")
        appendLine("Manifiesto descifrado: $manifestDecrypted")
        appendLine("Schema almacenado: ${schemaValue ?: "no disponible"}")
        appendLine("Archive ID presente: $archiveIdPresent")
        appendLine("Mensajes declarados: ${declaredMessageCount ?: "no disponible"}")
        appendLine("Bloques declarados: ${declaredChunkCount ?: "no disponible"}")
        appendLine("Referencias de bloque válidas: $validChunkReferenceCount")
        appendLine("Bloques referenciados existentes en SharedPreferences: $existingReferencedChunkCount")
        appendLine("Bloques referenciados ausentes en SharedPreferences: $missingReferencedChunkCount")
        appendLine("Bloques almacenados en SharedPreferences para la historia: $storedChunkCount")
        appendLine("Archivo legacy presente: $legacyBlobPresent")
        appendLine("Incidencia estructural (inspección de SharedPreferences): ${issue ?: "ninguna detectada en metadatos"}")
        appendLine("Compatibilidad del lector normal: ${normalReaderCompatibilityStatus()}")
        appendLine("Almacenamiento configurado para el lector normal: SharedPreferences")
        appendLine("Claves alternativas de bloques asociadas a esta historia: $alternateStoryChunkKeyCount")
        appendLine("Claves de archivo asociadas a esta historia: $storyRelatedArchiveKeyCount")
        appendLine("Claves globales cuyo nombre contiene 'chunk': $globalMessageChunkKeyCount")
        appendLine("Referencias localizadas bajo otras claves (solo coincidencia de nombre): $alternateReferencedChunkKeyMatchCount")
        appendLine("Directorio histórico de bloques privados presente: $fileBackedDirectoryPresent")
        appendLine("Bloques en archivos privados para esta historia: $fileBackedStoredChunkCount")
        appendLine("Referencias localizadas en archivos privados: $fileBackedReferencedChunkCount")
        appendLine("Referencias ausentes en archivos privados: $fileBackedMissingReferencedChunkCount")
        appendLine("Entradas de archivo no legibles: $fileBackedInvalidEntryCount")
        appendLine("Diario de transacción de archivos pendiente: $fileBackedTransactionJournalPresent")
        appendLine("Incidencia del almacenamiento en archivos: ${fileBackedIssue ?: "ninguna detectada"}")
        appendLine("Validación autenticada de contenido (solo lectura): ${readOnlyRecoveryStatus ?: "no ejecutada"}")
        appendLine("Mensajes descifrados y validados: $readOnlyVerifiedMessageCount")
        appendLine("Bloques validados: $readOnlyVerifiedChunkCount")
        append("No incluye texto de mensajes, contenido de bloques, identificadores ni nombres de claves. No modifica la bóveda ni reproduce diarios pendientes.")
    }
}

internal class EncryptedMessageArchiveStore(
    private val storage: MessageArchiveStorage,
    private val encrypt: (String) -> String,
    private val decrypt: (String) -> String,
    private val pageSize: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val readOnlyFileChunkReader: ReadOnlyFileMessageArchiveReader? = null
) {
    init {
        require(pageSize > 0) { "Page size must be positive." }
    }

    fun hasManifest(storyId: String): Boolean = storage.getString(manifestKey(storyId)) != null

    fun readMessageCount(storyId: String): Int? = readCompatibleManifest(storyId)?.messageCount

    fun readAll(storyId: String): List<ChatMessage>? {
        val manifest = readCompatibleManifest(storyId) ?: return null
        val chunks = manifest.chunkIds.map { readChunk(storyId, it) }
        return ReadOnlyMessageArchivePayload.validateArchive(manifest, chunks, pageSize)
    }

    fun readLatestPage(storyId: String, limit: Int = pageSize): MessageArchivePage? {
        require(limit > 0) { "Page size must be positive." }
        val messages = readAll(storyId) ?: return null
        return MessageArchiveLayout.latestPage(messages, limit)
    }

    fun readPageBefore(
        storyId: String,
        beforeSequence: Long,
        limit: Int = pageSize
    ): MessageArchivePage? {
        require(limit > 0) { "Page size must be positive." }
        val messages = readAll(storyId) ?: return null
        return MessageArchiveLayout.pageBefore(messages, beforeSequence, limit)
    }

    /**
     * Replaces the archive. Optional extra keys are committed atomically with the
     * manifest, for example sequence metadata and Orchestrator recovery invalidation.
     */
    fun replace(
        storyId: String,
        messages: List<ChatMessage>,
        extraValues: Map<String, Any> = emptyMap(),
        extraRemovals: Set<String> = emptySet(),
        removeLegacyKeyAfterCommit: Boolean = true
    ): Boolean {
        requireChronological(messages)
        val oldManifest = readManifest(storyId)
        val chunks = MessageArchiveLayout.partition(messages, pageSize)
        val chunkIds = chunks.map { newId() }
        val manifest = MessageArchiveManifest(
            archiveId = newId(),
            chunkIds = chunkIds,
            messageCount = messages.size,
            nextSequence = messages.lastOrNull()?.sequence ?: 0L,
            schemaVersion = MessageArchiveManifest.CURRENT_SCHEMA,
            chunkFirstSequences = chunks.map { it.first().sequence },
            chunkLastSequences = chunks.map { it.last().sequence }
        )
        val staged = chunkIds.zip(chunks).associate { (id, chunk) ->
            chunkKey(storyId, id) to encrypt(encodeMessages(chunk))
        }
        if (staged.isNotEmpty() && !storage.commit(staged)) return false
        verifyStagedChunks(storyId, manifest, chunkIds, chunks)

        val updates = extraValues + (manifestKey(storyId) to encrypt(manifest.encode()))
        val removals = extraRemovals
        val published = storage.commit(updates, removals)
        if (!published) return false

        val keep = chunkIds.mapTo(mutableSetOf()) { chunkKey(storyId, it) }
        val obsolete = storage.keysWithPrefix(chunkPrefix(storyId)) - keep
        val removeAfterCommit = obsolete + if (removeLegacyKeyAfterCommit) {
            setOf(legacyMessagesKey(storyId))
        } else emptySet()
        if (removeAfterCommit.isNotEmpty()) storage.commit(emptyMap(), removeAfterCommit)
        return true
    }

    /**
     * Appends only new messages. If the last chunk is partial, it is replaced with
     * a filled chunk; earlier immutable chunks are referenced unchanged.
     */
    fun append(
        storyId: String,
        appended: List<ChatMessage>,
        extraValues: Map<String, Any> = emptyMap(),
        extraRemovals: Set<String> = emptySet()
    ): Boolean {
        if (appended.isEmpty()) {
            return if (extraValues.isEmpty() && extraRemovals.isEmpty()) true
            else storage.commit(extraValues, extraRemovals)
        }
        requireChronological(appended)
        val oldManifest = readManifest(storyId) ?: return false
        require(appended.first().sequence > oldManifest.nextSequence) {
            "Appended message sequences must follow the committed archive."
        }

        val nextChunkIds = oldManifest.chunkIds.toMutableList()
        val stagedChunks = linkedMapOf<String, List<ChatMessage>>()
        val replacedChunkIds = mutableSetOf<String>()
        var remaining = appended

        if (nextChunkIds.isNotEmpty()) {
            val previousId = nextChunkIds.last()
            val previousChunk = readChunk(storyId, previousId)
            val capacity = pageSize - previousChunk.size
            if (capacity > 0) {
                val moved = remaining.take(capacity)
                val replacement = previousChunk + moved
                val replacementId = newId()
                nextChunkIds[nextChunkIds.lastIndex] = replacementId
                stagedChunks[replacementId] = replacement
                replacedChunkIds += previousId
                remaining = remaining.drop(moved.size)
            }
        }

        while (remaining.isNotEmpty()) {
            val chunk = remaining.take(pageSize)
            val id = newId()
            nextChunkIds += id
            stagedChunks[id] = chunk
            remaining = remaining.drop(chunk.size)
        }

        // Re-read every retained chunk before publishing the new index. Some historical
        // schema-2 chunks exist only in the private file store, so the writer must not
        // assume that a manifest reference implies a SharedPreferences value.
        val nextChunks = nextChunkIds.map { id -> stagedChunks[id] ?: readChunk(storyId, id) }
        val manifest = MessageArchiveManifest(
            archiveId = newId(),
            chunkIds = nextChunkIds,
            messageCount = oldManifest.messageCount + appended.size,
            nextSequence = appended.last().sequence,
            schemaVersion = MessageArchiveManifest.CURRENT_SCHEMA,
            chunkFirstSequences = nextChunks.map { it.first().sequence },
            chunkLastSequences = nextChunks.map { it.last().sequence }
        )
        MessageArchiveLayout.validateChunks(manifest, nextChunks, pageSize)
        val staged = stagedChunks.mapKeys { (id, _) -> chunkKey(storyId, id) }
            .mapValues { (_, chunk) -> encrypt(encodeMessages(chunk)) }
        if (staged.isNotEmpty() && !storage.commit(staged)) return false
        stagedChunks.forEach { (id, expected) ->
            val stored = storage.getString(chunkKey(storyId, id))
                ?: throw IllegalStateException("A staged archive chunk is missing.")
            check(decodeMessages(decrypt(stored)) == expected) {
                "A staged archive chunk failed read-back verification."
            }
        }

        val updates = extraValues + (manifestKey(storyId) to encrypt(manifest.encode()))
        if (!storage.commit(updates, extraRemovals)) return false

        val keep = nextChunkIds.mapTo(mutableSetOf()) { chunkKey(storyId, it) }
        val obsolete = replacedChunkIds.mapTo(mutableSetOf()) { chunkKey(storyId, it) }
        val orphaned = storage.keysWithPrefix(chunkPrefix(storyId)) - keep
        val removeAfterCommit = obsolete + orphaned
        if (removeAfterCommit.isNotEmpty()) storage.commit(emptyMap(), removeAfterCommit)
        return true
    }

    fun delete(storyId: String, additionalKeys: Set<String> = emptySet()): Boolean {
        val removals = storage.keysWithPrefix(chunkPrefix(storyId)) +
            manifestKey(storyId) + legacyMessagesKey(storyId) + additionalKeys
        return storage.commit(emptyMap(), removals)
    }

    /**
     * Reads only archive metadata for support diagnostics. It deliberately bypasses
     * MessageArchiveManifest.decode so unsupported schema values remain observable.
     * No message text is decrypted and no storage value is written or removed.
     */
    fun inspectForDiagnostics(
        storyId: String,
        decryptManifest: (String) -> String = decrypt
    ): MessageArchiveDiagnosticSnapshot {
        val prefix = chunkPrefix(storyId)
        val storedKeys = storage.keysWithPrefix(prefix)
        val allKeys = storage.allKeys()
        // Match the complete story-ID token, not an arbitrary substring. Without
        // delimiters, an ID such as "story" also matches "other-story".
        val storyIdToken = Regex("(^|_)${Regex.escape(storyId)}(_|$)", RegexOption.IGNORE_CASE)
        val alternateStoryChunkKeyCount = allKeys.count {
            storyIdToken.containsMatchIn(it) &&
                it.contains("chunk", ignoreCase = true) && !it.startsWith(prefix)
        }
        val storyRelatedArchiveKeyCount = allKeys.count {
            storyIdToken.containsMatchIn(it) &&
                (it.contains("message", ignoreCase = true) ||
                    it.contains("chat", ignoreCase = true) ||
                    it.contains("archive", ignoreCase = true))
        }
        val globalMessageChunkKeyCount = allKeys.count { it.contains("chunk", ignoreCase = true) }
        val legacyPresent = storage.getString(legacyMessagesKey(storyId)) != null
        val encoded = storage.getString(manifestKey(storyId))
            ?: return MessageArchiveDiagnosticSnapshot(
                manifestPresent = false,
                manifestDecrypted = false,
                schemaValue = null,
                archiveIdPresent = false,
                declaredMessageCount = null,
                declaredChunkCount = null,
                validChunkReferenceCount = 0,
                existingReferencedChunkCount = 0,
                missingReferencedChunkCount = 0,
                storedChunkCount = storedKeys.size,
                legacyBlobPresent = legacyPresent,
                issue = if (legacyPresent) "LEGACY_ONLY" else "NO_ARCHIVE_DATA",
                alternateStoryChunkKeyCount = alternateStoryChunkKeyCount,
                storyRelatedArchiveKeyCount = storyRelatedArchiveKeyCount,
                globalMessageChunkKeyCount = globalMessageChunkKeyCount
            )

        val plaintext = try {
            decryptManifest(encoded)
        } catch (_: MessageArchiveDiagnosticKeyUnavailableException) {
            return MessageArchiveDiagnosticSnapshot(
                true, false, null, false, null, null, 0, 0, 0,
                storedKeys.size, legacyPresent, "KEY_UNAVAILABLE",
                alternateStoryChunkKeyCount, storyRelatedArchiveKeyCount, globalMessageChunkKeyCount
            )
        } catch (_: Exception) {
            return MessageArchiveDiagnosticSnapshot(
                true, false, null, false, null, null, 0, 0, 0,
                storedKeys.size, legacyPresent, "MANIFEST_DECRYPTION_FAILED",
                alternateStoryChunkKeyCount, storyRelatedArchiveKeyCount, globalMessageChunkKeyCount
            )
        }
        val json = try {
            JSONObject(plaintext)
        } catch (_: Exception) {
            return MessageArchiveDiagnosticSnapshot(
                true, true, null, false, null, null, 0, 0, 0,
                storedKeys.size, legacyPresent, "MANIFEST_JSON_INVALID",
                alternateStoryChunkKeyCount, storyRelatedArchiveKeyCount, globalMessageChunkKeyCount
            )
        }

        val rawSchema = json.opt("schema")
        val schemaValue = when (rawSchema) {
            null, JSONObject.NULL -> null
            is String, is Number, is Boolean -> rawSchema.toString().take(40)
            else -> "non-scalar"
        }
        val chunks = json.optJSONArray("chunks")
        var validReferences = 0
        var existingReferences = 0
        var invalidReferences = 0
        val referencedChunkIds = mutableListOf<String>()
        if (chunks != null) {
            for (index in 0 until chunks.length()) {
                val id = chunks.opt(index) as? String
                if (id.isNullOrBlank()) {
                    invalidReferences++
                } else {
                    validReferences++
                    referencedChunkIds += id
                    if (storage.getString(chunkKey(storyId, id)) != null) existingReferences++
                }
            }
        }
        val missingReferences = (validReferences - existingReferences).coerceAtLeast(0)
        // Search only preference key names for exact chunk-ID tokens. This can
        // reveal a key-prefix/layout mismatch without reading alternate values.
        val alternateReferencedChunkKeyMatchCount = referencedChunkIds.distinct().count { id ->
            val expectedKey = chunkKey(storyId, id)
            // Chunk IDs are complete underscore-delimited tokens in preference keys.
            // A substring match can mistake a different ID with a shared prefix for this chunk.
            val idToken = Regex("(^|_)${Regex.escape(id)}(_|$)", RegexOption.IGNORE_CASE)
            allKeys.any { key -> key != expectedKey && idToken.containsMatchIn(key) }
        }
        val declaredCount = (json.opt("messageCount") as? Number)?.toInt()
        val issue = when {
            rawSchema !is Number -> "SCHEMA_MISSING_OR_NOT_NUMERIC"
            rawSchema.toInt() !in 1..MessageArchiveManifest.CURRENT_SCHEMA -> "UNSUPPORTED_SCHEMA"
            chunks == null -> "CHUNK_LIST_MISSING_OR_INVALID"
            invalidReferences > 0 -> "INVALID_CHUNK_REFERENCES"
            missingReferences > 0 -> "REFERENCED_CHUNKS_MISSING"
            declaredCount == null -> "MESSAGE_COUNT_MISSING_OR_INVALID"
            else -> null
        }
        return MessageArchiveDiagnosticSnapshot(
            manifestPresent = true,
            manifestDecrypted = true,
            schemaValue = schemaValue,
            archiveIdPresent = json.optString("archiveId").isNotBlank(),
            declaredMessageCount = declaredCount,
            declaredChunkCount = chunks?.length(),
            validChunkReferenceCount = validReferences,
            existingReferencedChunkCount = existingReferences,
            missingReferencedChunkCount = missingReferences,
            storedChunkCount = storedKeys.size,
            legacyBlobPresent = legacyPresent,
            issue = issue,
            alternateStoryChunkKeyCount = alternateStoryChunkKeyCount,
            storyRelatedArchiveKeyCount = storyRelatedArchiveKeyCount,
            globalMessageChunkKeyCount = globalMessageChunkKeyCount,
            alternateReferencedChunkKeyMatchCount = alternateReferencedChunkKeyMatchCount
        ).also { snapshot ->
            snapshot.referencedChunkIdsForInspection = referencedChunkIds.distinct()
        }
    }

    fun manifest(storyId: String): MessageArchiveManifest? = readManifest(storyId)

    private fun readCompatibleManifest(storyId: String): ReadOnlyMessageArchiveManifest? {
        val encoded = storage.getString(manifestKey(storyId)) ?: return null
        return ReadOnlyMessageArchiveManifest.decode(decrypt(encoded))
    }

    private fun readManifest(storyId: String): MessageArchiveManifest? {
        val encoded = storage.getString(manifestKey(storyId)) ?: return null
        return MessageArchiveManifest.decode(decrypt(encoded))
    }

    private fun readChunk(storyId: String, id: String): List<ChatMessage> {
        val key = chunkKey(storyId, id)
        val preferenceCiphertext = storage.getString(key)
        val fileResult = readOnlyFileChunkReader?.readString(key) ?: ReadOnlyFileChunkResult.Missing
        val resolution = ReadOnlyMessageArchiveChunkResolver.resolve(preferenceCiphertext, fileResult)
        val ciphertext = when (resolution) {
            is ReadOnlyChunkResolution.Found -> resolution.ciphertext
            ReadOnlyChunkResolution.Missing ->
                throw IllegalStateException("Falta un bloque del historial cifrado.")
            ReadOnlyChunkResolution.Conflict ->
                throw IllegalStateException("El bloque del historial difiere entre sus almacenamientos históricos.")
            ReadOnlyChunkResolution.JournalPending ->
                throw IllegalStateException("Hay una transacción de archivo pendiente; no se ha modificado el historial.")
            ReadOnlyChunkResolution.InvalidFileEntry ->
                throw IllegalStateException("La entrada de un bloque histórico no es válida.")
            ReadOnlyChunkResolution.StorageUnavailable ->
                throw IllegalStateException("No se puede acceder al almacenamiento privado de bloques históricos.")
        }
        return ReadOnlyMessageArchivePayload.decodeChunk(decrypt(ciphertext))
    }

    private fun verifyStagedChunks(
        storyId: String,
        manifest: MessageArchiveManifest,
        ids: List<String>,
        expected: List<List<ChatMessage>>
    ) {
        val verified = ids.mapIndexed { index, id ->
            val encoded = storage.getString(chunkKey(storyId, id))
                ?: throw IllegalStateException("No se pudo verificar un bloque del historial.")
            decodeMessages(decrypt(encoded)).also { actual ->
                check(actual == expected[index]) { "Un bloque del historial no coincide tras guardarlo." }
            }
        }
        MessageArchiveLayout.validateChunks(manifest, verified, pageSize)
    }

    private fun encodeMessages(messages: List<ChatMessage>): String {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("text", message.text)
                .put("timestamp", message.timestamp)
                .put("isIncomplete", message.isIncomplete)
                .put("segmentKind", message.segmentKind)
                .put("speakerName", message.speakerName)
                .put("speakerId", message.speakerId)
                .put("sequence", message.sequence)
                .put("privateReaders", message.privateReaders?.let { readers ->
                    JSONArray().also { values -> readers.forEach(values::put) }
                } ?: JSONObject.NULL))
        }
        return array.toString()
    }

    private fun decodeMessages(json: String): List<ChatMessage> {
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            ChatMessage(
                id = item.getString("id"),
                role = item.optString("role", "assistant"),
                text = item.optString("text", ""),
                timestamp = item.optLong("timestamp", 0L),
                isIncomplete = item.optBoolean("isIncomplete", false),
                segmentKind = item.optString(
                    "segmentKind",
                    if (item.optString("role", "assistant") == "user") ChatSegmentKind.PLAYER.key
                    else ChatSegmentKind.NARRATION.key
                ),
                speakerName = item.optString("speakerName", ""),
                speakerId = item.optString("speakerId", ""),
                sequence = item.getLong("sequence"),
                privateReaders = if (item.isNull("privateReaders")) null else {
                    val readers = item.optJSONArray("privateReaders")
                        ?: throw IllegalArgumentException("Message privacy scope is not an array.")
                    decodePrivateReaders(readers)
                }
            )
        }
    }

    private fun requireChronological(messages: List<ChatMessage>) {
        var previous = 0L
        messages.forEach { message ->
            require(message.sequence > previous) {
                "Message archive must have strictly increasing sequence values."
            }
            previous = message.sequence
        }
    }

    private fun manifestKey(storyId: String) = "messages_manifest_$storyId"
    private fun chunkPrefix(storyId: String) = "messages_chunk_${storyId}_"
    private fun chunkKey(storyId: String, chunkId: String) = chunkPrefix(storyId) + chunkId
    private fun legacyMessagesKey(storyId: String) = "messages_$storyId"
}
