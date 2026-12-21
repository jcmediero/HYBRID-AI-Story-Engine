package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacterCatalog

/**
 * Projects private NPC turns into a turn-specific history view.
 *
 * The canonical archive is never modified. Every assistant segment produced
 * in a private turn is withheld unless the current turn addresses exactly the
 * same recipient set. This deliberately fails closed, including for untyped
 * narration that might accidentally repeat the whispered content.
 */
internal object NarratorHistoryPrivacyFilter {
    fun filter(
        messages: List<ChatMessage>,
        story: Story,
        currentDirectlyAddressedCharacterNames: List<String>
    ): List<ChatMessage> {
        if (messages.isEmpty() || story.characters.isEmpty()) return messages

        val currentReaders = currentDirectlyAddressedCharacterNames
            .map(::canonicalKey)
            .filter { it.isNotBlank() }
            .toSet()

        var precedingUserIndex = -1
        return messages.mapNotNull { message ->
            if (message.role == "user") precedingUserIndex = messages.indexOf(message)
            if (message.role != "assistant") return@mapNotNull message
            if (precedingUserIndex < 0) return@mapNotNull message

            val privateAction = messages[precedingUserIndex].text
            if (!NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(privateAction)) {
                return@mapNotNull message
            }

            val privateTargets = NarratorTurnControlContextBuilder
                .explicitPrivateInteractionTargetNames(story.characters, privateAction)
                .map(::canonicalKey)
                .filter { it.isNotBlank() }
                .toSet()
            if (privateTargets.isEmpty() || currentReaders == privateTargets) {
                message
            } else {
                null
            }
        }
    }

    private fun canonicalKey(name: String): String =
        StoryCharacterCatalog.normalizeName(name)
}
