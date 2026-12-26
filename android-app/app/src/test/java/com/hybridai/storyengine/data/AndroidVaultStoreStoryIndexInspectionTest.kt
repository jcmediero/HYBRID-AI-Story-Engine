package com.hybridai.storyengine.data

import android.content.Context
import android.util.Base64
import org.junit.After
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidVaultStoreStoryIndexInspectionTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val preferences
        get() = context.getSharedPreferences(
            VaultStorageContract.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )

    @Before
    fun clearVaultPreferences() {
        preferences.edit().clear().commit()
    }

    @After
    fun clearVaultPreferencesAfterTest() {
        preferences.edit().clear().commit()
    }

    @Test
    fun missingStoryIndexIsReportedWithoutCreatingPreferences() {
        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(StoryIndexVaultInspection.Missing, result)
        assertTrue(preferences.all.isEmpty())
    }

    @Test
    fun wrongStoredPreferenceTypeIsReportedAndPreserved() {
        preferences.edit().putInt("stories", 73).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.STORED_VALUE_TYPE
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(73, preferences.getInt("stories", -1))
    }

    @Test
    fun authenticatedIndexIsScannedAndCiphertextRemainsUntouched() {
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val plaintext = """[{"id":"story-1","title":"Valid story"},{"id":"broken","title":12}]"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertTrue(result is StoryIndexVaultInspection.Scanned)
        val report = (result as StoryIndexVaultInspection.Scanned).report
        assertEquals(1, report.validCount)
        assertEquals(1, report.invalidCount)
        assertEquals("story-1", report.validStories.single().id)
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }

    @Test
    fun legacyIndexRecordIsFlaggedForMigrationWithoutGeneratingAnIdOrWriting() {
        val key = SecretKeySpec(ByteArray(32) { (it + 3).toByte() }, "AES")
        val encoded = encryptForTest("""[{"title":"Legacy story"}]""", key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertTrue(result is StoryIndexVaultInspection.Scanned)
        val report = (result as StoryIndexVaultInspection.Scanned).report
        assertEquals(1, report.needsIdMigrationCount)
        assertEquals(0, report.validCount)
        assertEquals(0, report.invalidCount)
        assertTrue(report.validStories.isEmpty())
        assertEquals(StoryIndexRecordStatus.NEEDS_ID_MIGRATION, report.records.single().status)
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }

    @Test
    fun malformedBase64VaultBlobIsClassifiedAsCorruptWithoutMutation() {
        val malformed = "%%%not-base64%%%"
        preferences.edit().putString("stories", malformed).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery {
            SecretKeySpec(ByteArray(32) { (it + 5).toByte() }, "AES")
        }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(malformed, preferences.getString("stories", null))
    }

    @Test
    fun shortBase64PayloadIsClassifiedAsCorruptWithoutMutation() {
        val malformed = Base64.encodeToString(ByteArray(12) { it.toByte() }, Base64.NO_WRAP)
        preferences.edit().putString("stories", malformed).commit()
        val before = preferences.all.toMap()
        val key = SecretKeySpec(ByteArray(32) { (it + 4).toByte() }, "AES")

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            ),
            result
        )
        assertEquals(before, preferences.all)
    }

    @Test
    fun cipherKeyInitializationFailureIsNotClassifiedAsCorruptCiphertext() {
        val aesKey = SecretKeySpec(ByteArray(32) { (it + 6).toByte() }, "AES")
        val encoded = encryptForTest("""[{"id":"story-1","title":"Valid"}]""", aesKey)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()
        val incompatibleKey = SecretKeySpec(ByteArray(32) { (it + 6).toByte() }, "HmacSHA256")

        val result = VaultStore(context).inspectStoryIndexForRecovery { incompatibleKey }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            ),
            result
        )
        assertEquals(before, preferences.all)
    }

    @Test
    fun authenticatedNonJsonPlaintextIsClassifiedWithoutMutation() {
        val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        val encoded = encryptForTest("not a JSON array", key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
            ),
            result
        )
        assertEquals(before, preferences.all)
    }

    @Test
    fun authenticatedDecryptionFailureIsClassifiedWithoutMutation() {
        val key = SecretKeySpec(ByteArray(32) { (it + 2).toByte() }, "AES")
        val encoded = encryptForTest("""[{"id":"story-1","title":"Valid"}]""", key)
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        packed[packed.lastIndex] = (packed.last().toInt() xor 0x01).toByte()
        val tampered = Base64.encodeToString(packed, Base64.NO_WRAP)
        preferences.edit().putString("stories", tampered).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            ),
            result
        )
        assertEquals(before, preferences.all)
    }

    @Test
    fun missingIndexDoesNotRequestAnEncryptionKey() {
        val result = VaultStore(context).inspectStoryIndexForRecovery {
            throw AssertionError("A missing index must not request a key.")
        }

        assertEquals(StoryIndexVaultInspection.Missing, result)
        assertTrue(preferences.all.isEmpty())
    }


    @Test
    fun androidJsonParserRejectsTrailingDocumentContentWithoutMutation() {
        val key = SecretKeySpec(ByteArray(32) { (it + 7).toByte() }, "AES")
        val plaintext = """[{"id":"story-1","title":"Valid"}] trailing"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }



    @Test
    fun strictJsonReaderRejectsTrailingCommentsWithoutMutation() {
        val key = SecretKeySpec(ByteArray(32) { (it + 15).toByte() }, "AES")
        val plaintext = """[{"id":"story-1","title":"Valid"}] /* trailing comment */"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }

    @Test
    fun androidParserRejectsOverflowingNumberWithoutMutatingSource() {
        val key = SecretKeySpec(ByteArray(32) { (it + 13).toByte() }, "AES")
        val plaintext = """[{"id":"overflow","title":"Overflow","future":1e999},{"id":"valid","title":"Valid"}]"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        when (result) {
            is StoryIndexVaultInspection.Unreadable -> assertEquals(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT,
                result.reason
            )
            is StoryIndexVaultInspection.Scanned -> {
                val report = result.report
                assertEquals(2, report.records.size)
                assertEquals(1, report.validCount)
                assertTrue(report.records.first().findings.contains(StoryIndexRecordFinding.UNREPRESENTABLE_VALUE))
                assertEquals("valid", report.validStories.single().id)
            }
            StoryIndexVaultInspection.Missing -> throw AssertionError("The stored index must not disappear.")
        }
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }

    @Test
    fun androidJsonParserDuplicateObjectKeysAreNormalizedAndNotByteExact() {
        val key = SecretKeySpec(ByteArray(32) { (it + 9).toByte() }, "AES")
        val plaintext = """[{"id":"story-1","title":"First title","title":"Last title","future":"kept"}]"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertTrue(result is StoryIndexVaultInspection.Scanned)
        val report = (result as StoryIndexVaultInspection.Scanned).report
        assertEquals(1, report.validCount)
        val normalized = JSONObject(report.records.single().parsedJson!!)
        assertEquals("Last title", normalized.getString("title"))
        assertEquals("kept", normalized.getString("future"))
        assertFalse(normalized.toString().contains("First title"))
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
    }

    @Test
    fun malformedJsonRecordSyntaxIsRejectedAtWholeDocumentBoundary() {
        val key = SecretKeySpec(ByteArray(32) { (it + 11).toByte() }, "AES")
        val plaintext = """[{"id":"story-1","title":"Valid"}, {"id":"broken","title": ]"""
        val encoded = encryptForTest(plaintext, key)
        preferences.edit().putString("stories", encoded).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery { key }

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
            ),
            result
        )
        assertEquals(before, preferences.all)
    }

    private fun encryptForTest(plaintext: String, key: SecretKeySpec): String {
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }

    @Test
    fun unavailableKeystoreKeyIsReportedAndStoredValuePreserved() {
        val original = "not-a-valid-encrypted-vault-value"
        preferences.edit().putString("stories", original).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(original, preferences.getString("stories", null))
    }
}
