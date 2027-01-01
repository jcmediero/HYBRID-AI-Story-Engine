package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.RecoveryMessage
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacter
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
    fun followUpAskingRecipientToRecallConfidedMessageKeepsPrivateAudience() {
        val history = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, ven. Quiero que mantengas en secreto esto que voy a decir.",
                sequence = 1L
            ),
            ChatMessage(
                role = "assistant",
                text = "Entendido, señor.",
                sequence = 2L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Azazel"
            )
        )

        val targets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = story.characters,
            history = history,
            currentAction = "Azazel, ¿recuerdas el mensaje que te confié?",
            rawCurrentInput = "Azazel, ¿recuerdas el mensaje que te confié?"
        )

        assertEquals(listOf("Azazel"), targets)
    }

    @Test
    fun unrelatedNpcDoesNotInheritAnotherCharactersPrivateAudience() {
        val history = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, dime algo al oído.",
                sequence = 1L
            ),
            ChatMessage(
                role = "assistant",
                text = "La ruta norte está comprometida.",
                sequence = 2L,
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
                speakerName = "Azazel"
            )
        )

        val targets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = story.characters,
            history = history,
            currentAction = "Belfish, ¿qué opinas de la frontera?",
            rawCurrentInput = "Belfish, ¿qué opinas de la frontera?"
        )

        assertTrue(targets.isEmpty())
    }

    @Test
    fun recoveryPlayerInstructionsRequireExactCurrentAndPendingAudienceMatch() {
        val publicPending = listOf(
            RecoveryMessage(1L, "user", "public", privateReaders = emptyList())
        )
        val privatePending = listOf(
            RecoveryMessage(2L, "user", "secret", privateReaders = listOf("Alexander", "Azazel"))
        )

        assertTrue(shouldIncludePlayerInstructionsForRecoveryBatch(publicPending, emptyList(), "Alexander"))
        assertTrue(shouldIncludePlayerInstructionsForRecoveryBatch(privatePending, listOf("Azazel"), "Alexander"))
        assertFalse(shouldIncludePlayerInstructionsForRecoveryBatch(privatePending, listOf("Belfish"), "Alexander"))
        assertFalse(shouldIncludePlayerInstructionsForRecoveryBatch(privatePending, emptyList(), "Alexander"))
        assertFalse(shouldIncludePlayerInstructionsForRecoveryBatch(publicPending, null, "Alexander"))
    }

    @Test
    fun orchestratorProjectionCarriesStoredAndLegacyPrivateScopesWithoutMutation() {
        val messages = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, dime algo al oído.",
                sequence = 1L,
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "assistant",
                text = "La ruta norte está comprometida.",
                sequence = 2L
            ),
            ChatMessage(
                role = "user",
                text = "Belfish, ¿qué opinas de la frontera?",
                sequence = 3L,
                privateReaders = emptyList()
            ),
            ChatMessage(
                role = "assistant",
                text = "La muralla está reforzada.",
                sequence = 4L
            )
        )

        val projected = projectOrchestratorRecoveryMessages(messages, story)

        assertEquals(listOf("Alexander", "Azazel"), projected[0].privateReaders)
        assertEquals(listOf("Alexander", "Azazel"), projected[1].privateReaders)
        assertTrue(projected[2].privateReaders.isEmpty())
        assertTrue(projected[3].privateReaders.isEmpty())
        assertEquals(null, messages[1].privateReaders)
    }

    @Test
    fun emptyCharacterCatalogDoesNotExposeExplicitlyPrivateStoredMessages() {
        val noCharacters = story.copy(characters = emptyList())
        val messages = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, dime algo al oído.",
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "assistant",
                text = "La ruta norte está comprometida.",
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "user",
                text = "La muralla está reforzada.",
                privateReaders = emptyList()
            ),
            ChatMessage(
                role = "assistant",
                text = "Los guardias han terminado.",
                privateReaders = emptyList()
            )
        )

        val filtered = NarratorHistoryPrivacyFilter.filter(messages, noCharacters, emptyList())

        assertEquals(
            listOf("La muralla está reforzada.", "Los guardias han terminado."),
            filtered.map { it.text }
        )
    }

    @Test
    fun orchestratorProjectionRejectsPrivateLegacyMessagesWithoutResolvableRecipient() {
        val noCharacters = story.copy(characters = emptyList())
        val messages = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, dime algo al oído.",
                sequence = 1L
            )
        )

        try {
            projectOrchestratorRecoveryMessages(messages, noCharacters)
            throw AssertionError("Expected unresolved private audience rejection")
        } catch (_: IllegalArgumentException) {
            // Expected: unresolved private content must not be reclassified as public.
        }

        val explicitlyMarkedPublic = messages.map { it.copy(privateReaders = emptyList()) }
        try {
            projectOrchestratorRecoveryMessages(explicitlyMarkedPublic, noCharacters)
            throw AssertionError("An explicit whisper must not be downgraded to public.")
        } catch (_: IllegalArgumentException) {
            // Explicit private intent takes precedence over an empty legacy/public marker.
        }
    }

    @Test
    fun emptyCharacterCatalogFailsClosedForLegacyExplicitWhispers() {
        val noCharacters = story.copy(characters = emptyList())
        val messages = listOf(
            ChatMessage(role = "user", text = "Azazel, dime algo al oído."),
            ChatMessage(role = "assistant", text = "La ruta norte está comprometida.")
        )

        val filtered = NarratorHistoryPrivacyFilter.filter(messages, noCharacters, emptyList())

        assertTrue(filtered.isEmpty())
    }

    @Test
    fun persistedPrivateReadersAreAuthoritativeAndEmptyScopeIsPublic() {
        val messages = listOf(
            ChatMessage(
                role = "user",
                text = "Texto histórico reservado.",
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "assistant",
                text = "Respuesta reservada.",
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "user",
                text = "Intervención pública.",
                privateReaders = emptyList()
            ),
            ChatMessage(
                role = "assistant",
                text = "Respuesta pública.",
                privateReaders = emptyList()
            )
        )

        val unauthorized = NarratorHistoryPrivacyFilter.filter(
            messages, story, listOf("Belfish")
        )
        val authorized = NarratorHistoryPrivacyFilter.filter(
            messages, story, listOf("Azazel")
        )

        assertEquals(listOf("Intervención pública.", "Respuesta pública."), unauthorized.map { it.text })
        assertEquals(messages, authorized)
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
