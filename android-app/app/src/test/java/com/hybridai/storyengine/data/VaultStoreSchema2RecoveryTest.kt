package com.hybridai.storyengine.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultStoreSchema2RecoveryTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val preferencesName = "vault_schema2_recovery_test"
    private val preferences
        get() = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    private val storyId = "schema2-recovery-wrapper-story"
    private val key = SecretKeySpec(ByteArray(16) { it.toByte() }, "AES")
    private val directory: File
        get() = File(context.filesDir, "message_archive_chunks")

    private lateinit var vault: VaultStore
    private var fileEntry: File? = null

    @Before
    fun setUp() {
        preferences.edit().clear().commit()
        vault = VaultStore(
            context = context,
            preferencesName = preferencesName,
            alias = "unused-schema2-recovery-test-alias"
        )
    }

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
        fileEntry?.delete()
        fileEntry = null
    }

    @Test
    fun readsFileBackedSchema2ArchiveUsingOnlySuppliedExistingKeyAndDoesNotMutateStorage() {
        val chunk = chunkPayload()
        val logicalKey = chunkKey("c1")
        val encryptedChunk = encrypt(chunk)
        val entry = writeFileEntry(logicalKey, encryptedChunk)
        preferences.edit()
            .putString(manifestKey(), encrypt(manifest()))
            .commit()
        val beforePreferences = preferences.all.toMap()
        val beforeFile = entry.readBytes()
        var keyProviderCalls = 0

        val result = vault.readSchema2MessageArchiveForRecovery(storyId) {
            keyProviderCalls++
            key
        }

        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(1, keyProviderCalls)
        assertEquals(listOf("m1"), result.messages.map { it.id })
        assertEquals(listOf("Alexander", "Azazel"), result.messages.single().privateReaders)
        assertEquals(
            listOf(ReadOnlySchema2MessageArchiveReader.ChunkSource.PRIVATE_FILE),
            result.chunkSources
        )
        assertEquals(beforePreferences, preferences.all)
        assertTrue(beforeFile.contentEquals(entry.readBytes()))
    }

    @Test
    fun fallsBackToPreferenceChunkThroughVaultStoreWrapper() {
        val logicalKey = chunkKey("c1")
        preferences.edit()
            .putString(manifestKey(), encrypt(manifest()))
            .putString(logicalKey, encrypt(chunkPayload()))
            .commit()
        val beforePreferences = preferences.all.toMap()

        val result = vault.readSchema2MessageArchiveForRecovery(storyId) { key }

        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(listOf("m1"), result.messages.map { it.id })
        assertEquals(
            listOf(ReadOnlySchema2MessageArchiveReader.ChunkSource.SHARED_PREFERENCES),
            result.chunkSources
        )
        assertEquals(beforePreferences, preferences.all)
    }

    @Test
    fun missingKeyAndMissingManifestFailClosedWithoutCreatingAnything() {
        preferences.edit().putString(manifestKey(), "ciphertext").commit()
        val beforePreferences = preferences.all.toMap()
        val missingKey = vault.readSchema2MessageArchiveForRecovery(storyId) { null }
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.KEY_UNAVAILABLE,
            (missingKey as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
        assertEquals(beforePreferences, preferences.all)

        preferences.edit().clear().commit()
        var keyProviderCalled = false
        val missingManifest = vault.readSchema2MessageArchiveForRecovery(storyId) {
            keyProviderCalled = true
            key
        }
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.MANIFEST_MISSING,
            (missingManifest as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
        assertFalse(keyProviderCalled)
        assertTrue(preferences.all.isEmpty())
    }

    @Test
    fun tombstonedStoryIsNotReadAndKeyProviderIsNotCalled() {
        preferences.edit()
            .putString(manifestKey(), encrypt(manifest()))
            .putStringSet("deleted_story_ids", setOf(storyId))
            .commit()
        var keyProviderCalled = false

        val result = vault.readSchema2MessageArchiveForRecovery(storyId) {
            keyProviderCalled = true
            key
        }

        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.STORY_DELETED,
            (result as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
        assertFalse(keyProviderCalled)
    }

    private fun manifest(): String = JSONObject()
        .put("schema", 2)
        .put("archiveId", "archive-schema2")
        .put("chunks", JSONArray().put("c1"))
        .put("messageCount", 1)
        .put("nextSequence", 1L)
        .put("chunkFirstSequences", JSONArray().put(1L))
        .put("chunkLastSequences", JSONArray().put(1L))
        .toString()

    private fun chunkPayload(): String = JSONArray().put(
        JSONObject()
            .put("id", "m1")
            .put("role", "user")
            .put("text", "Mensaje privado de prueba")
            .put("timestamp", 123L)
            .put("isIncomplete", false)
            .put("segmentKind", "player")
            .put("speakerName", "")
            .put("speakerId", "")
            .put("sequence", 1L)
            .put("privateReaders", JSONArray().put("Alexander").put("Azazel"))
    ).toString()

    private fun manifestKey() = "messages_manifest_$storyId"
    private fun chunkKey(chunkId: String) = "messages_chunk_${storyId}_$chunkId"

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + ciphertext, Base64.NO_WRAP)
    }

    private fun writeFileEntry(logicalKey: String, value: String): File {
        directory.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(logicalKey.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$digest.entry").also { entry ->
            entry.writeText(
                JSONObject()
                    .put("key", logicalKey)
                    .put("type", "string")
                    .put("value", value)
                    .toString()
            )
            fileEntry = entry
        }
    }
}
