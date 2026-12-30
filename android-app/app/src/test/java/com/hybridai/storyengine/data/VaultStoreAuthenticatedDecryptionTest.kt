package com.hybridai.storyengine.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultStoreAuthenticatedDecryptionTest {
    private lateinit var vaultStore: VaultStore
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        vaultStore = VaultStore(context)
    }

    @Test
    fun decryptsAuthenticatedAesGcmPayloadWithSuppliedKey() {
        val plaintext = """[{"id":"story-1","title":"Test"}]"""
        val encoded = encryptForTest(plaintext)

        assertEquals(plaintext, vaultStore.decryptWithKey(encoded, key))
    }

    @Test
    fun rejectsPayloadWhoseAuthenticationTagWasModified() {
        val packed = Base64.decode(encryptForTest("authenticated content"), Base64.NO_WRAP)
        packed[packed.lastIndex] = (packed.last().toInt() xor 0x01).toByte()
        val tampered = Base64.encodeToString(packed, Base64.NO_WRAP)

        assertThrows(Exception::class.java) {
            vaultStore.decryptWithKey(tampered, key)
        }
    }

    @Test
    fun rejectsPayloadTooShortToContainIvAndCiphertext() {
        val shortPayload = Base64.encodeToString(ByteArray(12), Base64.NO_WRAP)

        assertThrows(IllegalArgumentException::class.java) {
            vaultStore.decryptWithKey(shortPayload, key)
        }
    }

    @Test
    fun validatesHistoricalFileBackedSchemaTwoArchiveWithoutChangingSourceFiles() {
        val context = RuntimeEnvironment.getApplication() as Context
        val storyId = "recovery-test"
        val preferencesName = "archive-recovery-test"
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val fileDirectory = File(context.filesDir, "message_archive_chunks").apply { mkdirs() }
        val chunks = listOf(
            (1L..30L).map { sequence ->
                JSONObject()
                    .put("id", "message-$sequence")
                    .put("role", if (sequence == 1L) "user" else "assistant")
                    .put("text", "payload-$sequence")
                    .put("timestamp", sequence)
                    .put("sequence", sequence)
                    .put("privateReaders", if (sequence == 2L) JSONArray().put("Liana") else JSONObject.NULL)
            },
            listOf(
                JSONObject()
                    .put("id", "message-31")
                    .put("role", "assistant")
                    .put("text", "payload-31")
                    .put("timestamp", 31)
                    .put("sequence", 31)
                    .put("privateReaders", JSONArray())
            )
        )
        val chunkIds = listOf("chunk-a", "chunk-b")
        val manifest = JSONObject()
            .put("schema", 2)
            .put("archiveId", "archive-$storyId")
            .put("chunks", JSONArray().put(chunkIds[0]).put(chunkIds[1]))
            .put("messageCount", 31)
            .put("nextSequence", 31)
            .put("chunkFirstSequences", JSONArray().put(1).put(31))
            .put("chunkLastSequences", JSONArray().put(30).put(31))
        preferences.edit().clear()
            .putString("messages_manifest_$storyId", encryptForTest(manifest.toString()))
            .commit()

        val entryFiles = mutableListOf<File>()
        chunks.forEachIndexed { index, chunk ->
            val key = "messages_chunk_${storyId}_${chunkIds[index]}"
            val ciphertext = encryptForTest(JSONArray(chunk).toString())
            val entry = File(fileDirectory, entryFileName(key))
            entry.writeText(
                JSONObject().put("key", key).put("type", "string").put("value", ciphertext).toString(),
                StandardCharsets.UTF_8
            )
            entryFiles += entry
        }
        val originalBytes = entryFiles.map { it.readBytes() }
        val store = VaultStore(
            context,
            preferencesName,
            "unused-test-alias",
            decryptOverride = ::decryptForTest
        )

        val result = store.inspectMessageArchiveForRecovery(storyId)

        assertEquals(ReadOnlyArchiveRecoveryStatus.VALIDATED, result.status)
        assertEquals(2, result.chunkCount)
        assertEquals(31, result.declaredMessageCount)
        assertEquals(31, result.verifiedMessageCount)
        assertEquals(listOf("Liana"), result.messages?.get(1)?.privateReaders)
        assertEquals(emptyList<String>(), result.messages?.last()?.privateReaders)
        assertTrue(entryFiles.indices.all { index -> originalBytes[index].contentEquals(entryFiles[index].readBytes()) })
        assertFalse(File(fileDirectory, "transaction.json").exists())
        entryFiles.forEach { it.delete() }
        preferences.edit().clear().commit()
    }

    @Test
    fun diagnosticReportIncludesAuthenticatedRecoveryResult() {
        val context = RuntimeEnvironment.getApplication() as Context
        val storyId = "diagnostic-report-test"
        val preferencesName = "archive-diagnostic-report-test"
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val fileDirectory = File(context.filesDir, "message_archive_chunks").apply { mkdirs() }
        val manifest = JSONObject()
            .put("schema", 2)
            .put("archiveId", "archive-$storyId")
            .put("chunks", JSONArray().put("chunk-a"))
            .put("messageCount", 1)
            .put("nextSequence", 1)
        val chunkKey = "messages_chunk_${storyId}_chunk-a"
        val ciphertext = encryptForTest(
            """[{"id":"message-1","role":"assistant","text":"private payload","timestamp":1,"sequence":1}]"""
        )
        val entry = File(fileDirectory, entryFileName(chunkKey))
        preferences.edit().clear()
            .putString("messages_manifest_$storyId", encryptForTest(manifest.toString()))
            .commit()
        entry.writeText(
            JSONObject().put("key", chunkKey).put("type", "string").put("value", ciphertext).toString(),
            StandardCharsets.UTF_8
        )
        val store = VaultStore(
            context,
            preferencesName,
            "unused-test-alias",
            decryptOverride = ::decryptForTest
        )

        try {
            val report = store.inspectMessageArchiveForDiagnostics(storyId).toSafeReport(storyId)

            assertTrue(report.contains("Validación autenticada de contenido (solo lectura): VALIDATED"))
            assertTrue(report.contains("Mensajes descifrados y validados: 1"))
            assertTrue(report.contains("Bloques validados: 1"))
            assertTrue(report.contains("Incidencia estructural (inspección de SharedPreferences):"))
            assertTrue(report.contains("Compatibilidad del lector normal: NO COMPATIBLE CON BLOQUES SOLO EN ARCHIVOS PRIVADOS"))
            assertTrue(report.contains("Almacenamiento configurado para el lector normal: SharedPreferences"))
            assertFalse(report.contains("private payload"))
        } finally {
            entry.delete()
            preferences.edit().clear().commit()
        }
    }

    @Test
    fun normalReaderDoesNotSilentlyTreatPrivateFileBackedArchiveAsEmpty() {
        val context = RuntimeEnvironment.getApplication() as Context
        val storyId = "normal-reader-file-backed-test"
        val preferencesName = "normal-reader-file-backed-test"
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val fileDirectory = File(context.filesDir, "message_archive_chunks").apply { mkdirs() }
        val manifestText = """{"schema":2,"archiveId":"archive-$storyId","chunks":["chunk-a"],"messageCount":1,"nextSequence":1}"""
        val chunkKey = "messages_chunk_${storyId}_chunk-a"
        val ciphertext = encryptForTest(
            """[{"id":"message-1","role":"assistant","text":"private file payload","timestamp":1,"sequence":1}]"""
        )
        val entry = File(fileDirectory, entryFileName(chunkKey))
        preferences.edit().clear()
            .putString("messages_manifest_$storyId", encryptForTest(manifestText))
            .commit()
        entry.writeText(
            JSONObject().put("key", chunkKey).put("type", "string").put("value", ciphertext).toString(),
            StandardCharsets.UTF_8
        )
        val originalEntry = entry.readBytes()
        val originalManifest = preferences.getString("messages_manifest_$storyId", null)
        val store = VaultStore(
            context,
            preferencesName,
            "unused-test-alias",
            decryptOverride = ::decryptForTest
        )

        try {
            val recovery = store.inspectMessageArchiveForRecovery(storyId)
            assertEquals(ReadOnlyArchiveRecoveryStatus.VALIDATED, recovery.status)
            assertEquals(1, recovery.verifiedMessageCount)

            val readFailure = runCatching { store.readLatestMessagePage(storyId, 10) }.exceptionOrNull()
            assertTrue(readFailure != null)
            assertTrue(readFailure?.message.orEmpty().contains("schema", ignoreCase = true))
            assertTrue(entry.readBytes().contentEquals(originalEntry))
            assertEquals(originalManifest, preferences.getString("messages_manifest_$storyId", null))
            assertTrue(preferences.getString("messages_chunk_${storyId}_chunk-a", null) == null)
        } finally {
            entry.delete()
            preferences.edit().clear().commit()
        }
    }

    @Test
    fun refusesReadOnlyRecoveryWhenHistoricalFileJournalIsPending() {
        val context = RuntimeEnvironment.getApplication() as Context
        val storyId = "journal-test"
        val preferencesName = "archive-journal-test"
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val fileDirectory = File(context.filesDir, "message_archive_chunks").apply { mkdirs() }
        val journal = File(fileDirectory, "transaction.json")
        val original = """{"schema":1,"updates":[],"removals":[]}"""
        journal.writeText(original, StandardCharsets.UTF_8)
        preferences.edit().clear().putString(
            "messages_manifest_$storyId",
            encryptForTest("""{"schema":2,"archiveId":"a","chunks":["c"],"messageCount":1,"nextSequence":1}""")
        ).commit()
        val key = "messages_chunk_${storyId}_c"
        val entry = File(fileDirectory, entryFileName(key))
        entry.writeText(
            JSONObject().put("key", key).put("type", "string")
                .put("value", encryptForTest("""[{"id":"m1","role":"assistant","text":"x","sequence":1}]"""))
                .toString(),
            StandardCharsets.UTF_8
        )
        val store = VaultStore(
            context,
            preferencesName,
            "unused-test-alias",
            decryptOverride = ::decryptForTest
        )

        try {
            val result = store.inspectMessageArchiveForRecovery(storyId)
            assertEquals(ReadOnlyArchiveRecoveryStatus.JOURNAL_PENDING, result.status)
            assertEquals(original, journal.readText(StandardCharsets.UTF_8))
            assertTrue(entry.isFile)
        } finally {
            journal.delete()
            entry.delete()
            preferences.edit().clear().commit()
        }
    }

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }

    private fun decryptForTest(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 12)
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }

    private fun encryptForTest(plaintext: String): String {
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }
}
