package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VaultStorageContractTest {
    @Test
    fun appUpgradeKeepsTheExistingVaultPreferencesNamespace() {
        assertEquals("hybrid_vault", VaultStorageContract.PREFERENCES_NAME)
    }

    @Test
    fun appUpgradeKeepsTheExistingAndroidKeystoreAlias() {
        assertEquals("hybrid_story_vault_key", VaultStorageContract.KEY_ALIAS)
    }
}
