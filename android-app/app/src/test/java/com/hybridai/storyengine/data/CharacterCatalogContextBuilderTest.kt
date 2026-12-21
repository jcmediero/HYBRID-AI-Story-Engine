package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterCatalogContextBuilderTest {
    @Test
    fun includesFullFichaForCharacterMentionedInCurrentScene() {
        val story = storyWithCharacters()
        val context = CharacterCatalogContextBuilder.build(
            story,
            "Alexander pide a Murray que informe de la situación."
        )
        assertTrue(context.contains("Murray"))
        assertTrue(context.contains("Descripción: Capitán de la guardia"))
        assertTrue(context.contains("Trasfondo: Sirvió en la frontera"))
    }

    @Test
    fun resolvesAliasesAndAccentedNames() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Lía", "Exploradora", "Viajó al norte"
        )!!.copy(aliases = listOf("La exploradora"))
        val story = Story(title = "Test", premise = "", characters = listOf(character))
        val context = CharacterCatalogContextBuilder.build(story, "Alexander habla con la EXPLORADORA.")
        assertTrue(context.contains("Descripción: Exploradora"))
    }

    @Test
    fun unrelatedSceneGetsRosterButNotEveryCharacterBiography() {
        val context = CharacterCatalogContextBuilder.build(
            storyWithCharacters(),
            "La lluvia golpea los ventanales."
        )
        assertTrue(context.contains("Murray"))
        assertFalse(context.contains("Sirvió en la frontera"))
    }

    @Test
    fun emptyCatalogProducesNoAdditionalPromptContext() {
        val story = Story(title = "Test", premise = "")
        assertTrue(CharacterCatalogContextBuilder.build(story, "Escena").isEmpty())
    }

    @Test
    fun provisionalCharactersAreClearlyMarkedAndNotPresentedAsConfirmedCanon() {
        val provisional = StoryCharacterCatalog.create("story-1", "Liana")!!.copy(
            isProvisional = true,
            discoveryEvidence = "Liana entra en la sala."
        )
        val story = Story(title = "Test", premise = "", characters = listOf(provisional))
        val context = CharacterCatalogContextBuilder.build(story, "Liana entra en la sala.")
        assertTrue(context.contains("fichas confirmadas y provisionales"))
        assertTrue(context.contains("FICHA PROVISIONAL"))
        assertTrue(context.contains("Evidencia de aparición"))
    }

    @Test
    fun contextHonorsItsCharacterBudget() {
        val context = CharacterCatalogContextBuilder.build(
            storyWithCharacters(),
            "Murray",
            maxChars = 120
        )
        assertTrue(context.length <= 120)
    }


    @Test
    fun directlyAddressedCharactersReceiveSeparatePriorityProfiles() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General humanoide", "Veterano de frontera; voz seca y pragmática."
        )!!
        val belfish = StoryCharacterCatalog.create(
            "story-1", "Belfish", "Ogra de dos cabezas", "Comandante brutal; habla con ironía áspera."
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera", "Estratega reservada."
        )!!
        val story = Story(title = "Test", premise = "", characters = listOf(murray, belfish, liana))

        val priorities = CharacterCatalogContextBuilder.mentionedCanonicalNames(
            story,
            "Murray y Belfish, informadme."
        )
        val context = CharacterCatalogContextBuilder.build(
            story,
            "Murray y Belfish, informadme.",
            maxChars = 2200,
            priorityNames = priorities
        )

        assertEquals(listOf("Murray", "Belfish"), priorities)
        assertTrue(context.contains("FICHA INDIVIDUAL · Murray"))
        assertTrue(context.contains("FICHA INDIVIDUAL · Belfish"))
        assertTrue(context.contains("General humanoide"))
        assertTrue(context.contains("Ogra de dos cabezas"))
        assertTrue(context.contains("no transfieras biografía"))
        assertTrue(context.contains("no lo inventes"))
    }

    @Test
    fun priorityNameMatchingUsesWholeNamesAndAliases() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Lía", "Exploradora", "Viajó al norte"
        )!!.copy(aliases = listOf("La exploradora"))
        val story = Story(title = "Test", premise = "", characters = listOf(character))

        assertEquals(
            listOf("Lía"),
            CharacterCatalogContextBuilder.mentionedCanonicalNames(story, "La EXPLORADORA, informa.")
        )
        assertTrue(CharacterCatalogContextBuilder.mentionedCanonicalNames(story, "Liam informa.").isEmpty())
    }

    @Test
    fun canonicalNameMatchingIgnoresMissingSpanishAccents() {
        val lia = StoryCharacterCatalog.create(
            "story-1", "Lía", "Exploradora", "Voz breve y directa."
        )!!
        val story = Story(title = "Test", premise = "", characters = listOf(lia))

        assertEquals(
            listOf("Lía"),
            CharacterCatalogContextBuilder.mentionedCanonicalNames(story, "Lia, informame.")
        )
        val context = CharacterCatalogContextBuilder.build(
            story,
            "Lia, informame.",
            maxChars = 600,
            priorityNames = listOf("Lia")
        )
        assertTrue(context.contains("FICHA INDIVIDUAL · Lía"))
    }

    @Test
    fun previousNpcSpeakersUsesOnlyTheImmediatelyPreviousAssistantTurn() {
        val messages = listOf(
            ChatMessage(
                role = "assistant", text = "Murray informa.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Murray"
            ),
            ChatMessage(
                role = "assistant", text = "Liana añade contexto.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana"
            ),
            ChatMessage(role = "user", text = "Siguiente intervención"),
            ChatMessage(
                role = "assistant", text = "Belfish responde.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Belfish"
            ),
            ChatMessage(
                role = "assistant", text = "El Narrador menciona a Liana.",
                segmentKind = ChatSegmentKind.NARRATION.key
            )
        )

        val speakers = CharacterCatalogContextBuilder.previousNpcSpeakers(messages)

        assertEquals(listOf("Belfish"), speakers)
    }

    @Test
    fun identitySelectionUsesCurrentActionAndActualPreviousNpcSpeakers() {
        val sceneText = CharacterCatalogContextBuilder.sceneTextForCharacterSelection(
            currentPlayerAction = "Murray y Belfish, informadme.",
            previousSpeakerNames = listOf("Liana", "Liana", "Azazel")
        )

        assertEquals("Murray y Belfish, informadme. Liana Azazel", sceneText)
        assertFalse(sceneText.contains("Barrac"))
    }

    @Test
    fun identitySelectionBoundsPreviousSpeakerNames() {
        val sceneText = CharacterCatalogContextBuilder.sceneTextForCharacterSelection(
            currentPlayerAction = "¿Qué opinas?",
            previousSpeakerNames = listOf("Liana", "Azazel", "Gudran", "Bek", "Murray"),
            maxPreviousSpeakers = 3
        )

        assertTrue(sceneText.contains("Liana"))
        assertTrue(sceneText.contains("Azazel"))
        assertTrue(sceneText.contains("Gudran"))
        assertFalse(sceneText.contains("Bek"))
        assertFalse(sceneText.contains("Murray"))
    }

    private fun storyWithCharacters(): Story {
        val murray = StoryCharacterCatalog.create(
            "story-1",
            "Murray",
            "Capitán de la guardia",
            "Sirvió en la frontera durante veinte años"
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1",
            "Liana",
            "Consejera real",
            "Conoce los secretos de la corte"
        )!!
        return Story(title = "Test", premise = "", characters = listOf(murray, liana))
    }
}
