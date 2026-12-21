package com.hybridai.storyengine

import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.StoryCharacterJson
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryCharacterCatalogTest {
    @Test
    fun firstCatalogIdentityMatchesLegacySpeakerIdentity() {
        val story = Story(title = "Test", premise = "")
        val character = StoryCharacterCatalog.create(story.id, "Aria")
        assertNotNull(character)
        assertEquals(
            NarrativeSpeakerIdentity.stableId(story.id, "character_dialogue", "Aria"),
            character!!.id
        )
    }

    @Test
    fun renamePreservesIdAndAddsPreviousNameAsAlias() {
        val story = Story(title = "Test", premise = "")
        val original = StoryCharacterCatalog.create(story.id, "Aria")!!
        val created = StoryCharacterCatalog.upsert(story, original)
        assertTrue(created.accepted)
        val current = created.story!!
        val renamed = StoryCharacterCatalog.upsert(current, original.copy(name = "Ariadna"))
        assertTrue(renamed.accepted)
        val character = renamed.story!!.characters.single()
        assertEquals(original.id, character.id)
        assertEquals(listOf("Aria"), character.aliases)
        assertEquals(original.id, StoryCharacterCatalog.resolveId(renamed.story, "ARIA"))
        assertEquals(original.id, StoryCharacterCatalog.resolveId(renamed.story, "Ariadna"))
    }

    @Test
    fun normalizedDuplicateNamesAndAliasesAreRejected() {
        val story = Story(title = "Test", premise = "")
        val aria = StoryCharacterCatalog.create(story.id, "Aria")!!
        val withAria = StoryCharacterCatalog.upsert(story, aria).story!!
        val duplicate = StoryCharacterCatalog.create(story.id, "  ARIA  ")!!.copy(id = "different-character-id")
        val result = StoryCharacterCatalog.upsert(withAria, duplicate)
        assertFalse(result.accepted)
        assertEquals(
            StoryCharacterCatalog.Rejection.NAME_OR_ALIAS_ALREADY_CLAIMED,
            result.rejection
        )
    }

    @Test
    fun updatingTheSameCharacterIdDoesNotCreateDuplicateRecords() {
        val story = Story(title = "Test", premise = "")
        val aria = StoryCharacterCatalog.create(story.id, "Aria")!!
        val first = StoryCharacterCatalog.upsert(story, aria).story!!
        val updated = StoryCharacterCatalog.upsert(first, aria.copy(description = "Updated")).story!!
        assertEquals(1, updated.characters.size)
        assertEquals("Updated", updated.characters.single().description)
        assertEquals(aria.id, updated.characters.single().id)
    }

    @Test
    fun aliasesCannotStealAnotherCharactersCanonicalName() {
        val story = Story(title = "Test", premise = "")
        val aria = StoryCharacterCatalog.create(story.id, "Aria")!!
        val bram = StoryCharacterCatalog.create(story.id, "Bram")!!
        val withBoth = StoryCharacterCatalog.upsert(
            StoryCharacterCatalog.upsert(story, aria).story!!,
            bram
        ).story!!
        val conflict = StoryCharacterCatalog.upsert(
            withBoth,
            aria.copy(aliases = listOf("Bram"))
        )
        assertFalse(conflict.accepted)
        assertEquals(
            StoryCharacterCatalog.Rejection.NAME_OR_ALIAS_ALREADY_CLAIMED,
            conflict.rejection
        )
    }

    @Test
    fun blankNamesAreRejectedAndRemovalDoesNotAffectOtherRecords() {
        val story = Story(title = "Test", premise = "")
        val aria = StoryCharacterCatalog.create(story.id, "Aria")!!
        val bram = StoryCharacterCatalog.create(story.id, "Bram")!!
        val withBoth = StoryCharacterCatalog.upsert(
            StoryCharacterCatalog.upsert(story, aria).story!!,
            bram
        ).story!!
        assertEquals(
            StoryCharacterCatalog.Rejection.BLANK_NAME,
            StoryCharacterCatalog.upsert(withBoth, bram.copy(name = "   ")).rejection
        )
        val remaining = StoryCharacterCatalog.remove(withBoth, aria.id)
        assertEquals(listOf(bram.id), remaining.characters.map { it.id })
    }

    @Test
    fun legacyStoriesWithoutCharacterArrayDecodeAsEmpty() {
        assertTrue(StoryCharacterJson.decode(null).isEmpty())
    }

    @Test
    fun characterJsonRoundTripPreservesAliasesAndPortraitReference() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Aria", "Guardiana", "Heredera del norte"
        )!!.copy(aliases = listOf("La guardiana"), portraitRef = "portrait-local-7")
        val decoded = StoryCharacterJson.decode(StoryCharacterJson.encode(listOf(character)))
        assertEquals(listOf(character), decoded)
    }

    @Test
    fun voiceProfileSurvivesCharacterJsonRoundTripAndLegacyRecordsDefaultToEmpty() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Murray", "General pragmático", "Veterano de frontera",
            "Frases breves, vocabulario militar y respuestas prácticas; humor seco, sin metáforas."
        )!!
        val decoded = StoryCharacterJson.decode(StoryCharacterJson.encode(listOf(character))).single()
        assertEquals(character.voice, decoded.voice)

        val legacy = StoryCharacterJson.decode(
            JSONArray().put(org.json.JSONObject().put("id", "legacy").put("name", "Liana"))
        ).single()
        assertEquals("", legacy.voice)
    }

    @Test
    fun provisionalDiscoveryMetadataSurvivesJsonRoundTripAndLegacyDefaultsStayConfirmed() {
        val discovered = StoryCharacterCatalog.create("story-1", "Liana")!!.copy(
            isProvisional = true,
            discoveryEvidence = "Liana entra en la sala.",
            discoverySequence = 42L
        )
        val decoded = StoryCharacterJson.decode(StoryCharacterJson.encode(listOf(discovered))).single()
        assertEquals(discovered, decoded)

        val legacy = StoryCharacterJson.decode(
            JSONArray().put(org.json.JSONObject().put("id", "old").put("name", "Old NPC"))
        ).single()
        assertFalse(legacy.isProvisional)
        assertEquals("", legacy.discoveryEvidence)
        assertEquals(0L, legacy.discoverySequence)
    }

    @Test
    fun malformedCharacterEntriesAreSkippedWithoutDroppingValidRecords() {
        val array = JSONArray()
            .put(org.json.JSONObject().put("id", "").put("name", "Sin ID"))
            .put(org.json.JSONObject().put("id", "valid-id").put("name", "Aria"))
            .put("invalid")
        val decoded = StoryCharacterJson.decode(array)
        assertEquals(1, decoded.size)
        assertEquals("valid-id", decoded.single().id)
    }
    @Test
    fun renamedCharacterAliasKeepsSpeakerIdOnNewAndHistoricalDialogue() {
        val story = Story(title = "Test", premise = "")
        val original = StoryCharacterCatalog.create(story.id, "Aria")!!
        val registered = StoryCharacterCatalog.upsert(story, original).story!!
        val renamed = StoryCharacterCatalog.upsert(
            registered,
            original.copy(name = "Ariadna")
        ).story!!
        val oldLine = splitNarrativeSegments("[[D:Aria]]Estoy aquí.[[/D]]", renamed).single()
        val newLine = splitNarrativeSegments("[[D:Ariadna]]He vuelto.[[/D]]", renamed).single()
        assertEquals(original.id, oldLine.speakerId)
        assertEquals(original.id, newLine.speakerId)
    }

    @Test
    fun blankStableIdsAreRejected() {
        val story = Story(title = "Test", premise = "")
        val invalid = com.hybridai.storyengine.data.StoryCharacter(id = "", name = "Aria")
        assertEquals(
            StoryCharacterCatalog.Rejection.INVALID_ID,
            StoryCharacterCatalog.upsert(story, invalid).rejection
        )
    }

    @Test
    fun decoderSkipsDuplicateIdsAndConflictingNames() {
        val array = JSONArray()
            .put(org.json.JSONObject().put("id", "id-1").put("name", "Aria"))
            .put(org.json.JSONObject().put("id", "id-1").put("name", "Bram"))
            .put(org.json.JSONObject().put("id", "id-3").put("name", "ARIA"))
            .put(org.json.JSONObject().put("id", "id-4").put("name", "Cora"))
        val decoded = StoryCharacterJson.decode(array)
        assertEquals(listOf("Aria", "Cora"), decoded.map { it.name })
    }

}
