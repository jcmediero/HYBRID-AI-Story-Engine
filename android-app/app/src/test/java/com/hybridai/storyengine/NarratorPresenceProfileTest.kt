package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorPresenceProfileTest {
    @Test
    fun legacyAndUnknownValuesRemainInvisibleAndSafe() {
        assertEquals(NarratorPresenceMode.INVISIBLE, NarratorPresenceMode.fromKey(null))
        assertEquals(NarratorPresenceMode.INVISIBLE, NarratorPresenceMode.fromKey("unknown"))
        assertEquals(NarratorPresencePersona.NEUTRAL, NarratorPresencePersona.fromKey("unknown"))
        assertEquals(NarratorFourthWall.NEVER, NarratorFourthWall.fromKey("unknown"))
        assertTrue(NarratorPresenceProfile.promptFor(null, null, null, null, null).isBlank())
    }

    @Test
    fun invisibleModeAddsNoPromptEvenIfOtherOptionsAreSelected() {
        assertTrue(NarratorPresenceProfile.promptFor("invisible", "sarcastic", "both", "Archivista", "Voz antigua").isBlank())
    }

    @Test
    fun occasionalPresenceAndFourthWallAreExplicitlySeparatedFromCanon() {
        val prompt = NarratorPresenceProfile.promptFor("occasional", "witty", "player", "", "")
        assertTrue(prompt.contains("ocasionalmente"))
        assertTrue(prompt.contains("ingeniosa"))
        assertTrue(prompt.contains("dirigirte ocasionalmente al jugador"))
        assertTrue(prompt.contains("no son sucesos del mundo"))
        assertTrue(prompt.length <= 900)
    }

    @Test
    fun narratorCharacterUsesOnlySuppliedIdentityAndDoesNotInventOne() {
        val defined = NarratorPresenceProfile.promptFor("character", "mysterious", "reader", "El Cronista", "Una voz que habita los archivos.")
        assertTrue(defined.contains("El Cronista"))
        assertTrue(defined.contains("Una voz que habita los archivos."))
        val undefined = NarratorPresenceProfile.promptFor("character", "neutral", "never", "", "")
        assertTrue(undefined.contains("no inventes una"))
    }

    @Test
    fun keysAreUniqueAndPromptRemainsCompact() {
        assertEquals(NarratorPresenceMode.values().size, NarratorPresenceMode.values().map { it.key }.toSet().size)
        assertEquals(NarratorPresencePersona.values().size, NarratorPresencePersona.values().map { it.key }.toSet().size)
        assertEquals(NarratorFourthWall.values().size, NarratorFourthWall.values().map { it.key }.toSet().size)
        assertFalse(NarratorPresenceProfile.promptFor("frequent", "sarcastic", "both", "El Cronista", "Una voz misteriosa.").isBlank())
        assertTrue(NarratorPresenceProfile.promptFor("frequent", "sarcastic", "both", "El Cronista", "Una voz misteriosa.").length <= 900)
    }
}
