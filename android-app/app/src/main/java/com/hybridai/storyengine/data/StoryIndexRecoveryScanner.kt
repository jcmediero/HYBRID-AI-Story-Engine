package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

internal enum class StoryIndexRecordStatus {
    VALID,
    NEEDS_ID_MIGRATION,
    INVALID,
    DUPLICATE_ID
}

/**
 * A non-mutating inspection result for one element of a decrypted story index.
 *
 * serializedJson is a normalized re-serialization of the parsed JSON value, populated only for
 * quarantined records. It is not byte-for-byte source recovery: parsing has already discarded
 * original whitespace and may normalize representation. Valid records use the decoded Story.
 * Callers must not log serializedJson or persist it as a repair automatically.
 */
internal data class StoryIndexRecoveryRecord(
    val index: Int,
    val status: StoryIndexRecordStatus,
    val serializedJson: String? = null,
    val story: Story? = null,
    val issue: String? = null
)

internal data class StoryIndexRecoveryReport(
    val records: List<StoryIndexRecoveryRecord>
) {
    val validStories: List<Story>
        get() = records.mapNotNull { it.story }

    val validCount: Int
        get() = records.count { it.status == StoryIndexRecordStatus.VALID }

    val needsIdMigrationCount: Int
        get() = records.count { it.status == StoryIndexRecordStatus.NEEDS_ID_MIGRATION }

    val invalidCount: Int
        get() = records.count {
            it.status == StoryIndexRecordStatus.INVALID ||
                it.status == StoryIndexRecordStatus.DUPLICATE_ID
        }
}

/**
 * Scans records only after the encrypted index has been successfully authenticated and
 * decrypted. It never writes to VaultStore, changes IDs, drops records, or repairs data.
 *
 * A whole-index AES-GCM authentication/decryption failure must be handled before this
 * scanner is called; this class cannot recover plaintext from an unauthenticated blob.
 */
internal object StoryIndexRecoveryScanner {
    fun scan(array: JSONArray): StoryIndexRecoveryReport {
        val rawValues = (0 until array.length()).map { index ->
            val value = array.get(index)
            val objectValue = value as? JSONObject
            val id = objectValue
                ?.takeIf { it.has("id") && !it.isNull("id") }
                ?.get("id")
                ?.let { it as? String }
                ?.takeIf { it.isNotBlank() }
            RawRecord(index, value, objectValue, id)
        }

        val duplicateIds = rawValues
            .mapNotNull { record -> record.id?.let { it to record.index } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size > 1 }
            .keys

        val records = rawValues.map { raw ->
            when {
                raw.objectValue == null -> StoryIndexRecoveryRecord(
                    index = raw.index,
                    status = StoryIndexRecordStatus.INVALID,
                    serializedJson = serializeJsonValue(raw.value),
                    issue = "La entrada no es un objeto JSON."
                )

                raw.id != null && raw.id in duplicateIds -> StoryIndexRecoveryRecord(
                    index = raw.index,
                    status = StoryIndexRecordStatus.DUPLICATE_ID,
                    serializedJson = serializeJsonValue(raw.value),
                    issue = "El identificador de historia está duplicado; no se elige ningún registro."
                )

                else -> decodeRecord(raw)
            }
        }

        return StoryIndexRecoveryReport(records)
    }

    private fun decodeRecord(raw: RawRecord): StoryIndexRecoveryRecord {
        return try {
            val decoded = PersistedStoryDecoder.decode(
                JSONArray().put(raw.objectValue),
                generateMissingIds = false
            )
            if (decoded.requiresIdMigration) {
                StoryIndexRecoveryRecord(
                    index = raw.index,
                    status = StoryIndexRecordStatus.NEEDS_ID_MIGRATION,
                    serializedJson = serializeJsonValue(raw.value),
                    issue = "El registro necesita un identificador estable antes de poder recuperarse."
                )
            } else {
                StoryIndexRecoveryRecord(
                    index = raw.index,
                    status = StoryIndexRecordStatus.VALID,
                    story = decoded.stories.single()
                )
            }
        } catch (exception: Exception) {
            StoryIndexRecoveryRecord(
                index = raw.index,
                status = StoryIndexRecordStatus.INVALID,
                serializedJson = serializeJsonValue(raw.value),
                // Exception messages from platform JSON parsers can embed user-controlled
                // values. Keep the report safe to display without leaking story content.
                issue = "El registro no supera la validación estricta."
            )
        }
    }

    /**
     * Serialize a single parsed JSON value as JSON. Kotlin String.toString() would
     * return unquoted text, which is not valid JSON for primitive string entries.
     */
    private fun serializeJsonValue(value: Any?): String {
        val wrapped = JSONArray().put(value).toString()
        return wrapped.substring(1, wrapped.length - 1)
    }

    private data class RawRecord(
        val index: Int,
        val value: Any?,
        val objectValue: JSONObject?,
        val id: String?
    )
}
