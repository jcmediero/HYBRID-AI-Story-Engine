package com.hybridai.storyengine.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.io.File
import java.io.StringReader
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.BadPaddingException
import javax.crypto.IllegalBlockSizeException
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore

data class Story(
    val title: String,
    val premise: String,
    val id: String = UUID.randomUUID().toString(),
    val characterName: String = "",
    val characterDescription: String = "",
    val characterBackground: String = "",
    /** Optional player-authored plot outline; interpreted as flexible guidance. */
    val storyline: String = "",
    /** Compact per-story Narrator voice preset; unknown values fall back to balanced. */
    val narratorStyleProfile: String = "balanced",
    /** Independent emotional tone; unknown values fall back to neutral. */
    val narratorTone: String = "neutral",
    /** Narrative intensity level; unknown values fall back to balanced. */
    val narratorIntensity: String = "balanced",
    /** Narrator presence is opt-in; legacy stories remain invisible by default. */
    val narratorPresenceMode: String = "invisible",
    val narratorPresencePersona: String = "neutral",
    val narratorFourthWall: String = "never",
    val narratorCharacterName: String = "",
    val narratorCharacterDescription: String = "",
    /** Explicit per-story character registry; empty for legacy stories. */
    val characters: List<StoryCharacter> = emptyList()
)

enum class ChatSegmentKind(val key: String) {
    PLAYER("player"),
    NARRATION("narration"),
    CHARACTER_DIALOGUE("character_dialogue"),
    NARRATOR_ASIDE("narrator_aside"),
    NARRATOR_CHARACTER("narrator_character");

    companion object {
        fun fromKey(key: String?): ChatSegmentKind =
            values().firstOrNull { it.key == key } ?: NARRATION
    }
}

/** Canonical character record. Portrait references are local opaque IDs, not file paths. */
data class StoryCharacter(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val description: String = "",
    val background: String = "",
    val portraitRef: String = ""
)

internal object StoryDeletionProjection {
    fun remaining(stories: List<Story>, deletedStoryId: String): List<Story> =
        stories.filterNot { it.id == deletedStoryId }

    fun excludingDeleted(stories: List<Story>, deletedStoryIds: Set<String>): List<Story> =
        stories.filterNot { it.id in deletedStoryIds }
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isIncomplete: Boolean = false,
    /** Typed speaker metadata; text stays marker-free canonical content for storage and memory. */
    val segmentKind: String = if (role == "user") ChatSegmentKind.PLAYER.key else ChatSegmentKind.NARRATION.key,
    val speakerName: String = "",
    /** Stable story-scoped identity used for future portrait and Character Studio lookup. */
    val speakerId: String = "",
    /** Monotonic per-story identity used by Orchestrator recovery; zero means legacy/unassigned. */
    val sequence: Long = 0L,
    /**
     * Durable privacy scope from historical archives. null means legacy/unclassified;
     * an empty list means public. Recovery must preserve this distinction.
     */
    val privateReaders: List<String>? = null
)

data class HistoryMutationResult(
    val messages: List<ChatMessage>,
    val persisted: Boolean
)

data class OrchestratorRecoverySnapshot(
    val messages: List<ChatMessage>,
    val recoveryCursor: Long,
    val pendingFlag: Boolean
)

/** Consistent in-memory view of one story's canonical knowledge documents. */
data class StoryKnowledgeSnapshot(
    val storyMemory: StoryMemory,
    val segmentedMemory: SegmentedStoryMemory,
    val narrativeMemory: NarrativeMemory,
    val personalityMemory: CharacterPersonalityMemory
)

/** Stable identifiers retained across in-place app upgrades. */
internal object VaultStorageContract {
    const val PREFERENCES_NAME = "hybrid_vault"
    const val KEY_ALIAS = "hybrid_story_vault_key"
}

