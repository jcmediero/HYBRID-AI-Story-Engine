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
            // Explicitly classified messages can be filtered in O(1) each without
            // replaying scene/presence inference over every historical prefix.
            message.privateReaders?.let { storedReaders ->
                val scope = storedReaders.map(::canonicalKey)
                    .filter { it.isNotBlank() }
                    .toSet()
                if (scope.isEmpty()) return@mapIndexedNotNull message
                return@mapIndexedNotNull if (currentReaders == scope) message else null
            }
            if (precedingUserIndex < 0) return@mapIndexedNotNull message

            val privateAction = messages[precedingUserIndex].text
            val hasExplicitPrivateIntent =
                NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(privateAction)
            val resolvedPrivateTargets = if (hasExplicitPrivateIntent) {
                NarratorTurnControlContextBuilder.explicitPrivateInteractionTargetNames(
                    story.characters,
                    privateAction
                )
            } else {
                NarratorTurnControlContextBuilder.privateInteractionTargetNames(
                    characters = story.characters,
                    history = messages.take(precedingUserIndex + 1),
                    currentAction = privateAction,
                    rawCurrentInput = privateAction
                )
            }
            // A follow-up can inherit the private recipient from the preceding private
            // exchange even when this message does not repeat "secret" wording.
            if (!hasExplicitPrivateIntent && resolvedPrivateTargets.isEmpty()) {
                return@mapIndexedNotNull message
            }
            val privateTargets = resolvedPrivateTargets
                .map(::canonicalKey)
                .filter { it.isNotBlank() }
                .toSet()
            val authorized = privateTargets.isNotEmpty() && currentReaders == privateTargets
            when {
                message.role == "user" && authorized -> message
                message.role == "user" -> null
                message.role == "assistant" && authorized -> message
                message.role == "assistant" -> null
                else -> message
            }
        }
    }

    /**
     * When a private prompt is deleted on its own, its assistant reply must not
     * become an apparently public orphan in the remaining history.
     */
    fun removeRepliesForDeletedUserMessage(
        messages: List<ChatMessage>,
        deletedMessageIndex: Int,
        story: Story
    ): List<ChatMessage> {
        val deleted = messages.getOrNull(deletedMessageIndex) ?: return messages
        val privateTargets = if (deleted.role == "user") {
            deleted.privateReaders ?: NarratorTurnControlContextBuilder.privateInteractionTargetNames(
                characters = story.characters,
                history = messages.subList(0, deletedMessageIndex + 1),
                currentAction = deleted.text,
                rawCurrentInput = deleted.text
            )
        } else {
            emptyList()
        }
        if (deleted.role != "user" ||
            (!NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(deleted.text) && privateTargets.isEmpty())
        ) {
            return messages.filterIndexed { index, _ -> index != deletedMessageIndex }
        }
        var endOfTurn = deletedMessageIndex + 1
        while (endOfTurn < messages.size && messages[endOfTurn].role != "user") {
            endOfTurn++
        }
        return messages.filterIndexed { index, _ ->
            index != deletedMessageIndex && (index <= deletedMessageIndex || index >= endOfTurn)
        }
    }

    private fun canonicalKey(name: String): String =
        StoryCharacterCatalog.normalizeName(name)
}
