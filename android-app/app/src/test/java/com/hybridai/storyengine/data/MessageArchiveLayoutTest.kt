package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageArchiveLayoutTest {
    private fun history(count: Int): List<ChatMessage> =
        (1..count).map { sequence ->
            ChatMessage(
                id = "message-$sequence",
                role = if (sequence % 2 == 0) "assistant" else "user",
                text = "text-$sequence",
                sequence = sequence.toLong()
            )
        }

    @Test
    fun partitionsHistoryIntoBoundedChunksWithoutChangingOrder() {
        val chunks = MessageArchiveLayout.partition(history(65))

        assertEquals(listOf(30, 30, 5), chunks.map { it.size })
        assertEquals((1L..65L).toList(), chunks.flatten().map { it.sequence })
    }

    @Test
    fun latestPageContainsNewestThirtyMessagesInChronologicalOrder() {
        val page = MessageArchiveLayout.latestPage(history(65))

        assertEquals((36L..65L).toList(), page.messages.map { it.sequence })
        assertTrue(page.hasOlder)
        assertEquals(36L, page.oldestSequence)
        assertEquals(65, page.totalCount)
    }

    @Test
    fun pageBeforeReturnsImmediatelyPreviousPageAndPreservesOrder() {
        val messages = history(65)
        val newest = MessageArchiveLayout.latestPage(messages)
        val previous = MessageArchiveLayout.pageBefore(messages, newest.oldestSequence!!)

        assertEquals((6L..35L).toList(), previous.messages.map { it.sequence })
        assertTrue(previous.hasOlder)
        assertEquals(6L, previous.oldestSequence)
        assertEquals(65, previous.totalCount)
    }

    @Test
    fun finalOlderPageCanContainFewerThanThirtyMessages() {
        val page = MessageArchiveLayout.pageBefore(history(65), beforeSequence = 6L)

        assertEquals((1L..5L).toList(), page.messages.map { it.sequence })
        assertFalse(page.hasOlder)
        assertEquals(1L, page.oldestSequence)
    }

    @Test
    fun exactThirtyMessageBoundaryDoesNotInventAnOlderPage() {
        val page = MessageArchiveLayout.latestPage(history(30))

        assertEquals((1L..30L).toList(), page.messages.map { it.sequence })
        assertFalse(page.hasOlder)
    }

    @Test
    fun emptyHistoryProducesAnEmptyPage() {
        val page = MessageArchiveLayout.latestPage(emptyList())

        assertTrue(page.messages.isEmpty())
        assertFalse(page.hasOlder)
        assertNull(page.oldestSequence)
        assertEquals(0, page.totalCount)
    }

    @Test
    fun manifestRoundTripsWithOrderedChunkReferences() {
        val manifest = MessageArchiveManifest(
            archiveId = "archive-1",
            chunkIds = listOf("chunk-a", "chunk-b", "chunk-c"),
            messageCount = 65,
            nextSequence = 65L
        )

        assertEquals(manifest, MessageArchiveManifest.decode(manifest.encode()))
    }

    @Test
    fun manifestRejectsDuplicateChunkReferences() {
        assertThrows(IllegalArgumentException::class.java) {
            MessageArchiveManifest(
                archiveId = "archive-1",
                chunkIds = listOf("chunk-a", "chunk-a"),
                messageCount = 60,
                nextSequence = 60L
            )
        }
    }

    @Test
    fun validationRejectsIncompleteManifestOrChunkContent() {
        val manifest = MessageArchiveManifest(
            archiveId = "archive-1",
            chunkIds = listOf("chunk-a", "chunk-b"),
            messageCount = 60,
            nextSequence = 60L
        )

        assertThrows(IllegalArgumentException::class.java) {
            MessageArchiveLayout.validateChunks(
                manifest,
                chunks = listOf(history(30), history(29).mapIndexed { index, message ->
                    message.copy(sequence = index + 31L)
                })
            )
        }
    }

    @Test
    fun validationAcceptsVerifiedChronologicalChunks() {
        val messages = history(65)
        val chunks = MessageArchiveLayout.partition(messages)
        val manifest = MessageArchiveManifest(
            archiveId = "archive-1",
            chunkIds = listOf("chunk-a", "chunk-b", "chunk-c"),
            messageCount = 65,
            nextSequence = 65L
        )

        assertEquals(messages, MessageArchiveLayout.validateChunks(manifest, chunks))
    }
}