class VaultStore internal constructor(
    context: Context,
    preferencesName: String,
    private val alias: String,
    private val encryptOverride: ((String) -> String)? = null,
    private val decryptOverride: ((String) -> String)? = null,
    /** Test seam for verifying fail-closed behavior when the migration commit is rejected. */
    private val migrationCommitOverride: ((String) -> Boolean)? = null
) {
    /** Preserve the app's public production constructor and storage contract. */
    constructor(context: Context) : this(
        context,
        VaultStorageContract.PREFERENCES_NAME,
        VaultStorageContract.KEY_ALIAS
    )

    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val appFilesDirectory = context.filesDir

    fun readStories(): List<Story> = synchronized(memoryUpdateLock) { readStoriesStrict() }

    /**
     * Inspect the encrypted story index without triggering legacy ID migration or any write.
     *
     * The exact encrypted SharedPreferences value is left untouched for every outcome.
     * Decryption requires the existing Android Keystore key; inspection never creates one.
     */
    internal fun inspectStoryIndexForRecovery(): StoryIndexVaultInspection =
        inspectStoryIndexForRecovery(::getExistingKey)

    /**
     * Key-provider seam keeps the production path bound to the existing Android Keystore key,
     * while allowing the complete read-only inspection pipeline to be tested with a software key.
     */
    internal fun inspectStoryIndexForRecovery(
        existingKeyProvider: () -> SecretKey?
    ): StoryIndexVaultInspection = synchronized(memoryUpdateLock) {
        if (!preferences.contains("stories")) {
            return@synchronized StoryIndexVaultInspection.Missing
        }

        val encoded = try {
            preferences.getString("stories", null)
        } catch (_: ClassCastException) {
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.STORED_VALUE_TYPE
            )
        }
        if (encoded == null) {
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.STORED_VALUE_TYPE
            )
        }

        val key = try {
            existingKeyProvider()
        } catch (_: Exception) {
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            )
        } ?: return@synchronized StoryIndexVaultInspection.Unreadable(
            StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
        )

        val plaintext = try {
            decryptWithKey(encoded, key)
        } catch (_: IllegalArgumentException) {
            // Invalid Base64 or a payload too short to contain the GCM IV and tag.
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            )
        } catch (_: BadPaddingException) {
            // Includes AEADBadTagException: authentication failed for this ciphertext.
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            )
        } catch (_: IllegalBlockSizeException) {
            // Some Android Keystore/provider failures surface during doFinal as
            // IllegalBlockSizeException. Do not label these as authenticated corruption.
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            )
        } catch (_: GeneralSecurityException) {
            // Cipher/provider/key initialization failures are not evidence of corrupt data.
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            )
        } catch (_: java.security.ProviderException) {
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            )
        } catch (_: Exception) {
            // Unknown crypto-path failures must not be mislabeled as authenticated corruption.
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            )
        }

        val array = try {
            // Android's JSONObject/JSONArray parser is lenient about trailing content.
            // Preflight with strict streaming JSON parsing so no valid prefix is accepted
            // while silently ignoring bytes that follow the root array.
            val reader = JsonReader(StringReader(plaintext))
            reader.isLenient = false
            reader.use {
                it.beginArray()
                while (it.hasNext()) it.skipValue()
                it.endArray()
                check(it.peek() == JsonToken.END_DOCUMENT) {
                    "El documento JSON contiene datos adicionales."
                }
            }
            JSONArray(plaintext)
        } catch (_: Exception) {
            return@synchronized StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
            )
        }

        try {
            StoryIndexVaultInspection.Scanned(StoryIndexRecoveryScanner.scan(array))
        } catch (_: Exception) {
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.RECORD_SCAN
            )
        }
    }


    /** Strict variant for destructive operations: malformed storage must never look like an empty list. */
    private fun readStoriesStrict(): List<Story> {
        val encoded = preferences.getString("stories", null) ?: return emptyList()
        val json = decrypt(encoded)
        val array = JSONArray(json)
        val decoded = PersistedStoryDecoder.decode(array)
        val migrated = decoded.stories
        val deletedIds = preferences.getStringSet("deleted_story_ids", emptySet()).orEmpty().toSet()
        if (decoded.requiresIdMigration) {
            // Migrate only the missing IDs in the parsed source document. Re-encoding
            // from Story would silently discard fields introduced by newer app versions.
            val migratedJson = StoryIndexMigration.encodePreservingUnknownFields(
                source = array,
                migratedStories = migrated,
                deletedStoryIds = deletedIds
            )
            val encrypted = encrypt(migratedJson)
            val committed = migrationCommitOverride?.invoke(encrypted)
                ?: preferences.edit().putString("stories", encrypted).commit()
            if (!committed) {
                // SharedPreferences updates its in-memory map before disk I/O. A failed
                // commit can therefore expose the migrated value to a retry in this process.
                // Restore the original encrypted source in memory and queue its disk rewrite
                // before propagating failure; never let a retry mistake an unpersisted
                // migration for a completed one.
                val restored = preferences.edit().putString("stories", encoded).commit()
                if (!restored) {
                    throw IllegalStateException(
                        "Falló la migración y tampoco se pudo confirmar la restauración duradera del índice original."
                    )
                }
                throw IllegalStateException(
                    "No se pudo confirmar la migración duradera de los identificadores de historias; se restauró el índice original."
                )
            }
        }
        return StoryDeletionProjection.excludingDeleted(migrated, deletedIds)
    }

    /** Must be called while holding memoryUpdateLock, shared with deleteStory. */
    private fun isStoryDeletedLocked(storyId: String): Boolean =
        StoryDeletionWriteGuard.isDeleted(
            storyId,
            preferences.getStringSet("deleted_story_ids", emptySet()).orEmpty().toSet()
        )

    /** Reject every late mutation after the durable tombstone has been committed. */
    private fun ensureStoryNotDeletedLocked(storyId: String) {
        check(!isStoryDeletedLocked(storyId)) {
            "La historia '$storyId' ha sido eliminada; se rechaza la escritura tardía."
        }
    }

    /**
     * Re-encode known fields while carrying forward unknown fields from the current source
     * document. This must be used for ordinary list writes and deletion as well as ID migration:
     * otherwise the first later edit would erase forward-compatible metadata.
     */
    private fun encodeStoriesPreservingUnknownFields(stories: List<Story>): String {
        val source = preferences.getString("stories", null)?.let { JSONArray(decrypt(it)) }
        val sourceById = buildMap<String, JSONObject> {
            if (source != null) {
                for (index in 0 until source.length()) {
                    val record = source.getJSONObject(index)
                    val id = record.opt("id") as? String ?: continue
                    if (id.isNotBlank()) put(id, record)
                }
            }
        }

        val output = JSONArray()
        stories.forEach { story ->
            val record = sourceById[story.id]?.let { JSONObject(it.toString()) } ?: JSONObject()
            record.put("id", story.id)
                .put("title", story.title)
                .put("premise", story.premise)
                .put("characterName", story.characterName)
                .put("characterDescription", story.characterDescription)
                .put("characterBackground", story.characterBackground)
                .put("storyline", story.storyline)
                .put("narratorStyleProfile", story.narratorStyleProfile)
                .put("narratorTone", story.narratorTone)
                .put("narratorIntensity", story.narratorIntensity)
                .put("narratorPresenceMode", story.narratorPresenceMode)
                .put("narratorPresencePersona", story.narratorPresencePersona)
                .put("narratorFourthWall", story.narratorFourthWall)
                .put("narratorCharacterName", story.narratorCharacterName)
                .put("narratorCharacterDescription", story.narratorCharacterDescription)
                .put("characters", encodeCharactersPreservingUnknownFields(
                    story.characters,
                    record.optJSONArray("characters")
                ))
            output.put(record)
        }
        return encrypt(output.toString())
    }

    private fun encodeCharactersPreservingUnknownFields(
        characters: List<StoryCharacter>,
        source: JSONArray?
    ): JSONArray {
        val sourceById = buildMap<String, JSONObject> {
            if (source != null) {
                for (index in 0 until source.length()) {
                    val record = source.optJSONObject(index) ?: continue
                    val id = record.opt("id") as? String ?: continue
                    if (id.isNotBlank()) put(id, record)
                }
            }
        }
        return JSONArray().apply {
            characters.forEach { character ->
                val canonical = StoryCharacterJson.encode(listOf(character)).getJSONObject(0)
                val record = sourceById[character.id]?.let { JSONObject(it.toString()) } ?: JSONObject()
                val keys = canonical.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    record.put(key, canonical.get(key))
                }
                put(record)
            }
        }
    }

    private fun persistStories(stories: List<Story>): List<Story> {
        // A stale UI snapshot must never resurrect a story after its deletion.
        val deletedIds = preferences.getStringSet("deleted_story_ids", emptySet()).orEmpty().toSet()
        val persistedStories = StoryDeletionProjection.excludingDeleted(stories, deletedIds)
        preferences.edit().putString("stories", encodeStoriesPreservingUnknownFields(persistedStories)).apply()
        return persistedStories
    }

    fun writeStories(stories: List<Story>): List<Story> = synchronized(memoryUpdateLock) {
        // Never replace an existing encrypted list until it has been read successfully.
        if (preferences.contains("stories")) readStoriesStrict()
        persistStories(stories)
    }

    fun deleteStory(storyId: String): List<Story> = synchronized(memoryUpdateLock) {
        // Read the latest persisted list inside the same lock. A list snapshot
        // captured by Compose before queued writes finish could otherwise drop
        // unrelated story edits when the delete commits.
        val remainingStories = StoryDeletionProjection.remaining(readStoriesStrict(), storyId)
        // Retain a durable tombstone so any stale full-list write is filtered.
        val deletedIds = preferences.getStringSet("deleted_story_ids", emptySet()).orEmpty().toMutableSet()
        deletedIds.add(storyId)
        // Retain a monotonically increasing tombstone generation so a late task
        // from a deleted story can never match a newly created story with the same ID.
        val invalidatedGeneration = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId)).first.generation
        val editor = preferences.edit()
            .putStringSet("deleted_story_ids", deletedIds)
