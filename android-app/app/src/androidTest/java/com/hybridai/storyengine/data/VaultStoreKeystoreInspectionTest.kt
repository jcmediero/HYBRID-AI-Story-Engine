package com.hybridai.storyengine.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Runs against the real Android Keystore provider. These tests are compiled in CI,
 * but must be executed on an Android device/emulator to validate provider behavior.
 */
@RunWith(AndroidJUnit4::class)
class VaultStoreKeystoreInspectionTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferences
        get() = context.getSharedPreferences(
            VaultStorageContract.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )

    @Before
    fun clearPriorState() {
        preferences.edit().clear().commit()
        deleteVaultKey()
    }

    @After
    fun clearTestState() {
        preferences.edit().clear().commit()
        deleteVaultKey()
    }

    @Test
    fun existingAndroidKeystoreKeyDecryptsIndexWithoutChangingStoredCiphertext() {
        val key = createVaultKey()
        val encoded = encryptForVault("""[{"id":"device-story","title":"Device story"}]""", key)
        assertTrue(preferences.edit().putString("stories", encoded).commit())
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertTrue(result is StoryIndexVaultInspection.Scanned)
        val report = (result as StoryIndexVaultInspection.Scanned).report
        assertEquals(1, report.validCount)
        assertEquals("device-story", report.validStories.single().id)
        assertEquals(before, preferences.all)
        assertEquals(encoded, preferences.getString("stories", null))
        assertNotNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))
    }

    @Test
    fun absentAndroidKeystoreKeyIsNotCreatedByInspection() {
        val original = "preserve-this-unreadable-value"
        assertTrue(preferences.edit().putString("stories", original).commit())
        assertNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))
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
        assertNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))
    }

    @Test
    fun tamperedCiphertextIsRejectedAndPreservedWithExistingKeystoreKey() {
        val key = createVaultKey()
        val encoded = encryptForVault("""[{"id":"device-story","title":"Device story"}]""", key)
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        packed[packed.lastIndex] = (packed.last().toInt() xor 0x01).toByte()
        val tampered = Base64.encodeToString(packed, Base64.NO_WRAP)
        assertTrue(preferences.edit().putString("stories", tampered).commit())
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(tampered, preferences.getString("stories", null))
        assertNotNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))
    }

    @Test
    fun missingIndexDoesNotCreateAndroidKeystoreKey() {
        assertNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(StoryIndexVaultInspection.Missing, result)
        assertTrue(preferences.all.isEmpty())
        assertNull(loadKeyStore().getKey(VaultStorageContract.KEY_ALIAS, null))
    }

    private fun createVaultKey(): SecretKey {
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                VaultStorageContract.KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encryptForVault(plaintext: String, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun deleteVaultKey() {
        val store = loadKeyStore()
        if (store.containsAlias(VaultStorageContract.KEY_ALIAS)) {
            store.deleteEntry(VaultStorageContract.KEY_ALIAS)
        }
    }
}
