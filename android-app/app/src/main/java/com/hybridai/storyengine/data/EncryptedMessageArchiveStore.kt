package com.hybridai.storyengine.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Minimal atomic key/value contract so archive failure semantics can be JVM-tested. */
internal interface MessageArchiveStorage {
    fun getString(key: String): String?
    fun getLong(key: String, defaultValue: Long = 0L): Long
    fun getInt(key: String, defaultValue: Int = 0): Int
    fun getBoolean(key: String, defaultValue: Boolean = false): Boolean
    fun commit(updates: Map<String, Any>, removals: Set<String> = emptySet()): Boolean
    fun keysWithPrefix(prefix: String): Set<String>
}

internal class SharedPreferencesMessageArchiveStorage(
    private val preferences: SharedPreferences
) : MessageArchiveStorage {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun getLong(key: String, defaultValue: Long): Long =
        preferences.getLong(key, defaultValue)

    override fun getInt(key: String, defaultValue: Int): Int =
        preferences.getInt(key, defaultValue)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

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
}

/**
 * Encrypted, immutable-chunk message archive.
 *
 * New chunk ciphertext is committed and read back before the manifest is published.
 * The manifest update is the only operation that makes a new archive version visible.
 * Old chunks are removed only after that commit succeeds, so an interrupted write
 * leaves the previously committed history readable.
 */
