package com.hybridai.storyengine.data

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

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
    fun missingStoryIndexIsNotReportedAsAnUnreadableOrEmptyDecodedIndex() {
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
    fun invalidEncryptedBlobIsReportedAndPreserved() {
        val original = "not-a-valid-encrypted-vault-value"
        preferences.edit().putString("stories", original).commit()
        val before = preferences.all.toMap()

        val result = VaultStore(context).inspectStoryIndexForRecovery()

        assertEquals(
            StoryIndexVaultInspection.Unreadable(
                StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
            ),
            result
        )
        assertEquals(before, preferences.all)
        assertEquals(original, preferences.getString("stories", null))
    }
}
