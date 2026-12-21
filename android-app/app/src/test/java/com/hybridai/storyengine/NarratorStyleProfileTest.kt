package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorStyleProfileTest {
    @Test
    fun legacyOrUnknownProfileFallsBackToBalanced() {
        assertEquals(NarratorStyleProfile.BALANCED, NarratorStyleProfile.fromKey(null))
        assertEquals(NarratorStyleProfile.BALANCED, NarratorStyleProfile.fromKey("old-or-unknown"))
        assertTrue(NarratorStyleProfile.promptFor("balanced").isBlank())
    }

    @Test
    fun everyPresetHasACompactInstructionAndStableKey() {
        NarratorStyleProfile.values().forEach { profile ->
            assertTrue(profile.key.isNotBlank())
            assertTrue(profile.label.isNotBlank())
            assertTrue(profile.promptInstruction.length <= 220)
        }
        assertEquals(6, NarratorStyleProfile.values().map { it.key }.toSet().size)
    }

    @Test
    fun horrorAndDarkFantasyHaveDistinctCreativeDirections() {
        val horror = NarratorStyleProfile.promptFor("horror")
        val darkFantasy = NarratorStyleProfile.promptFor("dark_fantasy")
        assertTrue(horror.contains("suspense"))
        assertTrue(darkFantasy.contains("consecuencias"))
        assertTrue(horror != darkFantasy)
        val epicFantasy = NarratorStyleProfile.promptFor("epic_fantasy")
        assertTrue(epicFantasy.contains("VOZ NARRATIVA"))
        assertTrue(epicFantasy.contains("no convierte el diálogo de los NPC en lenguaje épico"))
        assertTrue(epicFantasy.contains("hablan de forma natural"))
    }
}