.putString("stories", encodeStoriesPreservingUnknownFields(remainingStories))
            .putLong("memory_update_generation_$storyId", invalidatedGeneration)
            .remove("messages_$storyId")
            .remove("messages_manifest_$storyId")
            .remove("story_memory_$storyId")
            .remove("segmented_memory_$storyId")
            .remove("narrative_memory_$storyId")
            .remove("personality_memory_$storyId")
            .remove("diagnostic_report_$storyId")
            .remove("activity_log_$storyId")
            .remove("memory_update_pending_$storyId")
            .remove("orchestrator_recovery_cursor_$storyId")
            .remove("message_sequence_counter_$storyId")
            .remove("message_sequence_schema_$storyId")
            .remove("opening_suppressed_$storyId")
        preferences.all.keys
            .filter { it.startsWith("messages_chunk_${storyId}_") }
            .forEach(editor::remove)
        check(editor.commit()) {
            "No se pudo confirmar la eliminación duradera de la historia."
        }
        remainingStories
    }

    /** Legacy boolean remains readable while generation metadata is introduced. */
    fun readMemoryUpdatePending(storyId: String): Boolean =
        readMemoryUpdateState(storyId).pending

    fun readMemoryUpdateState(storyId: String): MemoryUpdateState = synchronized(memoryUpdateLock) {
        MemoryUpdateState(
            generation = preferences.getLong("memory_update_generation_$storyId", 0L),
            pending = preferences.getBoolean("memory_update_pending_$storyId", false)
        )
    }

    /** Persist a new latest-wins ticket before background analysis begins. */
    fun beginMemoryUpdate(storyId: String): MemoryUpdateTicket = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        val (next, generation) = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId))
        DurablePreferencesCommit.requireCommitted(
            commit = {
                preferences.edit()
                    .putLong("memory_update_generation_$storyId", next.generation)
                    .putBoolean("memory_update_pending_$storyId", true)
                    .commit()
            },
            failureMessage = "No se pudo confirmar el ticket de memoria antes de iniciar el análisis."
        )
        MemoryUpdateTicket(storyId, generation)
    }

    fun isCurrentMemoryUpdate(ticket: MemoryUpdateTicket): Boolean = synchronized(memoryUpdateLock) {
        !isStoryDeletedLocked(ticket.storyId) &&
            MemoryUpdateLedger.isCurrent(readMemoryUpdateState(ticket.storyId), ticket)
    }

    /** A stale task cannot change the pending state owned by a newer ticket. */
    fun markMemoryUpdatePending(ticket: MemoryUpdateTicket): Boolean = synchronized(memoryUpdateLock) {
        if (isStoryDeletedLocked(ticket.storyId)) return@synchronized false
        val current = readMemoryUpdateState(ticket.storyId)
        if (!MemoryUpdateLedger.isCurrent(current, ticket)) return@synchronized false
        if (current.pending) return@synchronized true
        val next = MemoryUpdateLedger.markPending(current, ticket)
        preferences.edit()
            .putBoolean("memory_update_pending_${ticket.storyId}", next.pending)
            .commit()
    }

    /** Clear pending only when this exact generation still owns the update. */
    fun completeMemoryUpdate(ticket: MemoryUpdateTicket): Boolean = synchronized(memoryUpdateLock) {
        if (isStoryDeletedLocked(ticket.storyId)) return@synchronized false
        val current = readMemoryUpdateState(ticket.storyId)
        if (!MemoryUpdateLedger.isCurrent(current, ticket)) return@synchronized false
        val next = MemoryUpdateLedger.complete(current, ticket)
        preferences.edit()
            .putBoolean("memory_update_pending_${ticket.storyId}", next.pending)
            .commit()
    }

    /**
     * Commit all continuity documents and clear the pending flag in one
     * SharedPreferences transaction, but only for the current turn and ticket.
     */
    fun commitMemoryUpdate(
        ticket: MemoryUpdateTicket,
        storyMemory: StoryMemory,
        segmentedMemory: SegmentedStoryMemory,
        personalityMemory: CharacterPersonalityMemory?,
        shouldCommit: () -> Boolean,
        recoveryCursor: Long? = null,
        pendingAfterCommit: Boolean = false
    ): MemoryUpdateWriteResult = synchronized(memoryUpdateLock) {
        if (isStoryDeletedLocked(ticket.storyId)) return@synchronized MemoryUpdateWriteResult.STALE
        val current = readMemoryUpdateState(ticket.storyId)
        if (!MemoryUpdateLedger.isCurrent(current, ticket) || !shouldCommit()) {
            return@synchronized MemoryUpdateWriteResult.STALE
        }
        val completedState = MemoryUpdateLedger.complete(current, ticket, pendingAfterCommit)
        val previousCursor = preferences.getLong("orchestrator_recovery_cursor_${ticket.storyId}", 0L)
        val editor = preferences.edit()
            .putString("story_memory_${ticket.storyId}", encrypt(storyMemory.toJson()))
            .putString("segmented_memory_${ticket.storyId}", encrypt(segmentedMemory.toJson()))
            .putBoolean("memory_update_pending_${ticket.storyId}", completedState.pending)
        if (personalityMemory != null) {
            editor.putString("personality_memory_${ticket.storyId}", encrypt(personalityMemory.toJson()))
        }
        if (recoveryCursor != null) {
            require(recoveryCursor >= preferences.getLong("orchestrator_recovery_cursor_${ticket.storyId}", 0L)) {
                "El cursor de recuperación no puede retroceder."
            }
            editor.putLong("orchestrator_recovery_cursor_${ticket.storyId}", recoveryCursor)
        }
        val saved = editor.commit()
        if (!saved) {
            // A failed disk commit must never leave the in-memory queue marked complete.
            preferences.edit()
                .putBoolean("memory_update_pending_${ticket.storyId}", true)
                .putLong("orchestrator_recovery_cursor_${ticket.storyId}", previousCursor)
                .apply()
            return@synchronized MemoryUpdateWriteResult.PENDING_RETRY
        }
        MemoryUpdateWriteResult.COMMITTED
    }

    /**
     * Save personality proposals without completing canonical memory recovery.
     * This path deliberately cannot advance the recovery cursor.
     */
    fun writePersonalityMemoryForUpdate(
        ticket: MemoryUpdateTicket,
        memory: CharacterPersonalityMemory,
        shouldCommit: () -> Boolean
    ): MemoryUpdateWriteResult = synchronized(memoryUpdateLock) {
        if (isStoryDeletedLocked(ticket.storyId) ||
            !MemoryUpdateLedger.isCurrent(readMemoryUpdateState(ticket.storyId), ticket) || !shouldCommit()) {
            return@synchronized MemoryUpdateWriteResult.STALE
        }
        val editor = preferences.edit()
            .putString("personality_memory_${ticket.storyId}", encrypt(memory.toJson()))
            .putBoolean("memory_update_pending_${ticket.storyId}", true)
        if (editor.commit()) {
            MemoryUpdateWriteResult.COMMITTED
        } else {
            // Keep the retry visible; the canonical recovery cursor is untouched.
            preferences.edit()
                .putBoolean("memory_update_pending_${ticket.storyId}", true)
                .apply()
            MemoryUpdateWriteResult.PENDING_RETRY
        }
    }

    fun readOpeningSuppressed(storyId: String): Boolean =
        preferences.getBoolean("opening_suppressed_$storyId", false)

    fun writeOpeningSuppressed(storyId: String, suppressed: Boolean) = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        preferences.edit().putBoolean("opening_suppressed_$storyId", suppressed).apply()
    }


    /**
     * Archive I/O entry points below must be called from Dispatchers.IO.
     * Migration is idempotent: the legacy blob is retained until every encrypted
     * chunk has been read back and the manifest plus sequence metadata are committed.
     */
    private val messageArchive by lazy {
        EncryptedMessageArchiveStore(
            storage = SharedPreferencesMessageArchiveStorage(preferences),
            encrypt = ::encrypt,
            decrypt = ::decrypt,
            readOnlyFileChunkReader = ReadOnlyFileMessageArchiveReader(
                File(appFilesDirectory, "message_archive_chunks")
            )
        )
    }

    private fun ensureMessageArchiveLocked(storyId: String) {
        // Even a read-triggered legacy migration must not recreate data after deletion.
        ensureStoryNotDeletedLocked(storyId)
        if (messageArchive.hasManifest(storyId)) {
            // Any published manifest is authoritative, including historical schemas.
            // Reading is handled by the strict compatibility decoder; never migrate
            // or fall back to a legacy blob merely because the current writer is older.
            return
        }

        val legacy = preferences.getString("messages_$storyId", null)
        if (legacy == null) {
            check(messageArchive.replace(storyId, emptyList())) {
                "No se pudo inicializar el archivo del historial."
            }
            return
        }

        val array = JSONArray(decrypt(legacy))
        var repairedMissingIds = false
        val raw = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val role = item.optString("role", "assistant")
            val storedId = item.optString("id")
            if (storedId.isBlank()) repairedMissingIds = true
            ChatMessage(
                id = storedId.ifBlank { UUID.randomUUID().toString() },
                role = role,
                text = item.optString("text", ""),
                timestamp = item.optLong("timestamp", System.currentTimeMillis()),
                isIncomplete = item.optBoolean("isIncomplete", false),
                segmentKind = item.optString(
                    "segmentKind",
                    if (role == "user") ChatSegmentKind.PLAYER.key else ChatSegmentKind.NARRATION.key
                ),
                speakerName = item.optString("speakerName", ""),
                speakerId = item.optString("speakerId", ""),
                sequence = item.optLong("sequence", 0L),
                privateReaders = MessagePrivacyScopeCodec.decode(item)
            )
        }
        val repair = MessageSequenceRepair.repair(
            messages = raw,
            schemaVersion = preferences.getInt("message_sequence_schema_$storyId", 0),
            storedCounter = preferences.getLong("message_sequence_counter_$storyId", 0L),
            repairedMissingIds = repairedMissingIds
        )
        val metadata = mutableMapOf<String, Any>(
            "message_sequence_counter_$storyId" to repair.nextCounter,
            "message_sequence_schema_$storyId" to 1
        )
        if (repair.identityChanged) {
            val (nextState, _) = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId))
            metadata["memory_update_generation_$storyId"] = nextState.generation
            metadata["memory_update_pending_$storyId"] = true
            metadata["orchestrator_recovery_cursor_$storyId"] = 0L
        }
        check(messageArchive.replace(
            storyId = storyId,
            messages = repair.messages,
            extraValues = metadata,
            removeLegacyKeyAfterCommit = true
        )) {
            "No se pudo confirmar la migración del historial. El historial antiguo se conserva."
        }
    }

    /**
     * Cheap count for the story list. Reads the manifest when available; for an
     * unmigrated story it counts the legacy JSON without migrating or loading messages.
     */
    internal fun readMessageCount(storyId: String): Int = synchronized(memoryUpdateLock) {
        messageArchive.readMessageCount(storyId)?.let { return@synchronized it }
        val legacy = preferences.getString("messages_$storyId", null) ?: return@synchronized 0
        JSONArray(decrypt(legacy)).length()
    }

    /**
     * Read-only support inspection for a single message archive. Unlike normal
     * history reads, this bypasses strict manifest decoding and never migrates,
     * repairs, deletes, or rewrites any archive value.
     */
    internal fun inspectMessageArchiveForDiagnostics(
        storyId: String
    ): MessageArchiveDiagnosticSnapshot = synchronized(memoryUpdateLock) {
        // This path must never call decrypt(), because decrypt() falls back to
        // getOrCreateKey() and could create a replacement key when the original is absent.
        // Resolve the existing key only, and only if a manifest is actually present.
        val readOnlyDecrypt: (String) -> String = decryptOverride ?: { encoded ->
            val existingKey = try {
                getExistingKey()
            } catch (_: Exception) {
                throw MessageArchiveDiagnosticKeyUnavailableException()
            } ?: throw MessageArchiveDiagnosticKeyUnavailableException()
            decryptWithKey(encoded, existingKey)
        }
        val snapshot = messageArchive.inspectForDiagnostics(
            storyId = storyId,
            decryptManifest = readOnlyDecrypt
        )
        // Inspect the historical file-backed chunk directory without using
        // FileMessageArchiveStorage, whose normal reads replay pending journals.
        val fileSnapshot = FileMessageArchiveDiagnostic.inspect(
            directory = File(appFilesDirectory, "message_archive_chunks"),
            storyId = storyId,
            referencedChunkIds = snapshot.referencedChunkIdsForInspection
        )
        val recovery = inspectMessageArchiveForRecovery(storyId)
        snapshot.copy(
            fileBackedDirectoryPresent = fileSnapshot.directoryPresent,
            fileBackedStoredChunkCount = fileSnapshot.storedStoryChunkCount,
            fileBackedReferencedChunkCount = fileSnapshot.referencedChunkCount,
            fileBackedMissingReferencedChunkCount = fileSnapshot.missingReferencedChunkCount,
            fileBackedInvalidEntryCount = fileSnapshot.invalidEntryCount,
            fileBackedTransactionJournalPresent = fileSnapshot.transactionJournalPresent,
            fileBackedIssue = fileSnapshot.issue,
            readOnlyRecoveryStatus = recovery.status.name,
            readOnlyVerifiedMessageCount = recovery.verifiedMessageCount,
            readOnlyVerifiedChunkCount = if (
                recovery.status == ReadOnlyArchiveRecoveryStatus.VALIDATED
            ) recovery.chunkCount else 0
        )
    }

    /**
     * Authenticates and validates a historical message archive without constructing the
     * normal archive storage adapter. This path never replays transaction.json, creates
     * a Keystore key, writes a manifest, or removes source files.
     */
    internal fun inspectMessageArchiveForRecovery(
        storyId: String
    ): ReadOnlyArchiveRecoveryInspection = synchronized(memoryUpdateLock) {
        val encryptedManifest = try {
            preferences.getString("messages_manifest_$storyId", null)
        } catch (_: Exception) {
            return@synchronized ReadOnlyArchiveRecoveryInspection(
                ReadOnlyArchiveRecoveryStatus.STORAGE_UNAVAILABLE
            )
        } ?: return@synchronized ReadOnlyArchiveRecoveryInspection(
            ReadOnlyArchiveRecoveryStatus.MANIFEST_MISSING
        )

        val existingKey = if (decryptOverride == null) {
            try {
                getExistingKey()
            } catch (_: Exception) {
                null
            } ?: return@synchronized ReadOnlyArchiveRecoveryInspection(
                ReadOnlyArchiveRecoveryStatus.KEY_UNAVAILABLE
            )
        } else null
        val readOnlyDecrypt: (String) -> String = decryptOverride ?: { encoded ->
            decryptWithKey(encoded, checkNotNull(existingKey))
        }

        val manifest = try {
            ReadOnlyMessageArchiveManifest.decode(readOnlyDecrypt(encryptedManifest))
        } catch (error: Exception) {
            val status = when {
                error.message?.contains("Unsupported message archive schema") == true ->
                    ReadOnlyArchiveRecoveryStatus.UNSUPPORTED_SCHEMA
                error is java.security.GeneralSecurityException ||
                    error is IllegalArgumentException && error.message?.contains("Datos cifrados") == true ->
                    ReadOnlyArchiveRecoveryStatus.DECRYPTION_FAILED
                else -> ReadOnlyArchiveRecoveryStatus.INVALID_MANIFEST
            }
            return@synchronized ReadOnlyArchiveRecoveryInspection(status)
        }

        val fileReader = ReadOnlyFileMessageArchiveReader(
            File(appFilesDirectory, "message_archive_chunks")
        )
        val chunks = mutableListOf<List<ChatMessage>>()
        for (chunkId in manifest.chunkIds) {
            val key = "messages_chunk_${storyId}_${chunkId}"
            val preferenceValue = try {
                preferences.getString(key, null)
            } catch (_: Exception) {
                return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.STORAGE_UNAVAILABLE,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    chunkCount = manifest.chunkIds.size
                )
            }
            val fileValue = fileReader.readString(key)
            val resolved = ReadOnlyMessageArchiveChunkResolver.resolve(preferenceValue, fileValue)
            val ciphertext = when (resolved) {
                ReadOnlyChunkResolution.Missing -> return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.CHUNK_MISSING,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
                ReadOnlyChunkResolution.Conflict -> return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.CHUNK_CONFLICT,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
                ReadOnlyChunkResolution.JournalPending -> return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.JOURNAL_PENDING,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
                ReadOnlyChunkResolution.InvalidFileEntry -> return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.INVALID_FILE_ENTRY,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
                ReadOnlyChunkResolution.StorageUnavailable -> return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.STORAGE_UNAVAILABLE,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
                is ReadOnlyChunkResolution.Found -> resolved.ciphertext
            }
            val decoded = try {
                ReadOnlyMessageArchivePayload.decodeChunk(readOnlyDecrypt(ciphertext))
            } catch (_: java.security.GeneralSecurityException) {
                return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.DECRYPTION_FAILED,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
            } catch (_: Exception) {
                return@synchronized ReadOnlyArchiveRecoveryInspection(
                    ReadOnlyArchiveRecoveryStatus.INVALID_CHUNK_PAYLOAD,
                    schemaVersion = manifest.schemaVersion,
                    declaredMessageCount = manifest.messageCount,
                    verifiedMessageCount = chunks.sumOf { it.size },
                    chunkCount = manifest.chunkIds.size
                )
            }
            chunks += decoded
        }

        val messages = try {
            ReadOnlyMessageArchivePayload.validateArchive(manifest, chunks)
        } catch (_: Exception) {
            return@synchronized ReadOnlyArchiveRecoveryInspection(
                ReadOnlyArchiveRecoveryStatus.INVALID_ARCHIVE,
                schemaVersion = manifest.schemaVersion,
                declaredMessageCount = manifest.messageCount,
                verifiedMessageCount = chunks.sumOf { it.size },
                chunkCount = manifest.chunkIds.size
            )
        }
        ReadOnlyArchiveRecoveryInspection(
            status = ReadOnlyArchiveRecoveryStatus.VALIDATED,
            schemaVersion = manifest.schemaVersion,
            declaredMessageCount = manifest.messageCount,
            verifiedMessageCount = messages.size,
            chunkCount = manifest.chunkIds.size,
            messages = messages
        )
    }

    /** Latest bounded page. Invoke from Dispatchers.IO; migrates legacy data on first access. */
    internal fun readLatestMessagePage(storyId: String, limit: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE): MessageArchivePage =
        synchronized(memoryUpdateLock) {
            ensureMessageArchiveLocked(storyId)
            checkNotNull(messageArchive.readLatestPage(storyId, limit)) {
                "El manifiesto del historial desapareció durante la lectura."
            }
        }

    /** Immediately preceding bounded page. Invoke from Dispatchers.IO. */
    internal fun readMessagePageBefore(
        storyId: String,
        beforeSequence: Long,
        limit: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE
    ): MessageArchivePage = synchronized(memoryUpdateLock) {
        ensureMessageArchiveLocked(storyId)
        checkNotNull(messageArchive.readPageBefore(storyId, beforeSequence, limit)) {
            "El manifiesto del historial desapareció durante la lectura."
        }
    }

    /** Full-history iterator for export and Orchestrator recovery. Invoke from Dispatchers.IO. */
    internal fun readAllArchivedMessages(storyId: String): List<ChatMessage> =
        synchronized(memoryUpdateLock) {
            ensureMessageArchiveLocked(storyId)
            checkNotNull(messageArchive.readAll(storyId)) {
                "El manifiesto del historial desapareció durante la lectura."
            }
        }

    /**
     * Canonical archive writer for callers already running on Dispatchers.IO.
     * Preserves stable IDs/sequences, appends only a true suffix, and rewrites the
     * archive for edits, undo, regeneration or any non-prefix history mutation.
     */
    internal fun writeArchivedMessages(
        storyId: String,
        messages: List<ChatMessage>,
        invalidateMemoryUpdate: Boolean = false
    ): List<ChatMessage> = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        ensureMessageArchiveLocked(storyId)
        val existing = checkNotNull(messageArchive.readAll(storyId)) {
            "El manifiesto del historial desapareció antes de guardar."
        }
        val knownSequences = existing.associate { it.id to it.sequence }
        var next = maxOf(
            preferences.getLong("message_sequence_counter_$storyId", 0L),
            existing.maxOfOrNull { it.sequence } ?: 0L,
            messages.maxOfOrNull { it.sequence } ?: 0L
        )
        val usedSequences = mutableSetOf<Long>()
        val assigned = messages.map { message ->
            val stable = knownSequences[message.id] ?: message.sequence.takeIf { it > 0L }
            val sequence = if (stable != null && usedSequences.add(stable)) {
                stable
            } else {
                check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                next += 1L
                while (!usedSequences.add(next)) {
                    check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                    next += 1L
                }
                next
            }
            message.copy(sequence = sequence)
        }
        val nextCounter = maxOf(next, assigned.maxOfOrNull { it.sequence } ?: 0L)
        // Keep legacy readers coherent during the staged cutover. Publish the
        // complete compatibility blob in the same manifest commit as the archive.
        val legacyArray = JSONArray()
        assigned.forEach { message ->
            legacyArray.put(JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("text", message.text)
                .put("timestamp", message.timestamp)
                .put("isIncomplete", message.isIncomplete)
                .put("segmentKind", message.segmentKind)
                .put("speakerName", message.speakerName)
                .put("speakerId", message.speakerId)
                .put("sequence", message.sequence)
                .put("privateReaders", MessagePrivacyScopeCodec.encode(message.privateReaders)))
        }
        val metadata = mutableMapOf<String, Any>(
            "message_sequence_counter_$storyId" to nextCounter,
            "message_sequence_schema_$storyId" to 1,
            "messages_$storyId" to encrypt(legacyArray.toString())
        )
        if (invalidateMemoryUpdate) {
            val (nextState, _) = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId))
            metadata["memory_update_generation_$storyId"] = nextState.generation
            metadata["memory_update_pending_$storyId"] = true
            metadata["orchestrator_recovery_cursor_$storyId"] = 0L
        }

        val isAppend = assigned.size > existing.size &&
            assigned.take(existing.size) == existing
        val saved = if (isAppend) {
            messageArchive.append(storyId, assigned.drop(existing.size), extraValues = metadata)
        } else {
            messageArchive.replace(
                storyId = storyId,
                messages = assigned,
                extraValues = metadata,
                // This rewrite publishes a compatibility blob in the same commit.
                // Keep it after publication; migration-only replace calls retain the
                // default cleanup behavior and remove legacy data after verification.
                removeLegacyKeyAfterCommit = false
            )
        }
        check(saved) { "No se pudo confirmar el archivo cifrado del historial." }
        assigned
    }

    /**
     * Canonical full-history read. Call from Dispatchers.IO: first access may migrate
     * the legacy encrypted blob, and archive corruption must propagate rather than
     * masquerade as an empty conversation.
     */
    fun readMessages(storyId: String): List<ChatMessage> =
        readAllArchivedMessages(storyId)

    /**
     * Assign stable monotonic sequence numbers to new messages while preserving
     * identities already present in the incoming list (including undo restores).
     */
    fun writeMessages(storyId: String, messages: List<ChatMessage>): List<ChatMessage> =
        synchronized(memoryUpdateLock) {
            writeMessagesLocked(storyId, messages, invalidateMemoryUpdate = false)
        }

    /** Synchronous disk confirmation for completed turns; call from Dispatchers.IO. */
    fun writeMessagesDurably(storyId: String, messages: List<ChatMessage>): List<ChatMessage> =
        synchronized(memoryUpdateLock) {
            writeMessagesLocked(storyId, messages, invalidateMemoryUpdate = false, durable = true)
        }

    /**
     * Canonicalize message identities and optionally invalidate recovery in the
     * very same SharedPreferences commit. History edits must never persist with an
     * old cursor if the process is interrupted between two separate writes.
     */
    private fun writeMessagesLocked(
        storyId: String,
        messages: List<ChatMessage>,
        invalidateMemoryUpdate: Boolean,
        durable: Boolean = false
    ): List<ChatMessage> {
        ensureStoryNotDeletedLocked(storyId)
        val encoded = preferences.getString("messages_$storyId", null)
        // A failed legacy-history read must never be treated as an empty
        // history, otherwise this write could replace an unreadable stored blob.
        val existing = encoded?.let { JSONArray(decrypt(it)) }
        val knownSequences = mutableMapOf<String, Long>()
        if (existing != null) {
            for (index in 0 until existing.length()) {
                val item = existing.getJSONObject(index)
                val id = item.optString("id")
                val sequence = item.optLong("sequence", 0L)
                if (id.isNotBlank() && sequence > 0L) knownSequences[id] = sequence
            }
        }
        var next = preferences.getLong("message_sequence_counter_$storyId", 0L)
        next = maxOf(
            next,
            knownSequences.values.maxOrNull() ?: 0L,
            messages.maxOfOrNull { it.sequence } ?: 0L
        )
        val usedSequences = mutableSetOf<Long>()
        val assigned = messages.map { message ->
            // Existing UUID identity is authoritative. A restored undo message may
            // carry its original sequence even though it is no longer in current storage.
            val stable = knownSequences[message.id] ?: message.sequence.takeIf { it > 0L }
            val sequence = if (stable != null && usedSequences.add(stable)) {
                stable
            } else {
                check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                next += 1L
                while (!usedSequences.add(next)) {
                    check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                    next += 1L
                }
                next
            }
            message.copy(sequence = sequence)
        }
        val array = JSONArray()
        assigned.forEach { message ->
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
                .put("privateReaders", MessagePrivacyScopeCodec.encode(message.privateReaders)))
        }
        val editor = preferences.edit()
            .putString("messages_$storyId", encrypt(array.toString()))
            .putLong("message_sequence_counter_$storyId", maxOf(next, assigned.maxOfOrNull { it.sequence } ?: 0L))
            .putInt("message_sequence_schema_$storyId", 1)
        if (invalidateMemoryUpdate) {
            val (nextState, _) = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId))
            editor.putLong("memory_update_generation_$storyId", nextState.generation)
                .putBoolean("memory_update_pending_$storyId", true)
                .putLong("orchestrator_recovery_cursor_$storyId", 0L)
            DurablePreferencesCommit.requireCommitted(
                commit = editor::commit,
                failureMessage = "No se pudo confirmar el historial y su invalidación de memoria."
            )
        } else if (durable) {
            if (!editor.commit()) {
                // Best-effort fallback is retained, but callers are told the durable
                // write did not complete and must not report it as confirmed.
                editor.apply()
                throw IllegalStateException("No se pudo confirmar en disco el historial de la historia.")
            }
        } else {
            editor.apply()
        }
        return assigned
    }

    fun readOrchestratorRecoveryCursor(storyId: String): Long = synchronized(memoryUpdateLock) {
        preferences.getLong("orchestrator_recovery_cursor_$storyId", 0L)
    }

    /** Read one consistent, per-story recovery snapshot for process-resume handling. */
    fun readOrchestratorRecoverySnapshot(storyId: String): OrchestratorRecoverySnapshot =
        synchronized(memoryUpdateLock) {
            OrchestratorRecoverySnapshot(
                messages = readMessages(storyId),
                recoveryCursor = preferences.getLong("orchestrator_recovery_cursor_$storyId", 0L),
                pendingFlag = readMemoryUpdateState(storyId).pending
            )
        }

    /** Detect durable backlog even if the process died before setting the pending flag. */
    fun hasPendingOrchestratorRecovery(storyId: String): Boolean {
        val snapshot = readOrchestratorRecoverySnapshot(storyId)
        val history = snapshot.messages.map { message ->
            RecoveryMessage(
                sequence = message.sequence,
                role = message.role,
                text = message.text,
                isIncomplete = message.isIncomplete,
                segmentKind = message.segmentKind,
                speakerName = message.speakerName
            )
        }
        return OrchestratorRecoveryPlanner.hasPendingRecovery(
            history, snapshot.recoveryCursor, snapshot.pendingFlag
        )
    }

    /**
     * A history mutation invalidates both the recovery cursor and any in-flight
     * Orchestrator ticket. Keep work pending so the rebuilt history is replayed.
     */
    fun writeMessagesAndInvalidateMemoryUpdate(
        storyId: String,
        messages: List<ChatMessage>
    ): List<ChatMessage> = synchronized(memoryUpdateLock) {
        writeMessagesLocked(storyId, messages, invalidateMemoryUpdate = true)
    }

    fun invalidateMemoryUpdateForHistoryMutation(storyId: String) = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        val (next, _) = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId))
        val editor = preferences.edit()
            .putLong("memory_update_generation_$storyId", next.generation)
            .putBoolean("memory_update_pending_$storyId", true)
            .putLong("orchestrator_recovery_cursor_$storyId", 0L)
        DurablePreferencesCommit.requireCommitted(
            commit = editor::commit,
            failureMessage = "No se pudo confirmar la invalidación de memoria del historial."
        )
    }

    /**
     * Atomically persist an edited history, all derived memory documents, and a
     * fresh Orchestrator generation/cursor. Call from Dispatchers.IO because
     * commit() is synchronous. Failure returns null without a partial apply().
     */
    fun commitHistoryMutation(
        storyId: String,
        messages: List<ChatMessage>,
        storyMemory: StoryMemory,
        segmentedMemory: SegmentedStoryMemory,
        narrativeMemory: NarrativeMemory,
        personalityMemory: CharacterPersonalityMemory
    ): HistoryMutationResult = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        // This method is called from Dispatchers.IO. The archive manifest and all
        // derived memory documents are published in one final SharedPreferences commit.
        ensureMessageArchiveLocked(storyId)
        val existing = checkNotNull(messageArchive.readAll(storyId)) {
            "El manifiesto del historial desapareció antes de reconstruir la memoria."
        }
        val knownSequences = existing.associate { it.id to it.sequence }
        var next = maxOf(
            preferences.getLong("message_sequence_counter_$storyId", 0L),
            existing.maxOfOrNull { it.sequence } ?: 0L,
            messages.maxOfOrNull { it.sequence } ?: 0L
        )
        val usedSequences = mutableSetOf<Long>()
        val assigned = messages.map { message ->
            val stable = knownSequences[message.id] ?: message.sequence.takeIf { it > 0L }
            val sequence = if (stable != null && usedSequences.add(stable)) {
                stable
            } else {
                check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                next += 1L
                while (!usedSequences.add(next)) {
                    check(next < Long.MAX_VALUE) { "Se agotó la secuencia de mensajes de esta historia." }
                    next += 1L
                }
                next
            }
            message.copy(sequence = sequence)
        }
        val reconciledSegmentedMemory = segmentedMemory.retainWorldEventsBackedBy(assigned)
        val generation = MemoryUpdateLedger.begin(readMemoryUpdateState(storyId)).first.generation
        val legacyArray = JSONArray()
        assigned.forEach { message ->
            legacyArray.put(JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("text", message.text)
                .put("timestamp", message.timestamp)
                .put("isIncomplete", message.isIncomplete)
                .put("segmentKind", message.segmentKind)
                .put("speakerName", message.speakerName)
                .put("speakerId", message.speakerId)
                .put("sequence", message.sequence)
                .put("privateReaders", MessagePrivacyScopeCodec.encode(message.privateReaders)))
        }
        val metadata = mapOf<String, Any>(
            "message_sequence_counter_$storyId" to maxOf(next, assigned.maxOfOrNull { it.sequence } ?: 0L),
            "message_sequence_schema_$storyId" to 1,
            // Keep the legacy reader coherent until all UI and recovery call sites
            // have moved to the archive APIs. This is removed by the final cutover.
            "messages_$storyId" to encrypt(legacyArray.toString()),
            "memory_update_generation_$storyId" to generation,
            "memory_update_pending_$storyId" to true,
            "orchestrator_recovery_cursor_$storyId" to 0L,
            "opening_suppressed_$storyId" to true,
            "story_memory_$storyId" to encrypt(storyMemory.toJson()),
            "segmented_memory_$storyId" to encrypt(reconciledSegmentedMemory.toJson()),
            "narrative_memory_$storyId" to encrypt(narrativeMemory.toJson()),
            "personality_memory_$storyId" to encrypt(personalityMemory.toJson())
        )
        val persisted = messageArchive.replace(
            storyId = storyId,
            messages = assigned,
            extraValues = metadata,
            removeLegacyKeyAfterCommit = false
        )
        HistoryMutationResult(assigned, persisted)
    }

    /** Read the encrypted, per-story activity history. */
    fun readActivityLog(storyId: String): List<ActivityLogEntry> = synchronized(memoryUpdateLock) {
        val encoded = preferences.getString("activity_log_$storyId", null) ?: return@synchronized emptyList()
        val array = JSONArray(decrypt(encoded))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val event = item.optString("event").trim()
            check(event.isNotBlank()) { "El registro de actividad contiene un evento vacío." }
            ActivityLogEntry(
                timestamp = item.optLong("timestamp", 0L),
                event = event,
                details = item.optString("details", "")
            )
        }
    }

    /** Append an event without replacing earlier diagnostics; newest 120 entries are retained. */
    fun appendActivityEvent(storyId: String, entry: ActivityLogEntry): List<ActivityLogEntry> =
        synchronized(memoryUpdateLock) {
            ensureStoryNotDeletedLocked(storyId)
            val existing = readActivityLog(storyId)
            val updated = ActivityLogLedger.append(existing, entry)
            val array = JSONArray()
            updated.forEach { item ->
                array.put(JSONObject()
                    .put("timestamp", item.timestamp)
                    .put("event", item.event)
                    .put("details", item.details))
            }
            val encoded = encrypt(array.toString())
            ActivityLogLedger.requireDurableCommit {
                preferences.edit()
                    .putString("activity_log_$storyId", encoded)
                    .commit()
            }
            updated
        }

    internal fun readDiagnosticReport(storyId: String): DiagnosticReportRead = synchronized(memoryUpdateLock) {
        DiagnosticReportCodec.read(
            preferences.getString("diagnostic_report_$storyId", null),
            ::decrypt
        )
    }

    /**
     * Diagnostic reports are auxiliary: unreadable existing data is preserved, while
     * report write failures must never be allowed to invalidate the chat history.
     */
    fun writeDiagnosticReport(storyId: String, report: String) = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        val existing = DiagnosticReportCodec.read(
            preferences.getString("diagnostic_report_$storyId", null),
            ::decrypt
        )
        check(DiagnosticReportCodec.mayReplace(existing)) {
            "El informe diagnóstico anterior no se puede descifrar; se conserva sin modificar."
        }
        if (report.isBlank()) {
            if (existing is DiagnosticReportRead.Available) {
                preferences.edit().remove("diagnostic_report_$storyId").apply()
            }
        } else {
            preferences.edit().putString("diagnostic_report_$storyId", encrypt(report)).apply()
        }
    }
    private fun requireStoredArray(json: JSONObject, key: String): JSONArray? {
        if (!json.has(key)) return null
        return json.optJSONArray(key)
            ?: throw IllegalStateException("El campo $key de la memoria no es una lista válida.")
    }

    private fun parsePersistedStoryMemory(raw: String): StoryMemory {
        val json = JSONObject(raw)
        val fields = listOf(
            "summary", "protagonist_background", "characters", "relationships",
            "facts", "locations", "open_threads", "protagonist_background_unknowns",
            "protagonist_background_hypotheses"
        )
        check(fields.any(json::has)) { "La memoria principal no contiene campos reconocibles." }
        listOf("summary", "protagonist_background").forEach { key ->
            if (json.has(key)) {
                val value = json.opt(key)
                check(value is String) { "El campo $key de la memoria no es texto válido." }
                val maxLength = if (key == "summary") 1500 else 1200
                check(value.length <= maxLength) {
                    "El campo $key supera el límite de lectura y no se truncará silenciosamente."
                }
            }
        }
        val parsed = StoryMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria principal de la historia no tiene un formato válido.")
        val parsedLists = mapOf(
            "characters" to parsed.characters,
            "relationships" to parsed.relationships,
            "facts" to parsed.facts,
            "locations" to parsed.locations,
            "open_threads" to parsed.openThreads,
            "protagonist_background_unknowns" to parsed.protagonistBackgroundUnknowns,
            "protagonist_background_hypotheses" to parsed.protagonistBackgroundHypotheses
        )
        parsedLists.forEach { (key, values) ->
            val array = requireStoredArray(json, key) ?: return@forEach
            check(array.length() <= 15) {
                "La lista $key supera el límite persistido y no se truncará silenciosamente."
            }
            check((0 until array.length()).all {
                val value = array.opt(it)
                value is String && value.isNotBlank() && value.length <= 220
            }) {
                "La lista $key contiene datos vacíos, demasiado largos o con formato incorrecto."
            }
            check(values.size == array.length()) {
                "La lista $key contiene elementos que no se pudieron recuperar."
            }
        }
        return parsed
    }

    private fun parsePersistedSegmentedMemory(raw: String): SegmentedStoryMemory {
        val json = JSONObject(raw)
        val array = requireStoredArray(json, "blocks")
            ?: requireStoredArray(json, "memory_blocks")
            ?: throw IllegalStateException("La memoria segmentada no contiene su lista de bloques.")
        check(array.length() <= 500) {
            "La memoria segmentada supera el límite admitido y no se truncará durante la lectura."
        }
        check((0 until array.length()).all { index ->
            val item = array.optJSONObject(index) ?: return@all false
            val tags = requireStoredArray(item, "tags")
            val knownBy = requireStoredArray(item, "known_by")
            item.opt("title") is String && item.opt("content") is String &&
                item.optString("title").isNotBlank() && item.optString("content").isNotBlank() &&
                listOfNotNull(tags, knownBy).all { values ->
                    values.length() <= 24 &&
                        (0 until values.length()).all {
                            val value = values.opt(it)
                            value is String && value.isNotBlank()
                        } &&
                        (0 until values.length()).map { values.optString(it) }.distinct().size == values.length()
                } &&
                item.optString("category", "world").length <= 32 &&
                item.optString("owner").length <= 100 &&
                item.optString("title").length <= 160 &&
                item.optString("content").length <= 30000 &&
                item.optString("confidence", "confirmed").length <= 24
        }) {
            "La memoria segmentada contiene bloques o metadatos incompletos."
        }
        val parsed = SegmentedStoryMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria segmentada de la historia no tiene un formato válido.")
        check(parsed.blocks.size == array.length()) {
            "La memoria segmentada contiene bloques que no se pudieron recuperar íntegramente."
        }
        return parsed
    }

    private fun parsePersistedNarrativeMemory(raw: String): NarrativeMemory {
        val json = JSONObject(raw)
        val array = requireStoredArray(json, "characters")
            ?: throw IllegalStateException("La memoria narrativa no contiene su lista de personajes.")
        check(array.length() <= 24) {
            "La memoria narrativa supera el límite persistido y no se truncarán identidades."
        }
        check((0 until array.length()).all { index ->
            val item = array.optJSONObject(index) ?: return@all false
            val aliases = requireStoredArray(item, "aliases")
            val optionalStringsValid = listOf("relationship", "confidence", "evidence").all { key ->
                !item.has(key) || item.opt(key) is String
            }
            item.opt("name") is String && item.optString("name").isNotBlank() &&
                item.optString("name").length <= 50 &&
                item.optString("relationship").length <= 50 &&
                item.optString("confidence", "confirmed").length <= 20 &&
                item.optString("evidence").length <= 160 &&
                optionalStringsValid &&
                (aliases == null || (
                    aliases.length() <= 8 &&
                        (0 until aliases.length()).all {
                            val value = aliases.opt(it)
                            value is String && value.isNotBlank()
                        } &&
                        (0 until aliases.length()).map { aliases.optString(it) }.distinct().size == aliases.length()
                ))
        }) {
            "La memoria narrativa contiene identidades o alias incompletos."
        }
        val parsed = NarrativeMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria narrativa de la historia no tiene un formato válido.")
        check(parsed.characters.size == array.length()) {
            "La memoria narrativa contiene identidades que no se pudieron recuperar."
        }
        return parsed
    }

    private fun parsePersistedPersonalityMemory(raw: String): CharacterPersonalityMemory {
        val json = JSONObject(raw)
        val directives = requireStoredArray(json, "directives")
        val evolutions = requireStoredArray(json, "evolution")
        check(directives != null || evolutions != null) {
            "La memoria de personalidad no contiene listas reconocibles."
        }
        check((directives?.length() ?: 0) <= 24 && (evolutions?.length() ?: 0) <= 32) {
            "La memoria de personalidad supera los límites persistidos y no se truncará silenciosamente."
        }
        check((0 until (directives?.length() ?: 0)).all { index ->
            val item = directives!!.optJSONObject(index) ?: return@all false
            listOf("target", "instruction").all { item.opt(it) is String } &&
                item.optString("target").isNotBlank() && item.optString("target").length <= 50 &&
                item.optString("instruction").isNotBlank() && item.optString("instruction").length <= 500
        }) { "La memoria de personalidad contiene directivas incompletas." }
        check((0 until (evolutions?.length() ?: 0)).all { index ->
            val item = evolutions!!.optJSONObject(index) ?: return@all false
            listOf("target", "change", "evidence").all { item.opt(it) is String } &&
                item.optString("target").isNotBlank() && item.optString("target").length <= 50 &&
                item.optString("change").isNotBlank() && item.optString("change").length <= 240 &&
                item.optString("evidence").isNotBlank() && item.optString("evidence").length <= 360 &&
                item.optString("status", "proposed") in setOf("proposed", "active", "rejected")
        }) { "La memoria de personalidad contiene evoluciones incompletas." }
        val parsed = CharacterPersonalityMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria de personalidad de la historia no tiene un formato válido.")
        check(parsed.directives.size == (directives?.length() ?: 0) &&
            parsed.evolution.size == (evolutions?.length() ?: 0)) {
            "La memoria de personalidad contiene elementos que no se pudieron recuperar."
        }
        return parsed
    }

    fun readStoryMemory(storyId: String): StoryMemory {
        val encoded = preferences.getString("story_memory_$storyId", null) ?: return StoryMemory()
        return parsePersistedStoryMemory(decrypt(encoded))
    }

    /**
     * Read all Narrator-facing knowledge under the same lock used by Orchestrator
     * commits, preventing a mixed old/new snapshot between memory documents.
     */
    fun readStoryKnowledgeSnapshot(story: Story): StoryKnowledgeSnapshot =
        synchronized(memoryUpdateLock) {
            val storyMemory = readStoryMemory(story.id).let { memory ->
                if (memory.protagonistBackground.isBlank() && story.characterBackground.isNotBlank()) {
                    memory.copy(protagonistBackground = story.characterBackground.take(1200))
                } else memory
            }
            StoryKnowledgeSnapshot(
                storyMemory = storyMemory,
                segmentedMemory = readSegmentedStoryMemory(story.id).mergeLegacy(storyMemory, story),
                narrativeMemory = readNarrativeMemory(story.id),
                personalityMemory = readPersonalityMemory(story.id)
            )
        }

    fun writeStoryMemory(storyId: String, memory: StoryMemory) = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        preferences.edit().putString("story_memory_$storyId", encrypt(memory.toJson())).apply()
    }

    fun readSegmentedStoryMemory(storyId: String): SegmentedStoryMemory {
        val encoded = preferences.getString("segmented_memory_$storyId", null)
            ?: return SegmentedStoryMemory()
        return parsePersistedSegmentedMemory(decrypt(encoded))
    }

    fun writeSegmentedStoryMemory(storyId: String, memory: SegmentedStoryMemory) =
        synchronized(memoryUpdateLock) {
            ensureStoryNotDeletedLocked(storyId)
            preferences.edit()
                .putString("segmented_memory_$storyId", encrypt(memory.toJson()))
                .apply()
        }

    fun readNarrativeMemory(storyId: String): NarrativeMemory {
        val encoded = preferences.getString("narrative_memory_$storyId", null) ?: return NarrativeMemory()
        return parsePersistedNarrativeMemory(decrypt(encoded))
    }

    fun writeNarrativeMemory(storyId: String, memory: NarrativeMemory) = synchronized(memoryUpdateLock) {
        ensureStoryNotDeletedLocked(storyId)
        preferences.edit().putString("narrative_memory_$storyId", encrypt(memory.toJson())).apply()
    }

    fun readPersonalityMemory(storyId: String): CharacterPersonalityMemory {
        val encoded = preferences.getString("personality_memory_$storyId", null) ?: return CharacterPersonalityMemory()
        return parsePersistedPersonalityMemory(decrypt(encoded))
    }

    fun writePersonalityMemory(storyId: String, memory: CharacterPersonalityMemory) =
        synchronized(memoryUpdateLock) {
            ensureStoryNotDeletedLocked(storyId)
            preferences.edit().putString("personality_memory_$storyId", encrypt(memory.toJson())).apply()
        }

    companion object {
        /** Shared by all VaultStore instances to serialize generation checks and commits. */
        private val memoryUpdateLock = Any()
    }

    private fun encrypt(value: String): String {
        encryptOverride?.let { return it(value) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String =
        decryptOverride?.invoke(encoded) ?: decryptWithKey(encoded, getOrCreateKey())

    internal fun decryptWithKey(encoded: String, key: SecretKey): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 12) { "Datos cifrados incompletos." }
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }

    private fun getExistingKey(): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
