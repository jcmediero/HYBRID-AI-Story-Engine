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
 * Findings are orthogonal: a record can have an identity problem and a schema problem
 * at the same time. [StoryIndexRecordStatus] remains a compact primary classification
 * for existing callers; export/recovery decisions must inspect [StoryIndexRecoveryRecord.findings].
 */
internal enum class StoryIndexRecordFinding {
    MISSING_OR_BLANK_ID,
    DUPLICATE_ID,
    INVALID_SCHEMA,
    NON_OBJECT_VALUE,
    UNREPRESENTABLE_VALUE
}

/**
 * A non-mutating inspection result for one element of a decrypted story index.
 *
 * parsedJson is a normalized serialization of the parsed JSON value for every record.
 * It preserves unknown fields that survive Android JSON parsing, but is not byte-exact
 * and may not preserve duplicate object keys or original whitespace.
 *
 * serializedJson remains populated only for quarantined records for compatibility with
 * existing inspection callers. Callers must never log either serialized representation.
 */
internal data class StoryIndexRecoveryRecord(
    val index: Int,
    val status: StoryIndexRecordStatus,
    val serializedJson: String? = null,
    val story: Story? = null,
    val issue: String? = null,
    val findings: Set<StoryIndexRecordFinding> = emptySet(),
    val parsedJson: String? = null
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

    /** Counts schema-invalid records only; duplicate identity is counted separately. */
    val invalidCount: Int
        get() = records.count { it.status == StoryIndexRecordStatus.INVALID }

    /** Counts every record with a schema/value problem, including duplicate-ID records. */
    val schemaInvalidCount: Int
        get() = records.count {
            StoryIndexRecordFinding.INVALID_SCHEMA in it.findings ||
                StoryIndexRecordFinding.NON_OBJECT_VALUE in it.findings ||
                StoryIndexRecordFinding.UNREPRESENTABLE_VALUE in it.findings
        }

    val duplicateIdCount: Int
        get() = records.count { it.status == StoryIndexRecordStatus.DUPLICATE_ID }
}

/**
 * Scans records only after the encrypted index has been successfully authenticated and
 * decrypted. It never writes to VaultStore, changes IDs, drops records, or repairs data.
 *
 * A whole-index AES-GCM authentication/decryption failure must be handled before this
 * scanner is called; this class cannot recover plaintext from an unauthenticated blob.
 */
internal object StoryIndexRecoveryScanner {
    fun scan(array: JSONArray): StoryIndexRecoveryReport =
        scan(array, ::serializeJsonValue)

    /** Test seam for exercising values the platform serializer cannot represent. */
    internal fun scan(
        array: JSONArray,
        serializeValue: (Any?) -> String?
    ): StoryIndexRecoveryReport {
        val rawValues = (0 until array.length()).map { index ->
            val value = array.get(index)
            val objectValue = value as? JSONObject
            val idValue = objectValue
                ?.takeIf { it.has("id") && !it.isNull("id") }
                ?.get("id")
            val id = idValue as? String
            val hasMissingOrBlankId = objectValue != null && when {
                !objectValue.has("id") || objectValue.isNull("id") -> true
                idValue is String -> idValue.isBlank()
                else -> false
            }
            RawRecord(index, value, objectValue, id?.takeIf { it.isNotBlank() }, hasMissingOrBlankId)
        }

        val duplicateIds = rawValues
            .mapNotNull { record -> record.id?.let { it to record.index } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size > 1 }
            .keys

        val records = rawValues.map { raw ->
            inspectRecord(raw, raw.id != null && raw.id in duplicateIds, serializeValue)
        }

        return StoryIndexRecoveryReport(records)
    }

    private fun inspectRecord(
        raw: RawRecord,
        hasDuplicateId: Boolean,
        serializeValue: (Any?) -> String?
    ): StoryIndexRecoveryRecord {
        val parsedJson = try {
            serializeValue(raw.value)
        } catch (_: Exception) {
            null
        }
        val findings = linkedSetOf<StoryIndexRecordFinding>()

        if (raw.objectValue == null) {
            findings += StoryIndexRecordFinding.NON_OBJECT_VALUE
        }
        if (raw.hasMissingOrBlankId) {
            findings += StoryIndexRecordFinding.MISSING_OR_BLANK_ID
        }
        if (hasDuplicateId) {
            findings += StoryIndexRecordFinding.DUPLICATE_ID
        }

        if (parsedJson == null) {
            findings += StoryIndexRecordFinding.UNREPRESENTABLE_VALUE
            return StoryIndexRecoveryRecord(
                index = raw.index,
                status = if (hasDuplicateId) {
                    StoryIndexRecordStatus.DUPLICATE_ID
                } else {
                    StoryIndexRecordStatus.INVALID
                },
                issue = "El contenido del registro no se puede serializar de forma segura.",
                findings = findings,
                parsedJson = null
            )
        }

        if (raw.objectValue == null) {
            return StoryIndexRecoveryRecord(
                index = raw.index,
                status = StoryIndexRecordStatus.INVALID,
                serializedJson = parsedJson,
                issue = "La entrada no es un objeto JSON.",
                findings = findings,
                parsedJson = parsedJson
            )
        }

        return try {
            val decoded = PersistedStoryDecoder.decode(
                JSONArray().put(raw.objectValue),
                generateMissingIds = false
            )
            val status = when {
                hasDuplicateId -> StoryIndexRecordStatus.DUPLICATE_ID
                decoded.requiresIdMigration -> StoryIndexRecordStatus.NEEDS_ID_MIGRATION
                else -> StoryIndexRecordStatus.VALID
            }
            StoryIndexRecoveryRecord(
                index = raw.index,
                status = status,
                serializedJson = if (status == StoryIndexRecordStatus.VALID) null else parsedJson,
                // Ambiguous IDs must never be exposed as usable stories.
                story = decoded.stories.single().takeIf { status == StoryIndexRecordStatus.VALID },
                issue = when (status) {
                    StoryIndexRecordStatus.VALID -> null
                    StoryIndexRecordStatus.NEEDS_ID_MIGRATION ->
                        "El registro necesita un identificador estable antes de poder recuperarse."
                    StoryIndexRecordStatus.DUPLICATE_ID ->
                        "El identificador de historia está duplicado; no se elige ningún registro."
                    StoryIndexRecordStatus.INVALID -> "El registro no supera la validación estricta."
                },
                findings = findings,
                parsedJson = parsedJson
            )
        } catch (exception: Exception) {
            findings += StoryIndexRecordFinding.INVALID_SCHEMA
            val status = if (hasDuplicateId) {
                StoryIndexRecordStatus.DUPLICATE_ID
            } else {
                StoryIndexRecordStatus.INVALID
            }
            StoryIndexRecoveryRecord(
                index = raw.index,
                status = status,
                serializedJson = parsedJson,
                issue = "El registro no supera la validación estricta.",
                findings = findings,
                parsedJson = parsedJson
            )
        }
    }

    /**
     * Serialize a single parsed JSON value as JSON. Kotlin String.toString() would
     * return unquoted text, which is not valid JSON for primitive string entries.
     */
    private fun serializeJsonValue(value: Any?): String? {
        val wrapped = JSONArray().put(value).toString() ?: return null
        if (wrapped.length < 2 || wrapped.first() != '[' || wrapped.last() != ']') return null
        return wrapped.substring(1, wrapped.length - 1)
    }

    private data class RawRecord(
        val index: Int,
        val value: Any?,
        val objectValue: JSONObject?,
        val id: String?,
        val hasMissingOrBlankId: Boolean
    )
}
