package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Builds the portable, plaintext inspection export from an immutable scanner report.
 *
 * This codec has no VaultStore or Android document-provider dependency. It never writes,
 * migrates, repairs, or changes the encrypted source index.
 */
internal object StoryIndexRecoveryExportCodec {
    const val FORMAT = "hybrid-ai-story-index-recovery"
    const val FORMAT_VERSION = 1

    fun encode(report: StoryIndexRecoveryReport, createdAt: String): String {
        requireValidTimestamp(createdAt)
        validateReport(report)

        val recordsJson = JSONArray()
        report.records.forEach { record ->
            val recordJson = JSONObject()
                .put("sourceIndex", record.index)
                .put("status", record.status.name)
                .put(
                    "findings",
                    JSONArray().apply {
                        record.findings.sortedBy { it.ordinal }.forEach { put(it.name) }
                    }
                )
                .put(
                    "record",
                    if (StoryIndexRecordFinding.UNREPRESENTABLE_VALUE in record.findings) {
                        JSONObject.NULL
                    } else {
                        parseSingleJsonValue(record.parsedJson!!)
                    }
                )

            if (StoryIndexRecordFinding.UNREPRESENTABLE_VALUE in record.findings) {
                recordJson.put("recordUnavailable", true)
            }
            record.issue?.takeIf { it.isNotBlank() }?.let {
                recordJson.put("issue", it)
            }
            recordsJson.put(recordJson)
        }

        val source = JSONObject()
            .put("kind", "encrypted-vault-story-index")
            .put("wasModified", false)
            .put("originalEncryptedValueIncluded", false)
            .put(
                "includedData",
                JSONArray()
                    .put("story-index-metadata")
                    .put("story-character-catalog")
            )
            .put(
                "excludedData",
                JSONArray()
                    .put("chat-messages")
                    .put("message-chunks")
                    .put("story-memory")
                    .put("segmented-memory")
                    .put("narrative-memory")
                    .put("personality-memory")
                    .put("activity-log")
                    .put("diagnostics")
            )

        val summary = JSONObject()
            .put("recordCount", report.records.size)
            .put("validCount", report.validCount)
            .put("needsIdMigrationCount", report.needsIdMigrationCount)
            .put("invalidCount", report.invalidCount)
            .put("duplicateIdCount", report.duplicateIdCount)
            .put("schemaInvalidCount", report.schemaInvalidCount)

        val root = JSONObject()
            .put("format", FORMAT)
            .put("formatVersion", FORMAT_VERSION)
            .put("exportKind", "recovery-inspection")
            .put("createdAt", createdAt)
            .put("source", source)
            .put("summary", summary)
            .put("records", recordsJson)
            .put(
                "sourceFidelity",
                JSONObject()
                    .put("byteExact", false)
                    .put("duplicateObjectKeysMayHaveBeenLost", true)
            )

        val encoded = root.toString()
        validateEncodedEnvelope(encoded, report)
        return encoded
    }

    private fun requireValidTimestamp(createdAt: String) {
        try {
            Instant.parse(createdAt)
        } catch (_: Exception) {
            throw IllegalArgumentException("La fecha de exportación no tiene formato UTC válido.")
        }
    }

    private fun validateReport(report: StoryIndexRecoveryReport) {
        val indices = report.records.map { it.index }
        require(indices.all { it >= 0 }) {
            "El informe contiene un índice de origen inválido."
        }
        require(indices == indices.sorted() && indices.distinct().size == indices.size) {
            "El informe contiene índices de origen desordenados o duplicados."
        }

        report.records.forEach { record ->
            val isUnrepresentable =
                StoryIndexRecordFinding.UNREPRESENTABLE_VALUE in record.findings
            if (isUnrepresentable) {
                require(
                    record.story == null &&
                        record.parsedJson == null &&
                        (
                            record.status == StoryIndexRecordStatus.INVALID ||
                                record.status == StoryIndexRecordStatus.DUPLICATE_ID
                            ) &&
                        (
                            record.status != StoryIndexRecordStatus.DUPLICATE_ID ||
                                StoryIndexRecordFinding.DUPLICATE_ID in record.findings
                            )
                ) {
                    "El informe contiene un marcador de contenido no representable incoherente."
                }
                return@forEach
            }

            val parsedJson = record.parsedJson
                ?: throw IllegalArgumentException("El informe contiene un registro sin contenido exportable.")
            val value = parseSingleJsonValue(parsedJson)
            val isObject = value is JSONObject

            when (record.status) {
                StoryIndexRecordStatus.VALID -> {
                    require(isObject && record.story != null && record.findings.isEmpty()) {
                        "El informe contiene un registro válido incoherente."
                    }
                }
                StoryIndexRecordStatus.NEEDS_ID_MIGRATION -> {
                    require(
                        isObject &&
                            record.story == null &&
                            StoryIndexRecordFinding.MISSING_OR_BLANK_ID in record.findings
                    ) {
                        "El informe contiene un registro pendiente de migración incoherente."
                    }
                }
                StoryIndexRecordStatus.DUPLICATE_ID -> {
                    require(
                        isObject &&
                            record.story == null &&
                            StoryIndexRecordFinding.DUPLICATE_ID in record.findings
                    ) {
                        "El informe contiene un registro duplicado incoherente."
                    }
                }
                StoryIndexRecordStatus.INVALID -> {
                    require(
                        record.story == null &&
                            (StoryIndexRecordFinding.INVALID_SCHEMA in record.findings ||
                                StoryIndexRecordFinding.NON_OBJECT_VALUE in record.findings ||
                                StoryIndexRecordFinding.UNREPRESENTABLE_VALUE in record.findings)
                    ) {
                        "El informe contiene un registro inválido incoherente."
                    }
                    require(isObject || StoryIndexRecordFinding.NON_OBJECT_VALUE in record.findings) {
                        "El informe contiene un valor no representable."
                    }
                }
            }
        }
    }

    private fun parseSingleJsonValue(json: String): Any {
        try {
            val wrapper = JSONArray("[$json]")
            require(wrapper.length() == 1) {
                "El informe contiene contenido JSON no representable."
            }
            return wrapper.get(0)
        } catch (_: Exception) {
            throw IllegalArgumentException("El informe contiene contenido JSON no representable.")
        }
    }

    private fun validateEncodedEnvelope(
        encoded: String,
        report: StoryIndexRecoveryReport
    ) {
        val root = try {
            JSONObject(encoded)
        } catch (_: Exception) {
            throw IllegalStateException("No se pudo validar el documento de exportación.")
        }
        val records = root.optJSONArray("records")
            ?: throw IllegalStateException("El documento de exportación no contiene registros.")
        val summary = root.optJSONObject("summary")
            ?: throw IllegalStateException("El documento de exportación no contiene resumen.")

        check(records.length() == report.records.size)
        check(summary.optInt("recordCount", -1) == report.records.size)
        check(summary.optInt("validCount", -1) == report.validCount)
        check(summary.optInt("needsIdMigrationCount", -1) == report.needsIdMigrationCount)
        check(summary.optInt("invalidCount", -1) == report.invalidCount)
        check(summary.optInt("duplicateIdCount", -1) == report.duplicateIdCount)
        check(summary.optInt("schemaInvalidCount", -1) == report.schemaInvalidCount)
    }
}
