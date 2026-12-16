package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorMemoryMergerTest {
    @Test
    fun incrementalUpdatePreservesExistingCanonAndAddsNewFacts() {
        val previous = StoryMemory(
            summary = "Resumen anterior",
            characters = listOf("Liana: hermana", "Lysandra: guía"),
            relationships = listOf("Ecequiel y Liana son hermanos"),
            facts = listOf("La ciudad está al norte"),
            locations = listOf("Campo de flores"),
            openThreads = listOf("Origen desconocido"),
            protagonistBackground = "Pasado confirmado"
        )
        val update = StoryMemory(
            summary = "",
            characters = listOf("Liana: hermana", "Guardia: vigila la puerta"),
            facts = listOf("La ciudad está al norte", "La puerta está cerrada"),
            protagonistBackground = "Pasado confirmado ampliado"
        )
        val merged = OrchestratorMemoryMerger.merge(previous, update)
        assertEquals("Resumen anterior", merged.summary)
        assertEquals(3, merged.characters.size)
        assertEquals(2, merged.facts.size)
        assertEquals(previous.relationships, merged.relationships)
        assertEquals(previous.locations, merged.locations)
        assertEquals(previous.openThreads, merged.openThreads)
        assertTrue(merged.protagonistBackground.contains("Pasado confirmado"))
        assertTrue(merged.protagonistBackground.contains("ampliado"))
    }

    @Test
    fun blankOrchestratorBackgroundCannotEraseConfirmedBackground() {
        val previous = StoryMemory(protagonistBackground = "Infancia confirmada")
        val merged = OrchestratorMemoryMerger.merge(previous, StoryMemory())
        assertEquals("Infancia confirmada", merged.protagonistBackground)
    }

    @Test
    fun replayingTheSameCanonicalBatchDoesNotDuplicateFactsOrCharacters() {
        val previous = StoryMemory(
            summary = "La expedición continúa.",
            characters = listOf("Leila: guardiana"),
            facts = listOf("La puerta está cerrada."),
            openThreads = listOf("Quién envió la carta sigue siendo desconocido.")
        )
        val update = StoryMemory(
            summary = "La expedición continúa.",
            characters = listOf("Leila: guardiana", "Mara: exploradora"),
            facts = listOf("La puerta está cerrada.", "El sello está roto."),
            openThreads = listOf("Quién envió la carta sigue siendo desconocido.")
        )

        val firstPass = OrchestratorMemoryMerger.merge(previous, update)
        val replay = OrchestratorMemoryMerger.merge(firstPass, update)

        assertEquals(firstPass.characters, replay.characters)
        assertEquals(firstPass.facts, replay.facts)
        assertEquals(firstPass.openThreads, replay.openThreads)
        assertEquals(2, replay.characters.size)
        assertEquals(2, replay.facts.size)
        assertEquals(1, replay.openThreads.size)
    }

    @Test
    fun replayingAConflictingBackgroundDoesNotAppendTheSameEvidenceTwice() {
        val previous = StoryMemory(protagonistBackground = "Creció junto al mar.")
        val update = StoryMemory(protagonistBackground = "Su infancia junto al mar estuvo marcada por tormentas.")

        val firstPass = OrchestratorMemoryMerger.merge(previous, update)
        val replay = OrchestratorMemoryMerger.merge(firstPass, update)

        assertEquals(firstPass.protagonistBackground, replay.protagonistBackground)
    }

}
