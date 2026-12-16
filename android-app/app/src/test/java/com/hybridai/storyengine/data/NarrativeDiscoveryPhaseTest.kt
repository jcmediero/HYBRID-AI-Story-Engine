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
    fun memoryReviewsAreBatchedEveryTwoPlayerTurns() {
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(1))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(2))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(3))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(4))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(5))
        assertTrue(NarrativeDiscoveryPhase.shouldReviewMemory(6))
        assertFalse(NarrativeDiscoveryPhase.shouldReviewMemory(8))
    }

    @Test
    fun emptyIdeaProducesAnOpenNonPrescriptiveOpening() {
        val directive = NarrativeDiscoveryPhase.openingDirective(false)
        assertTrue(directive.contains("no impongas género"))
        assertTrue(directive.contains("permita al jugador definir el rumbo"))
    }

    @Test
    fun suppliedIdeaRemainsAFlexibleStartingPoint() {
        val directive = NarrativeDiscoveryPhase.openingDirective(true)
        assertTrue(directive.contains("punto de partida flexible"))
        assertTrue(directive.contains("no cierres el conflicto"))
    }

    @Test
    fun discoveryDirectiveDoesNotInventProtagonistTraits() {
        val directive = NarrativeDiscoveryPhase.discoveryDirective(3)
        assertTrue(directive.contains("elecciones explícitas"))
        assertTrue(directive.contains("No atribuyas rasgos"))
        assertEquals("", NarrativeDiscoveryPhase.discoveryDirective(7))
    }
}
