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
    fun explicitCharacterCatalogNamesAndAliasesAuthorizeSceneMemoryRetrieval() {
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera real", "Conoce los secretos de la corte"
        )!!.copy(aliases = listOf("La consejera"))
        val story = Story(title = "Historia", premise = "Fantasía", characters = listOf(liana))
        val archive = SegmentedStoryMemory()
            .upsert(
                StoryMemoryBlock(
                    id = "liana-profile",
                    category = "character",
                    owner = "Liana",
                    title = "Ficha de Liana",
                    content = "Liana es una consejera prudente y reservada.",
                    knownBy = listOf("Liana")
                )
            )
            .upsert(
                StoryMemoryBlock(
                    id = "liana-secret",
                    category = "secret",
                    owner = "Liana",
                    title = "Secreto de la corte",
                    content = "Liana conoce la identidad del heredero.",
                    knownBy = listOf("Liana")
                )
            )
        val context = NarratorKnowledgeContextBuilder.build(
            story,
            StoryMemory(),
            archive,
            "Alexander pide a la consejera que revele lo que sabe."
        )
        assertTrue(context.selectedMemoryBlocks.contains("Ficha de Liana"))
        assertTrue(context.selectedMemoryBlocks.contains("Secreto de la corte"))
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
