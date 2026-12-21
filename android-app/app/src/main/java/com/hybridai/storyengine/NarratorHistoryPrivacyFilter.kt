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
        return messages.mapIndexedNotNull { index, message ->
            if (message.role == "user") precedingUserIndex = index
            if (message.role != "assistant") return@mapIndexedNotNull message
            if (precedingUserIndex < 0) return@mapIndexedNotNull message

            val privateAction = messages[precedingUserIndex].text
            if (!NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(privateAction)) {
                return@mapIndexedNotNull message
            }

            val privateTargets = NarratorTurnControlContextBuilder
                .explicitPrivateInteractionTargetNames(story.characters, privateAction)
                .map(::canonicalKey)
                .filter { it.isNotBlank() }
                .toSet()
            if (privateTargets.isNotEmpty() && currentReaders == privateTargets) {
                message
            } else {
                null
            }
        }
    }

    private fun canonicalKey(name: String): String =
        StoryCharacterCatalog.normalizeName(name)
}
