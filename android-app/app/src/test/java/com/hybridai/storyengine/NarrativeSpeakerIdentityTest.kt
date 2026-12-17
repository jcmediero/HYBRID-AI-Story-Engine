package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeSpeakerIdentityTest {
    @Test
    fun sameSpeakerGetsSameIdentityAcrossMessagesAndNormalization() {
        val first = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Aria")
        val second = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.CHARACTER_DIALOGUE.key, "  ARIA  ")
        assertEquals(first, second)
        assertTrue(first.isNotBlank())
    }

    @Test
    fun identityIsScopedToStoryAndDistinctSpeakersRemainDistinct() {
        val aria = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Aria")
        val ariaInOtherStory = NarrativeSpeakerIdentity.stableId("story-2", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Aria")
        val guard = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Guardia")
        assertNotEquals(aria, ariaInOtherStory)
        assertNotEquals(aria, guard)
    }

    @Test
    fun narratorPersonaKeepsIdentityWhenDisplayNameChanges() {
        val first = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.NARRATOR_CHARACTER.key, "El Cronista")
        val renamed = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.NARRATOR_CHARACTER.key, "La Cronista")
        assertEquals(first, renamed)
    }

    @Test
    fun narratorAsideTargetsHaveDifferentStableIdentities() {
        val player = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.NARRATOR_ASIDE.key, "Al jugador")
        val reader = NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.NARRATOR_ASIDE.key, "Al lector")
        assertNotEquals(player, reader)
    }

    @Test
    fun ordinaryNarrationHasNoSpeakerIdentity() {
        assertEquals("", NarrativeSpeakerIdentity.stableId("story-1", ChatSegmentKind.NARRATION.key, ""))
    }

    @Test
    fun parsedDialogueCarriesStoryScopedSpeakerIdentity() {
        val story = Story(title = "Test", premise = "")
        val segments = splitNarrativeSegments("[[D:Aria]]No pienso marcharme.[[/D]]", story)
        assertEquals(1, segments.size)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, segments.single().kind)
        assertEquals(
            NarrativeSpeakerIdentity.stableId(story.id, ChatSegmentKind.CHARACTER_DIALOGUE.key, "Aria"),
            segments.single().speakerId
        )
    }

    @Test
    fun catalogSpeakersKeepTheirOwnCanonicalIdentityInMultiNpcDialogue() {
        val murray = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "story-1", "Murray", "General", "Veterano de frontera"
        )!!
        val belfish = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "story-1", "Belfish", "Ogra", "Comandante de dos cabezas"
        )!!
        val story = Story(title = "Test", premise = "", id = "story-1", characters = listOf(murray, belfish))
        val segments = splitNarrativeSegments(
            "[[D:Murray]]La frontera resiste.[[/D]] [[D:Belfish]]Los humanos retroceden.[[/D]]",
            story
        )

        assertEquals(listOf("Murray", "Belfish"), segments.map { it.speakerName })
        assertEquals(listOf(murray.id, belfish.id), segments.map { it.speakerId })
        assertNotEquals(segments[0].speakerId, segments[1].speakerId)
    }

    @Test
    fun legacyChatMessagesKeepAnEmptySpeakerIdentity() {
        val legacy = ChatMessage(role = "assistant", text = "La puerta se abre.")
        assertEquals("", legacy.speakerId)
        val player = ChatMessage(role = "user", text = "Entro.")
        assertEquals("", player.speakerId)
    }

}
