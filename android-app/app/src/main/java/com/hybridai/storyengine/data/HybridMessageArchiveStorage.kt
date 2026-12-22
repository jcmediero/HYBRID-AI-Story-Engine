package com.hybridai.storyengine.data

/**
 * Keeps archive chunks on private files while retaining the existing
 * SharedPreferences transaction boundary for manifests and story metadata.
 *
 * EncryptedMessageArchiveStore stages chunk writes before publishing a manifest.
 * This adapter preserves that ordering: file chunks are durable first, then the
 * manifest and its extra metadata are committed together in SharedPreferences.
 * On deletion, the manifest is removed first; leftover files are harmless orphans.
 */
internal class HybridMessageArchiveStorage(
    private val metadata: MessageArchiveStorage,
    private val chunks: MessageArchiveStorage
) : MessageArchiveStorage {
    override fun getString(key: String): String? =
        if (isChunkKey(key)) chunks.getString(key) ?: metadata.getString(key)
        else metadata.getString(key)

    override fun getLong(key: String, defaultValue: Long): Long =
        metadata.getLong(key, defaultValue)

    override fun getInt(key: String, defaultValue: Int): Int =
        metadata.getInt(key, defaultValue)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        metadata.getBoolean(key, defaultValue)

    override fun commit(updates: Map<String, Any>, removals: Set<String>): Boolean {
        require((updates.keys intersect removals).isEmpty()) {
            "A storage transaction cannot update and remove the same key."
        }
        val chunkUpdates = updates.filterKeys(::isChunkKey)
        val metadataUpdates = updates.filterKeys { !isChunkKey(it) }
        val chunkRemovals = removals.filterTo(linkedSetOf(), ::isChunkKey)
        val metadataRemovals = removals.filterTo(linkedSetOf()) { !isChunkKey(it) }

        // Stage chunks first. A failed metadata publication leaves only unreferenced
        // files, never a manifest pointing at chunks that have not been persisted.
        if (chunkUpdates.isNotEmpty() && !chunks.commit(chunkUpdates)) return false
        if ((metadataUpdates.isNotEmpty() || metadataRemovals.isNotEmpty()) &&
            !metadata.commit(metadataUpdates, metadataRemovals)
        ) return false

        // Manifest/metadata deletion is already durable. Failure to remove old
        // chunk files only leaks reclaimable space; it cannot corrupt visible data.
        if (chunkRemovals.isNotEmpty()) chunks.commit(emptyMap(), chunkRemovals)
        return true
    }

    override fun keysWithPrefix(prefix: String): Set<String> =
        (metadata.keysWithPrefix(prefix) + chunks.keysWithPrefix(prefix)).toSet()

    /**
     * Idempotently migrates pre-existing chunk values from SharedPreferences to
     * files. The old copies remain until every new copy has been read back exactly.
     */
    fun migrateChunks(prefix: String): Boolean {
        val legacyKeys = metadata.keysWithPrefix(prefix).filter(::isChunkKey)
        if (legacyKeys.isEmpty()) return true
        val values = legacyKeys.associateWith { key ->
            checkNotNull(metadata.getString(key)) { "A legacy archive chunk disappeared during migration." }
        }
        if (!chunks.commit(values)) return false
        values.forEach { (key, expected) ->
            check(chunks.getString(key) == expected) {
                "A migrated archive chunk failed read-back verification."
            }
        }
        return metadata.commit(emptyMap(), legacyKeys.toSet())
    }

    private fun isChunkKey(key: String): Boolean = key.startsWith("messages_chunk_")
}