internal class EncryptedMessageArchiveStore(
    private val storage: MessageArchiveStorage,
    private val encrypt: (String) -> String,
    private val decrypt: (String) -> String,
    private val pageSize: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    init {
        require(pageSize > 0) { "Page size must be positive." }
    }

    fun readAll(storyId: String): List<ChatMessage>? {
        val manifest = readManifest(storyId) ?: return null
        val chunks = manifest.chunkIds.map { readChunk(storyId, it) }
        return MessageArchiveLayout.validateChunks(manifest, chunks, pageSize)
    }

    /**
     * Checks whether the supplied in-memory history begins with the committed
     * archive without materializing the archive as one large List. Used to keep
     * the common append path bounded to one decoded chunk at a time.
     */
    fun matchesPrefix(storyId: String, candidate: List<ChatMessage>): Boolean {
        val manifest = readManifest(storyId) ?: return false
        if (candidate.size < manifest.messageCount) return false
        var offset = 0
        for (chunkId in manifest.chunkIds) {
            val stored = readChunk(storyId, chunkId)
            val end = offset + stored.size
            if (end > candidate.size || candidate.subList(offset, end) != stored) return false
            offset = end
        }
        return offset == manifest.messageCount
    }

    /**
     * Reads the oldest messages after a durable cursor without materializing the
     * complete archive. Chunks are inspected from newest to oldest, then the
     * bounded result is returned in chronological order for recovery planning.
     */
    fun readAfterSequence(
        storyId: String,
        afterSequence: Long,
        limit: Int
    ): MessageArchiveCursorPage? {
        require(afterSequence >= 0L) { "Recovery cursor cannot be negative." }
        require(limit > 0) { "Cursor page limit must be positive." }
        val manifest = readManifest(storyId) ?: return null
        val chunkIds = manifest.chunkIds
        if (chunkIds.isEmpty()) {
            return MessageArchiveCursorPage(
                messages = emptyList(),
                hasMore = false,
                totalCount = manifest.messageCount,
                newestSequence = manifest.nextSequence
            )
        }

        // The manifest's monotonic sequence ranges let us binary-search the
        // first chunk that can contain a message after this cursor. Recovery cost
        // is O(log chunks + the small number of chunks actually read), even when
        // the cursor is far behind a very long archive.
        var low = 0
        var high = manifest.chunkLastSequences.lastIndex
        var firstRelevantChunk = chunkIds.size
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (manifest.chunkLastSequences[middle] > afterSequence) {
                firstRelevantChunk = middle
                high = middle - 1
            } else {
                low = middle + 1
            }
        }
        if (firstRelevantChunk == chunkIds.size) {
            return MessageArchiveCursorPage(
                messages = emptyList(),
                hasMore = false,
                totalCount = manifest.messageCount,
                newestSequence = manifest.nextSequence
            )
        }

        val selected = mutableListOf<ChatMessage>()
        var hasMore = false
        for (index in firstRelevantChunk until chunkIds.size) {
            val chunk = readChunk(storyId, chunkIds[index])
            for (message in chunk) {
                if (message.sequence <= afterSequence) continue
                if (selected.size == limit) {
                    hasMore = true
                    break
                }
                selected += message
            }
            if (hasMore) break
        }
        return MessageArchiveCursorPage(
            messages = selected,
            hasMore = hasMore,
            totalCount = manifest.messageCount,
            newestSequence = manifest.nextSequence
        )
    }

    fun readLatestPage(storyId: String, limit: Int = pageSize): MessageArchivePage? {
        require(limit > 0) { "Page size must be positive." }
        val manifest = readManifest(storyId) ?: return null
        val newestFirst = mutableListOf<ChatMessage>()
        for (chunkId in manifest.chunkIds.asReversed()) {
            newestFirst += readChunk(storyId, chunkId).asReversed()
            if (newestFirst.size > limit) break
        }
        val selected = newestFirst.take(limit).asReversed()
        return MessageArchivePage(
            messages = selected,
            hasOlder = manifest.messageCount > selected.size,
            oldestSequence = selected.firstOrNull()?.sequence,
            totalCount = manifest.messageCount
        )
    }

    fun readPageBefore(
        storyId: String,
        beforeSequence: Long,
        limit: Int = pageSize
    ): MessageArchivePage? {
        require(limit > 0) { "Page size must be positive." }
        val manifest = readManifest(storyId) ?: return null
        val olderNewestFirst = mutableListOf<ChatMessage>()
        for (chunkId in manifest.chunkIds.asReversed()) {
            readChunk(storyId, chunkId)
                .asReversed()
                .filterTo(olderNewestFirst) { it.sequence < beforeSequence }
            if (olderNewestFirst.size > limit) break
        }
        val selected = olderNewestFirst.take(limit).asReversed()
        return MessageArchivePage(
            messages = selected,
            hasOlder = olderNewestFirst.size > limit,
            oldestSequence = selected.firstOrNull()?.sequence,
            totalCount = manifest.messageCount
        )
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
            chunkFirstSequences = chunks.mapNotNull { it.firstOrNull()?.sequence },
            chunkLastSequences = chunks.mapNotNull { it.lastOrNull()?.sequence }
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
        val nextFirstSequences = oldManifest.chunkFirstSequences.toMutableList()
        val nextLastSequences = oldManifest.chunkLastSequences.toMutableList()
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
                nextFirstSequences[nextFirstSequences.lastIndex] = replacement.first().sequence
                nextLastSequences[nextLastSequences.lastIndex] = replacement.last().sequence
                stagedChunks[replacementId] = replacement
                replacedChunkIds += previousId
                remaining = remaining.drop(moved.size)
            }
        }

        while (remaining.isNotEmpty()) {
            val chunk = remaining.take(pageSize)
            val id = newId()
            nextChunkIds += id
            nextFirstSequences += chunk.first().sequence
            nextLastSequences += chunk.last().sequence
            stagedChunks[id] = chunk
            remaining = remaining.drop(chunk.size)
        }

        val manifest = MessageArchiveManifest(
            archiveId = newId(),
            chunkIds = nextChunkIds,
            messageCount = oldManifest.messageCount + appended.size,
            nextSequence = appended.last().sequence,
            chunkFirstSequences = nextFirstSequences,
            chunkLastSequences = nextLastSequences
        )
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

    fun manifest(storyId: String): MessageArchiveManifest? = readManifest(storyId)

    private fun readManifest(storyId: String): MessageArchiveManifest? {
        val encoded = storage.getString(manifestKey(storyId)) ?: return null
        val decoded = MessageArchiveManifest.decode(decrypt(encoded))
        if (decoded.chunkIds.isEmpty() ||
            (decoded.schemaVersion == MessageArchiveManifest.CURRENT_SCHEMA &&
                decoded.chunkFirstSequences.size == decoded.chunkIds.size)
        ) return decoded

        // Schema 1 manifests have no sequence index. Build it once from the
        // existing immutable chunks and atomically publish the upgraded manifest.
        val chunks = decoded.chunkIds.map { readChunk(storyId, it) }
        val upgraded = decoded.copy(
            schemaVersion = MessageArchiveManifest.CURRENT_SCHEMA,
            chunkFirstSequences = chunks.map { it.first().sequence },
            chunkLastSequences = chunks.map { it.last().sequence }
        )
        check(storage.commit(mapOf(manifestKey(storyId) to encrypt(upgraded.encode())))) {
            "No se pudo actualizar el índice del archivo histórico."
        }
        return upgraded
    }

    private fun readChunk(storyId: String, id: String): List<ChatMessage> {
        val encoded = storage.getString(chunkKey(storyId, id))
            ?: throw IllegalStateException("Falta un bloque del historial cifrado.")
        return decodeMessages(decrypt(encoded))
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
                    JSONArray().also { array -> readers.forEach(array::put) }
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
                    val readers = item.optJSONArray("privateReaders") ?: JSONArray()
                    (0 until readers.length()).map { index -> readers.optString(index) }
                        .filter { it.isNotBlank() }
                        .distinct()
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
