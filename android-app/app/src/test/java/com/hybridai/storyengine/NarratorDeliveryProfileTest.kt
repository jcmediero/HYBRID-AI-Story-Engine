package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorDeliveryProfileTest {
    @Test
    fun legacyAndUnknownValuesUseNeutralBalancedDefaults() {
        assertEquals(NarratorTone.NEUTRAL, NarratorTone.fromKey(null))
        assertEquals(NarratorTone.NEUTRAL, NarratorTone.fromKey("legacy-tone"))
        assertEquals(NarratorIntensity.BALANCED, NarratorIntensity.fromKey(null))
        assertEquals(NarratorIntensity.BALANCED, NarratorIntensity.fromKey("legacy-intensity"))
        assertTrue(NarratorDeliveryProfile.promptFor("neutral", "balanced").isBlank())
    }

    @Test
    fun toneAndIntensityKeysAreStableUniqueAndCompact() {
        assertEquals(NarratorTone.values().size, NarratorTone.values().map { it.key }.toSet().size)
        assertEquals(NarratorIntensity.values().size, NarratorIntensity.values().map { it.key }.toSet().size)
        NarratorTone.values().forEach { assertTrue(it.promptInstruction.length <= 130) }
        NarratorIntensity.values().forEach { assertTrue(it.promptInstruction.length <= 150) }
    }

    @Test
    fun intensitySliderMapsEveryStepToOnePreset() {
        assertEquals(NarratorIntensity.BALANCED, NarratorIntensity.fromLevel(0))
        assertEquals(NarratorIntensity.RELAXED, NarratorIntensity.fromLevel(1))
        assertEquals(NarratorIntensity.ADVENTUROUS, NarratorIntensity.fromLevel(2))
        assertEquals(NarratorIntensity.TENSE, NarratorIntensity.fromLevel(3))
        assertEquals(NarratorIntensity.ANGUISHED, NarratorIntensity.fromLevel(4))
        assertEquals(NarratorIntensity.BALANCED, NarratorIntensity.fromLevel(99))
    }

    @Test
    fun independentToneAndIntensityComposeIntoOneShortInstruction() {
        val prompt = NarratorDeliveryProfile.promptFor("ironic", "tense")
        assertTrue(prompt.contains("irónico"))
        assertTrue(prompt.contains("tensión creciente"))
        assertTrue(prompt.length <= 300)
    }
}
