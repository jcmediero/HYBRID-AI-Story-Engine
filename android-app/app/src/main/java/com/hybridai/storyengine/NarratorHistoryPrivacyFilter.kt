package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.StoryMemoryBlock

/**
 * Projects private NPC dialogue into a turn-specific history view.
 *
 * The canonical archive is never modified. A whispered reply is visible to the
 * Narrator only when the current turn addresses exactly the same recipient set.
 * Failing closed is intentional: an ambiguous or group address must not expose
 * one NPC's private conversation to another NPC in the shared model context.
 */
internal object NarratorHistoryPrivacyFilter {
    fun filter(
        messages: List<ChatMessage>,
        story: Story,
        currentDirectlyAddressedCharacterNames: List<String>,
        worldEventBlocks: List<StoryMemoryBlock> = emptyList()
    ): List<ChatMessage> {
        if (messages.isEmpty() || story.characters.isEmpty()) return messages

        val currentReaders = currentDirectlyAddressedCharacterNames
            .map(::canonicalKey)
            .filter { it.isNotBlank() }
            .toSet()

        return messages.mapIndexedNotNull { index, message ->
            if (message.role != "assistant") return@mapIndexedNotNull message

            val precedingUserIndex = messages.subList(0, index).indexOfLast { it.role == "user" }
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
            if (privateTargets.isEmpty()) return@mapIndexedNotNull message

            val privateDialogue = when {
                message.segmentKind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                    message.speakerName.isNotBlank() -> {
                    val speaker = story.characters.firstOrNull { it.id == message.speakerId }?.name
                        ?: message.speakerName
                    if (canonicalKey(speaker) in privateTargets) listOf(speaker) else emptyList()
                }
                message.segmentKind == ChatSegmentKind.NARRATION.key -> {
                    splitNarrativeSegments(message.text, story)
                        .filter { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key }
                        .mapNotNull { it.speakerName.takeIf(String::isNotBlank) }
                        .filter { canonicalKey(it) in privateTargets }
                }
                else -> emptyList()
            }
            if (privateDialogue.isEmpty()) return@mapIndexedNotNull message

            // Do not leak a private reply into a turn shared with any additional NPC.
            if (currentReaders == privateTargets) return@mapIndexedNotNull message

            if (message.segmentKind != ChatSegmentKind.NARRATION.key) {
                return@mapIndexedNotNull null
            }

            // Legacy combined messages can contain both public and private dialogue.
            // Rebuild only their public segments; never mutate the stored source message.
            val retainedSegments = splitNarrativeSegments(message.text, story).filterNot { segment ->
                segment.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                    segment.speakerName.isNotBlank() &&
                    canonicalKey(segment.speakerName) in privateTargets
            }
            if (retainedSegments.isEmpty()) {
                null
            } else {
                val visibleText = retainedSegments.joinToString("\n") { segment ->
                    if (segment.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key && segment.speakerName.isNotBlank()) {
                        "[[D:${segment.speakerName}]]${segment.text}[[/D]]"
                    } else {
                        segment.text
                    }
                }
                message.copy(text = visibleText)
            }
        }
    }

    private fun canonicalKey(name: String): String =
        StoryCharacterCatalog.normalizeName(name)
}
