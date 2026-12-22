package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Durable file-backed key/value storage for encrypted archive chunks.
 *
 * A transaction is first written to a single journal file and fsynced. Individual
 * key files are then replaced/deleted idempotently. The journal is removed only
 * after every operation has been applied. If the process dies midway, the next
 * read or write replays the journal before exposing any value.
 *
 * Values passed here are already encrypted by VaultStore where confidentiality is
 * required. Numeric sequence metadata remains typed and is stored in app-private
 * internal storage, never external/shared storage.
 */
internal class FileMessageArchiveStorage(
    private val directory: File
) : MessageArchiveStorage {
    private val journalFile = File(directory, "transaction.json")
    // Multiple VaultStore instances can point at the same app-private directory.
    // Share one process-wide lock per canonical directory so they cannot race on
    // transaction.json or the deterministic per-key temporary filenames.
    private val lock = synchronized(directoryLocks) {
        directoryLocks.getOrPut(directory.absoluteFile.normalize().path) { Any() }
    }

    override fun getString(key: String): String? = synchronized(lock) {
        recoverPendingTransaction()
        val file = valueFile(key)
        if (!file.isFile) return@synchronized null
        val record = JSONObject(file.readText(StandardCharsets.UTF_8))
        check(record.getString("key") == key) { "Archive key hash collision or corrupt record." }
        check(record.getString("type") == "string") { "Archive value is not a string: $key" }
        record.getString("value")
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        readTypedValue(key, "long")?.let { (it as Number).toLong() } ?: defaultValue

    override fun getInt(key: String, defaultValue: Int): Int =
        readTypedValue(key, "int")?.let { (it as Number).toInt() } ?: defaultValue

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        readTypedValue(key, "boolean") as? Boolean ?: defaultValue

    private fun readTypedValue(key: String, expectedType: String): Any? = synchronized(lock) {
        recoverPendingTransaction()
        val file = valueFile(key)
        if (!file.isFile) return@synchronized null
        val record = JSONObject(file.readText(StandardCharsets.UTF_8))
        check(record.getString("key") == key) { "Archive key hash collision or corrupt record." }
        val actualType = record.getString("type")
        check(actualType == expectedType) { "Archive value type mismatch for key '$key'." }
        record.get("value")
    }

    override fun keysWithPrefix(prefix: String): Set<String> = synchronized(lock) {
        recoverPendingTransaction()
        directory.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(".entry") }
            ?.mapNotNull { file ->
                runCatching { JSONObject(file.readText(StandardCharsets.UTF_8)).getString("key") }.getOrNull()
            }
            ?.filter { it.startsWith(prefix) }
            ?.toCollection(linkedSetOf())
            ?: emptySet()
    }

    override fun commit(updates: Map<String, Any>, removals: Set<String>): Boolean = synchronized(lock) {
        recoverPendingTransaction()
        require((updates.keys intersect removals).isEmpty()) {
            "A storage transaction cannot update and remove the same key."
        }
        if (updates.isEmpty() && removals.isEmpty()) return@synchronized true
        if (!directory.exists() && !directory.mkdirs()) return@synchronized false

        val journal = JSONObject()
        val updateArray = JSONArray()
        updates.forEach { (key, value) ->
            val typed = when (value) {
                is String -> "string"
                is Long -> "long"
                is Int -> "int"
                is Boolean -> "boolean"
                else -> throw IllegalArgumentException(
                    "Unsupported archive metadata type for key '$key': ${value::class.java.simpleName}"
                )
            }
            updateArray.put(JSONObject()
                .put("key", key)
                .put("type", typed)
                .put("value", value))
        }
        val removeArray = JSONArray()
        removals.forEach(removeArray::put)
        journal.put("schema", 1).put("updates", updateArray).put("removals", removeArray)

        // Once the journal is fsynced it is the durable commit point. If applying
        // entries is interrupted, readers replay it before exposing any value.
        try {
            writeAtomically(journalFile, journal.toString())
        } catch (_: Exception) {
            return@synchronized false
        }
        // Keep the durable journal whenever applying any entry fails. A later
        // read/write must retry recovery before exposing archive values.
        runCatching { applyJournal(journal) }
            .onSuccess {
                check(!journalFile.exists() || journalFile.delete()) {
                    "Could not clear the committed archive transaction journal."
                }
            }
        true
    }

    private fun recoverPendingTransaction() {
        if (!journalFile.isFile) return
        val journal = JSONObject(journalFile.readText(StandardCharsets.UTF_8))
        check(journal.optInt("schema") == 1) { "Unsupported archive transaction journal." }
        applyJournal(journal)
        check(!journalFile.exists() || journalFile.delete()) {
            "Could not clear the recovered archive transaction journal."
        }
    }

    private fun applyJournal(journal: JSONObject) {
        val updates = journal.getJSONArray("updates")
        for (index in 0 until updates.length()) {
            val item = updates.getJSONObject(index)
            val key = item.getString("key")
            val record = JSONObject()
                .put("key", key)
                .put("type", item.getString("type"))
                .put("value", item.get("value"))
            writeAtomically(valueFile(key), record.toString())
        }
        val removals = journal.getJSONArray("removals")
        for (index in 0 until removals.length()) {
            val file = valueFile(removals.getString(index))
            if (file.exists() && !file.delete()) {
                throw IllegalStateException("Could not remove archive key file.")
            }
        }
    }

    private fun valueFile(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$digest.entry")
    }

    private fun writeAtomically(target: File, content: String) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create archive directory.")
        }
        val temporary = File(directory, "${target.name}.tmp")
        FileOutputStream(temporary).use { output ->
            output.write(content.toByteArray(StandardCharsets.UTF_8))
            output.fd.sync()
        }
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
    }

    private companion object {
        val directoryLocks = mutableMapOf<String, Any>()
    }
}
