package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.toOrchestratorTranscript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorHistoryPrivacyFilterTest {
    private val azazel = StoryCharacter(id = "azazel", name = "Azazel")
    private val belfish = StoryCharacter(id = "belfish", name = "Belfish", aliases = listOf("Bel"))
    private val story = Story(
        title = "Test",
        premise = "",
        characterName = "Alexander",
        characters = listOf(azazel, belfish)
    )

    private fun history(): List<ChatMessage> = listOf(
        ChatMessage(role = "user", text = "Azazel y Belfish están presentes."),
        ChatMessage(role = "user", text = "Azazel, dime un secreto al oído para que nadie más lo oiga."),
        ChatMessage(
            role = "assistant",
            text = "La ruta del norte está comprometida.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Azazel",
            speakerId = "azazel"
        )
    )

    @Test
    fun privateNpcReplyIsHiddenWhenAnotherNpcIsAddressed() {
        val filtered = NarratorHistoryPrivacyFilter.filter(
            messages = history(),
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Belfish")
        )
        assertEquals(1, filtered.size)
        assertFalse(filtered.any { it.text.contains("ruta del norte") })
        assertFalse(filtered.any { it.role == "user" && it.text.contains("secreto al oído") })
    }

    @Test
    fun privateNpcReplyRemainsAvailableWhenOnlyItsRecipientIsAddressed() {
        val filtered = NarratorHistoryPrivacyFilter.filter(
            messages = history(),
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Azazel")
        )
        assertEquals(3, filtered.size)
        assertTrue(filtered.last().text.contains("ruta del norte"))
    }

    @Test
    fun failsClosedWhenPrivateRequestHasNoExplicitRecipient() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Cuéntame algo en secreto."),
            ChatMessage(
                role = "assistant",
                text = "La ruta del norte está comprometida.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Azazel",
                speakerId = "azazel"
            )
        )
        val filtered = NarratorHistoryPrivacyFilter.filter(
            messages = messages,
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Azazel")
        )
        assertFalse(filtered.any { it.text.contains("ruta del norte") })
        assertTrue(filtered.isEmpty())
    }

    @Test
    fun privateNpcReplyIsHiddenWhenRecipientAndAnotherNpcAreAddressedTogether() {
        val filtered = NarratorHistoryPrivacyFilter.filter(
            messages = history(),
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Azazel", "Belfish")
        )
        assertEquals(1, filtered.size)
        assertFalse(filtered.any { it.text.contains("ruta del norte") })
        assertFalse(filtered.any { it.role == "user" && it.text.contains("secreto al oído") })
    }

    @Test
    fun resolvesOnlyTheExplicitPrivateRecipientNotACharacterMentionedLater() {
        assertEquals(
            listOf("Azazel"),
            NarratorTurnControlContextBuilder.explicitPrivateInteractionTargetNames(
                story.characters,
                "Azazel, dime un secreto al oído. Después se lo contaré a Belfish."
            )
        )
    }

    @Test
    fun recognizesExplicitNoOneMustHearPhrasingWithoutAlOidoKeyword() {
        assertTrue(
            NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(
                "Azazel, dime algo para que nadie más lo oiga."
            )
        )
        assertTrue(
            NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(
                "Azazel, cuéntamelo sin que los demás lo escuchen."
            )
        )
    }

    @Test
    fun hidesEveryAssistantSegmentFromPrivateTurnButPreservesLaterPublicDialogue() {
        val messages = history() + listOf(
            ChatMessage(role = "user", text = "Belfish, ¿qué opinas de la frontera?"),
            ChatMessage(
                role = "assistant",
                text = "Propongo reforzar la muralla norte.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Belfish",
                speakerId = "belfish"
            )
        )
        val filtered = NarratorHistoryPrivacyFilter.filter(
            messages = messages,
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Belfish")
        )
        assertFalse(filtered.any { it.text.contains("ruta del norte") })
        assertTrue(filtered.any { it.text.contains("reforzar la muralla") })
    }

    @Test
    fun privatePlayerPromptIsHiddenFromUnauthorizedNpcButPreservedForItsRecipient() {
        val privateHistory = listOf(
            ChatMessage(role = "user", text = "Azazel, recuerda que el rey ha ordenado ocultar el pacto al resto. Dímelo al oído."),
            ChatMessage(role = "assistant", text = "El pacto sigue oculto.", segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Azazel")
        )
        val unauthorized = NarratorHistoryPrivacyFilter.filter(
            messages = privateHistory, story = story,
            currentDirectlyAddressedCharacterNames = listOf("Belfish")
        )
        val authorized = NarratorHistoryPrivacyFilter.filter(
            messages = privateHistory, story = story,
            currentDirectlyAddressedCharacterNames = listOf("Azazel")
        )
        assertTrue(unauthorized.isEmpty())
        assertEquals(2, authorized.size)
        assertTrue(authorized.first().text.contains("ocultar el pacto"))
    }

    @Test
    fun inheritedPrivateFollowUpAndReplyAreHiddenFromOtherNpc() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, dime algo al oído."),
            ChatMessage(
                role = "assistant", text = "La ruta norte está comprometida.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Azazel", speakerId = "azazel"
            ),
            ChatMessage(role = "user", text = "Azazel, haz lo mismo que antes."),
            ChatMessage(
                role = "assistant", text = "El emisario trabaja para el enemigo.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Azazel", speakerId = "azazel"
            )
        )

        val unauthorized = NarratorHistoryPrivacyFilter.filter(
            messages = messages,
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Belfish")
        )
        val authorized = NarratorHistoryPrivacyFilter.filter(
            messages = messages,
            story = story,
            currentDirectlyAddressedCharacterNames = listOf("Azazel")
        )

        assertFalse(unauthorized.any { it.text.contains("ruta norte") || it.text.contains("emisario") })
        assertEquals(4, authorized.size)
        assertTrue(authorized.any { it.text.contains("emisario trabaja") })
    }

    @Test
    fun storedPrivacyScopeFiltersPrivateTurnsWithoutReplayingHistoricalPresence() {
        val messages = listOf(
            ChatMessage(
                role = "user", text = "Azazel, dime el plan al oído.",
                privateReaders = listOf("Azazel"), sequence = 1L
            ),
            ChatMessage(
                role = "assistant", text = "El ataque será al amanecer.",
                privateReaders = listOf("Azazel"), sequence = 2L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Azazel"
            ),
            ChatMessage(
                role = "user", text = "La guardia debe reforzar la muralla.",
                privateReaders = emptyList(), sequence = 3L
            ),
            ChatMessage(
                role = "assistant", text = "La muralla queda reforzada.",
                privateReaders = emptyList(), sequence = 4L
            )
        )

        val unauthorized = NarratorHistoryPrivacyFilter.filter(
            messages, story, listOf("Belfish")
        )
        val authorized = NarratorHistoryPrivacyFilter.filter(
            messages, story, listOf("Azazel")
        )

        assertEquals(listOf(3L, 4L), unauthorized.map { it.sequence })
        assertEquals(listOf(1L, 2L, 3L, 4L), authorized.map { it.sequence })
    }

    @Test
    fun recoveryProjectionUsesPersistedScopeEvenWhenLegacyInferenceWouldDiffer() {
        val messages = listOf(
            ChatMessage(
                role = "user", text = "No hay intención privada explícita.",
                privateReaders = listOf("Azazel"), sequence = 1L
            ),
            ChatMessage(
                role = "assistant", text = "Contenido reservado.",
                privateReaders = listOf("Azazel"), sequence = 2L
            ),
            ChatMessage(
                role = "user", text = "Intervención pública.",
                privateReaders = emptyList(), sequence = 3L
            )
        )

        val projected = projectOrchestratorRecoveryMessages(messages, story)

        assertEquals(listOf("Alexander", "Azazel"), projected[0].privateReaders)
        assertEquals(listOf("Alexander", "Azazel"), projected[1].privateReaders)
        assertTrue(projected[2].privateReaders.isEmpty())
    }

    @Test
    fun deletingPrivatePromptAlsoRemovesItsReplyButKeepsLaterPublicTurns() {
        val messages = history() + listOf(
            ChatMessage(role = "user", text = "Belfish, ¿qué opinas de la frontera?"),
            ChatMessage(
                role = "assistant", text = "Propongo reforzar la muralla norte.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Belfish", speakerId = "belfish"
            )
        )
        val updated = NarratorHistoryPrivacyFilter.removeRepliesForDeletedUserMessage(
            messages = messages, deletedMessageIndex = 1, story = story
        )
        assertFalse(updated.any { it.text.contains("ruta del norte") })
        assertTrue(updated.any { it.text.contains("Belfish, ¿qué opinas") })
        assertTrue(updated.any { it.text.contains("reforzar la muralla") })
    }

    @Test
    fun deletingStoredPrivatePromptRemovesItsReplyEvenWithoutReconstructablePresence() {
        val messages = listOf(
            ChatMessage(
                role = "user", text = "Azazel, aquello que te dije sigue en pie.",
                privateReaders = listOf("Azazel"), sequence = 1L
            ),
            ChatMessage(
                role = "assistant", text = "El pacto sigue oculto.",
                privateReaders = listOf("Azazel"), sequence = 2L
            ),
            ChatMessage(
                role = "user", text = "Belfish, informa sobre la frontera.",
                privateReaders = emptyList(), sequence = 3L
            )
        )

        val updated = NarratorHistoryPrivacyFilter.removeRepliesForDeletedUserMessage(
            messages, deletedMessageIndex = 0, story = story
        )

        assertEquals(listOf(3L), updated.map { it.sequence })
    }

    @Test
    fun deletingPublicPromptDoesNotDeleteItsAssistantReply() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, informa sobre la frontera."),
            ChatMessage(role = "assistant", text = "La frontera está tranquila."),
            ChatMessage(role = "user", text = "Belfish, ¿qué opinas?")
        )
        val updated = NarratorHistoryPrivacyFilter.removeRepliesForDeletedUserMessage(
            messages = messages, deletedMessageIndex = 0, story = story
        )
        assertTrue(updated.any { it.text.contains("La frontera está tranquila") })
        assertEquals(2, updated.size)
    }

    @Test
    fun orchestratorRecoveryCarriesPrivateScopeAcrossReplyButNotIntoNextPublicTurn() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, dime un secreto al oído para que nadie más lo oiga.", sequence = 1L),
            ChatMessage(
                role = "assistant", text = "El pacto sigue oculto.", sequence = 2L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Azazel", speakerId = "azazel"
            ),
            ChatMessage(role = "user", text = "Belfish, ¿qué opinas de la frontera?", sequence = 3L),
            ChatMessage(
                role = "assistant", text = "Reforzaría el flanco sur.", sequence = 4L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Belfish", speakerId = "belfish"
            )
        )

        val projected = projectOrchestratorRecoveryMessages(messages, story)

        assertEquals(listOf("Alexander", "Azazel"), projected[0].privateReaders)
        assertEquals(listOf("Alexander", "Azazel"), projected[1].privateReaders)
        assertTrue(projected[0].toOrchestratorTranscript().contains("LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO: Alexander, Azazel"))
        assertTrue(projected[1].toOrchestratorTranscript().contains("LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO: Alexander, Azazel"))
        assertTrue(projected[2].privateReaders.isEmpty())
        assertTrue(projected[3].privateReaders.isEmpty())
        assertFalse(projected[3].toOrchestratorTranscript().contains("ALCANCE PRIVADO"))
    }

    @Test
    fun orchestratorRecoveryPreservesInheritedPrivateScopeWhenOriginalPromptIsOutsideBatch() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, dime algo al oído.", sequence = 1L),
            ChatMessage(role = "assistant", text = "El emisario trabaja para el enemigo.", sequence = 2L),
            ChatMessage(role = "user", text = "Azazel, haz lo mismo que antes.", sequence = 3L),
            ChatMessage(
                role = "assistant", text = "El pacto fue sellado bajo la fortaleza.", sequence = 4L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Azazel", speakerId = "azazel"
            )
        )

        val projected = projectOrchestratorRecoveryMessages(messages, story)

        assertEquals(listOf("Alexander", "Azazel"), projected[2].privateReaders)
        assertEquals(listOf("Alexander", "Azazel"), projected[3].privateReaders)
        assertTrue(projected[3].toOrchestratorTranscript().contains("LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO: Alexander, Azazel"))
    }

    @Test
    fun deletingInheritedPrivatePromptAlsoRemovesItsReply() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, dime algo al oído."),
            ChatMessage(role = "assistant", text = "La ruta norte está comprometida."),
            ChatMessage(role = "user", text = "Azazel, haz lo mismo que antes."),
            ChatMessage(role = "assistant", text = "El emisario trabaja para el enemigo."),
            ChatMessage(role = "user", text = "Belfish, ¿qué opinas?")
        )
        val updated = NarratorHistoryPrivacyFilter.removeRepliesForDeletedUserMessage(
            messages = messages, deletedMessageIndex = 2, story = story
        )
        assertFalse(updated.any { it.text.contains("emisario trabaja") })
        assertTrue(updated.any { it.text.contains("La ruta norte") })
        assertTrue(updated.any { it.text.contains("Belfish, ¿qué opinas") })
    }

}
