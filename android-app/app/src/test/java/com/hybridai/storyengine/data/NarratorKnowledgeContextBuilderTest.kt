package com.hybridai.storyengine.data

import com.hybridai.storyengine.NarratorTurnControlContextBuilder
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
            story, StoryMemory(), archive, "Ecequiel habla con Liana",
            priorityCharacterNames = listOf("Ecequiel", "Liana"),
            privateKnowledgeReaderNames = listOf("Ecequiel", "Liana")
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
    fun playerEstablishedPresentNpcCanAccessOnlyKnowledgeAllowedByKnownBy() {
        val murray = StoryCharacterCatalog.create("story-1", "Murray")!!
        val story = Story(title = "Historia", premise = "Fantasía", characters = listOf(murray))
        val archive = SegmentedStoryMemory()
            .upsert(StoryMemoryBlock(
                id = "murray-secret", category = "secret", owner = "Belfish",
                title = "Secreto conocido por Murray", content = "Murray conoce el plan de Belfish.",
                knownBy = listOf("Murray")
            ))
            .upsert(StoryMemoryBlock(
                id = "belfish-secret", category = "secret", owner = "Belfish",
                title = "Secreto exclusivo de Belfish", content = "Belfish oculta otro plan.",
                knownBy = listOf("Belfish")
            ))

        // sceneCharacterNames is merged into priorityCharacterNames at the call site in MainActivity.
        val playerHistory = listOf(ChatMessage(role = "user", text = "Murray aparece ante mí."))
        val presentNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = story.characters,
            history = playerHistory,
            currentAction = "La sala queda en silencio."
        )
        val context = NarratorKnowledgeContextBuilder.build(
            story, StoryMemory(), archive, "La sala queda en silencio.",
            priorityCharacterNames = presentNames,
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = listOf("Murray")
        )

        assertTrue(presentNames.contains("Murray"))
        assertTrue(context.selectedMemoryBlocks.contains("Secreto conocido por Murray"))
        assertTrue(!context.selectedMemoryBlocks.contains("Secreto exclusivo de Belfish"))

        val departedHistory = listOf(ChatMessage(role = "user", text = "Murray se marcha de la sala."))
        val departedNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = story.characters,
            history = departedHistory,
            currentAction = "El consejo se reúne."
        )
        val afterDeparture = NarratorKnowledgeContextBuilder.build(
            story, StoryMemory(), archive, "El consejo se reúne.",
            priorityCharacterNames = departedNames,
            characterProfileNames = emptyList()
        )
        assertTrue(departedNames.isEmpty())
        assertTrue(!afterDeparture.selectedMemoryBlocks.contains("Secreto conocido por Murray"))

        val absentDirectCall = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = story.characters,
            history = departedHistory,
            currentAction = "Murray, responde"
        )
        val afterAbsentCall = NarratorKnowledgeContextBuilder.build(
            story, StoryMemory(), archive, "Murray, responde",
            priorityCharacterNames = absentDirectCall,
            characterProfileNames = emptyList()
        )
        assertTrue(absentDirectCall.isEmpty())
        assertTrue(!afterAbsentCall.selectedMemoryBlocks.contains("Secreto conocido por Murray"))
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
            "Alexander pide a la consejera que revele lo que sabe.",
            priorityCharacterNames = listOf("Liana"),
            privateKnowledgeReaderNames = listOf("La consejera")
        )
        assertTrue(context.selectedMemoryBlocks.contains("Ficha de Liana"))
        assertTrue(context.selectedMemoryBlocks.contains("Secreto de la corte"))
    }


    @Test
    fun explicitlyAddressedNpcProfilesArePrioritizedForNarrator() {
        val story = Story(
            title = "Historia",
            premise = "Fantasía",
            characters = listOf(
                StoryCharacterCatalog.create("story-1", "Murray")!!,
                StoryCharacterCatalog.create("story-1", "Belfish")!!
            )
        )
        val archive = SegmentedStoryMemory()
            .upsert(StoryMemoryBlock(
                id = "world", category = "world", title = "Historia del reino",
                content = "Historia general del reino. " + "W".repeat(1200), importance = 5
            ))
            .upsert(StoryMemoryBlock(
                id = "murray", category = "character", owner = "Murray",
                title = "Ficha de Murray", content = "Murray es un general pragmático. " + "M".repeat(900)
            ))
            .upsert(StoryMemoryBlock(
                id = "belfish", category = "character", owner = "Belfish",
                title = "Ficha de Belfish", content = "Belfish es una ogra de dos cabezas. " + "B".repeat(900)
            ))

        val context = NarratorKnowledgeContextBuilder.build(
            story,
            StoryMemory(),
            archive,
            "Murray y Belfish, informadme.",
            maxChars = 1800,
            priorityCharacterNames = listOf("Murray", "Belfish")
        )

        assertTrue(context.selectedMemoryBlocks.contains("Ficha de Murray"))
        assertTrue(context.selectedMemoryBlocks.contains("Ficha de Belfish"))
        assertTrue(!context.selectedMemoryBlocks.contains("Historia del reino"))
    }

    @Test
    fun emptyArchiveUsesLegacyContinuityAndDoesNotInventKnowledge() {
        val story = Story(title = "Historia", premise = "Fantasía")
        val memory = StoryMemory(summary = "La historia acaba de comenzar.")
        val context = NarratorKnowledgeContextBuilder.build(story, memory, SegmentedStoryMemory(), "Inicio")
        assertEquals(memory.toPromptText(), context.continuity)
        assertTrue(context.hasCanonicalContinuity)
    }

    @Test
    fun privateWhisperAuthorizesOnlyTheNamedRecipientAmongPresentNpcs() {
        val murray = StoryCharacterCatalog.create("story-1", "Murray")!!
        val belfish = StoryCharacterCatalog.create("story-1", "Belfish")!!
        val story = Story(
            title = "Historia",
            premise = "Fantasía",
            characterName = "Alexander",
            characters = listOf(murray, belfish)
        )
        val archive = SegmentedStoryMemory()
            .upsert(StoryMemoryBlock(
                id = "murray-secret", category = "secret", owner = "Murray",
                title = "Secreto de Murray", content = "Murray conoce la ruta secreta.",
                knownBy = listOf("Murray")
            ))
            .upsert(StoryMemoryBlock(
                id = "belfish-secret", category = "secret", owner = "Belfish",
                title = "Secreto de Belfish", content = "Belfish conoce la traición.",
                knownBy = listOf("Belfish")
            ))
        val history = listOf(
            ChatMessage(role = "user", text = "Murray y Belfish están presentes.")
        )
        val privateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = story.characters,
            history = history,
            currentAction = "Me acerco a Murray y le hablo al oído: es confidencial."
        )
        val context = NarratorKnowledgeContextBuilder.build(
            story = story,
            memory = StoryMemory(),
            archive = archive,
            sceneText = "Me acerco a Murray y le hablo al oído. Belfish conoce la traición y Murray conoce la ruta secreta. Es confidencial.",
            priorityCharacterNames = listOf("Alexander") + privateTargets,
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = privateTargets,
            // Bystanders are physically present but are not part of the whisper audience.
            sceneParticipantNames = privateTargets
        )

        assertEquals(listOf("Murray"), privateTargets)
        assertTrue(context.selectedMemoryBlocks.contains("Secreto de Murray"))
        assertTrue(!context.selectedMemoryBlocks.contains("Secreto de Belfish"))
    }

    @Test
    fun privateWhisperDoesNotReceiveUnscopedLegacyMemoryWhenArchiveIsEmpty() {
        val story = Story(title = "Historia", premise = "Fantasía", characterName = "Alexander")
        val memory = StoryMemory(
            summary = "El informante secreto es el capitán enemigo.",
            facts = listOf("Ana conoce la identidad del informante.")
        )

        val context = NarratorKnowledgeContextBuilder.build(
            story = story,
            memory = memory,
            archive = SegmentedStoryMemory(),
            sceneText = "Alexander habla en privado con Ana.",
            privateKnowledgeReaderNames = listOf("Ana"),
            sceneParticipantNames = listOf("Ana"),
            includeGlobalMemory = false
        )

        assertEquals("", context.continuity)
        assertTrue(context.selectedMemoryBlocks.isEmpty())
        assertTrue(!context.continuity.contains("capitán enemigo"))
        assertTrue(!context.continuity.contains("identidad del informante"))
    }
}
