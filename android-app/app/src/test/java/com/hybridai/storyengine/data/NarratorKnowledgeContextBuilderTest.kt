package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorKnowledgeContextBuilderTest {
    @Test
    fun narratorReceivesRelevantOrchestratorBlocksWithoutAnotherModelCall() {
        val story = Story(title = "Historia", premise = "Fantasía", characterName = "Ecequiel")
        val archive = SegmentedStoryMemory().upsert(
            StoryMemoryBlock(
                id = "liana-link",
                category = "relationship",
                owner = "Liana",
                title = "Vínculo familiar",
                content = "Liana es la hermana de Ecequiel.",
                knownBy = listOf("Ecequiel", "Liana")
            )
        )
        val context = NarratorKnowledgeContextBuilder.build(
            story, StoryMemory(), archive, "Ecequiel habla con Liana"
        )
        assertTrue(context.selectedMemoryBlocks.contains("Liana es la hermana"))
        assertTrue(context.hasCanonicalContinuity)
    }

    @Test
    fun unmatchedSceneGetsOnlyTheCompactGeneralSummary() {
        val story = Story(title = "Historia", premise = "Fantasía")
        val memory = StoryMemory(summary = "La ciudad está rodeada por un bosque antiguo.")
        val archive = SegmentedStoryMemory().upsert(
            StoryMemoryBlock(
                id = "secret",
                category = "secret",
                owner = "Lysandra",
                title = "Secreto de Lysandra",
                content = "Lysandra conoce la identidad del rey.",
                knownBy = listOf("Lysandra")
            )
        )
        val context = NarratorKnowledgeContextBuilder.build(story, memory, archive, "El tiempo está despejado.")
        assertEquals("No debe inyectarse el secreto de Lysandra cuando no está presente.", "", context.selectedMemoryBlocks)
        assertTrue("continuity=${context.continuity}", context.continuity.contains("La ciudad está rodeada"))
    }

    @Test
    fun emptyArchiveUsesLegacyContinuityAndDoesNotInventKnowledge() {
        val story = Story(title = "Historia", premise = "Fantasía")
        val memory = StoryMemory(summary = "La historia acaba de comenzar.")
        val context = NarratorKnowledgeContextBuilder.build(story, memory, SegmentedStoryMemory(), "Inicio")
        assertEquals(memory.toPromptText(), context.continuity)
        assertTrue(context.hasCanonicalContinuity)
    }
}
