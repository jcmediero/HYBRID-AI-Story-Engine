package com.hybridai.storyengine.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryCharacterDiscoveryTest {
    private val story = Story(
        title = "Test",
        premise = "",
        id = "story-1",
        characterName = "Alexander",
        characters = listOf(
            StoryCharacterCatalog.create("story-1", "Azazel", "General orco")!!
                .copy(aliases = listOf("Az"))
        )
    )

    private fun candidate(name: String = "Liana", aliases: List<String> = emptyList()) =
        """{"character_candidates":[{"name":"$name","aliases":${JSONArray(aliases)},"description":"Consejera recién presentada","source_sequence":2,"evidence":"Liana entra en la sala."}]}"""

    private val source = listOf(
        RecoveryMessage(1L, "user", "Presenta a alguien nuevo."),
        RecoveryMessage(2L, "assistant", "Liana entra en la sala.", segmentKind = ChatSegmentKind.NARRATION.key)
    )

    @Test
    fun createsEvidenceBackedNpcAsProvisionalAndIsIdempotent() {
        val once = StoryCharacterDiscovery.apply(story, candidate(), source)
        val twice = StoryCharacterDiscovery.apply(once, candidate(), source)
        assertEquals(2, once.characters.size)
        assertEquals(once.characters, twice.characters)
        val created = once.characters.last()
        assertEquals("Liana", created.name)
        assertTrue(created.isProvisional)
        assertEquals(2L, created.discoverySequence)
        assertEquals("Liana entra en la sala.", created.discoveryEvidence)
    }

    @Test
    fun resolvesAnExistingAliasWithoutCreatingAnotherCharacter() {
        val raw = candidate(name = "Az", aliases = listOf("Azazel"))
            .replace("Liana entra en la sala.", "Az entra en la sala.")
        val updated = StoryCharacterDiscovery.apply(story, raw, listOf(
            RecoveryMessage(2L, "assistant", "Az entra en la sala.", segmentKind = ChatSegmentKind.NARRATION.key)
        ))
        assertEquals(1, updated.characters.size)
        assertEquals("Azazel", updated.characters.single().name)
    }

    @Test
    fun neverCreatesThePlayerCharacterOrACharacterFromPrivateEvidence() {
        val protagonist = StoryCharacterDiscovery.apply(story, candidate("Alexander"), source)
        val privateSource = source.map { it.copy(privateReaders = listOf("Azazel")) }
        val private = StoryCharacterDiscovery.apply(story, candidate(), privateSource)
        assertEquals(1, protagonist.characters.size)
        assertEquals(1, private.characters.size)
    }

    @Test
    fun doesNotCreateACharacterFromAnIncidentalPlayerMention() {
        val mentionOnly = listOf(
            RecoveryMessage(2L, "user", "¿Liana podría ser la reina?")
        )
        val raw = candidate().replace("Liana entra en la sala.", "¿Liana podría ser la reina?")
        val unchanged = StoryCharacterDiscovery.apply(story, raw, mentionOnly)
        assertEquals(1, unchanged.characters.size)
    }

    @Test
    fun aliasEvidenceCanResolveTheExistingCanonicalCharacterWithoutDuplication() {
        val raw = candidate(name = "General Az", aliases = listOf("Azazel"))
            .replace("Liana entra en la sala.", "General Az entra en la sala.")
        val updated = StoryCharacterDiscovery.apply(story, raw, listOf(
            RecoveryMessage(2L, "assistant", "General Az entra en la sala.", segmentKind = ChatSegmentKind.NARRATION.key)
        ))
        assertEquals(1, updated.characters.size)
        assertEquals("Azazel", updated.characters.single().name)
        assertTrue(updated.characters.single().aliases.contains("General Az"))
    }

    @Test
    fun accentVariantsResolveToTheExistingCanonicalIdentity() {
        val accented = Story(
            title = "Test",
            premise = "",
            id = "story-1",
            characterName = "Alexander",
            characters = listOf(StoryCharacterCatalog.create("story-1", "Lía")!!)
        )
        val raw = candidate(name = "Lia").replace("Liana entra en la sala.", "Lia entra en la sala.")
        val updated = StoryCharacterDiscovery.apply(accented, raw, listOf(
            RecoveryMessage(2L, "assistant", "Lia entra en la sala.", segmentKind = ChatSegmentKind.NARRATION.key)
        ))
        assertEquals(1, updated.characters.size)
        assertEquals("Lía", updated.characters.single().name)
        assertTrue(updated.characters.single().aliases.contains("Lia"))
    }

    @Test
    fun rejectsEvidenceThatDoesNotOccurInTheReferencedSourceMessage() {
        val raw = candidate().replace("Liana entra en la sala.", "Liana es la reina.")
        val unchanged = StoryCharacterDiscovery.apply(story, raw, source)
        assertEquals(1, unchanged.characters.size)
        assertFalse(unchanged.characters.any { it.name == "Liana" })
    }
}
