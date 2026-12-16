package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeDiscoveryPhaseTest {
    @Test
    fun discoveryIsLimitedToTheFirstSixPlayerTurns() {
        assertFalse(NarrativeDiscoveryPhase.isActive(0))
        (1..6).forEach { assertTrue(NarrativeDiscoveryPhase.isActive(it)) }
        assertFalse(NarrativeDiscoveryPhase.isActive(7))
    }

    @Test
    fun memoryReviewsBecomeLessFrequentAfterDiscovery() {
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(1))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(2))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(3))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(4))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(5))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(6))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(8))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(10))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(11))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(12))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(14))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(16))
    }

    @Test
    fun emptyIdeaProducesAnOpenNonPrescriptiveOpening() {
        val directive = NarrativeDiscoveryPhase.openingDirective(false)
        assertTrue(directive.contains("situación abierta sin fijar género"))
        assertTrue(directive.contains("Deja al jugador elegir el rumbo"))
    }

    @Test
    fun suppliedIdeaRemainsAFlexibleStartingPoint() {
        val directive = NarrativeDiscoveryPhase.openingDirective(true)
        assertTrue(directive.contains("usa la idea como semilla"))
        assertTrue(directive.contains("no como trama cerrada"))
    }

    @Test
    fun discoveryDirectiveDoesNotInventProtagonistTraits() {
        val directive = NarrativeDiscoveryPhase.discoveryDirective(3)
        assertTrue(directive.contains("elecciones explícitas"))
        assertTrue(directive.contains("No atribuyas al protagonista"))
        assertEquals("", NarrativeDiscoveryPhase.discoveryDirective(7))
    }
}
