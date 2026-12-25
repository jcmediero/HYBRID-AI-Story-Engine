package com.hybridai.storyengine

import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.StoryCharacterJson
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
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

    @Test
    fun strictDecoderRejectsNonStringCharacterIdsAndNames() {
        val malformedRecords = listOf(
            org.json.JSONObject().put("id", 42).put("name", "Aria"),
            org.json.JSONObject().put("id", "valid-id").put("name", org.json.JSONObject())
        )
        malformedRecords.forEach { record ->
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                StoryCharacterJson.decodeStrict(JSONArray().put(record))
            }
        }
    }

    @Test
    fun strictDecoderRejectsNonStringAliases() {
        val record = org.json.JSONObject()
            .put("id", "valid-id")
            .put("name", "Aria")
            .put("aliases", JSONArray().put(42))

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(JSONArray().put(record))
        }
    }

    @Test
    fun strictDecoderRejectsNullCharacterIdentityFields() {
        val record = org.json.JSONObject()
            .put("id", org.json.JSONObject.NULL)
            .put("name", "Aria")

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(JSONArray().put(record))
        }
    }

    @Test
    fun creatingSameNameAfterRenameCannotOverwriteExistingCharacter() {
        val story = Story(title = "Test", premise = "")
        val original = StoryCharacterCatalog.create(story.id, "Ana")!!
        val registered = StoryCharacterCatalog.upsert(story, original).story!!
        val renamed = StoryCharacterCatalog.upsert(
            registered,
            original.copy(name = "Beatriz")
        ).story!!

        val newAna = StoryCharacterCatalog.createNew(renamed, "Ana")!!
        assertFalse(newAna.id == original.id)
        val result = StoryCharacterCatalog.upsert(renamed, newAna)

        assertFalse(result.accepted)
        assertEquals(
            StoryCharacterCatalog.Rejection.NAME_OR_ALIAS_ALREADY_CLAIMED,
            result.rejection
        )
        assertEquals("Beatriz", renamed.characters.single().name)
        assertEquals(listOf("Ana"), renamed.characters.single().aliases)
    }

    @Test
    fun registeringPreviouslyUncataloguedSpeakerPreservesItsStableId() {
        val story = Story(title = "Test", premise = "")
        val oldLine = splitNarrativeSegments("[[D:Ana]]Hola.[[/D]]", story).single()
        assertTrue(oldLine.speakerId.isNotBlank())

        val candidate = StoryCharacterCatalog.createNew(story, "Ana")!!
        assertEquals(oldLine.speakerId, candidate.id)

        val registered = StoryCharacterCatalog.upsert(story, candidate).story!!
        val newLine = splitNarrativeSegments("[[D:Ana]]Aquí estoy.[[/D]]", registered).single()
        assertEquals(oldLine.speakerId, newLine.speakerId)
    }

    @Test
    fun createNewUsesFreshIdentityOnlyWhenLegacyIdentityIsAlreadyOwned() {
        val story = Story(title = "Test", premise = "")
        val first = StoryCharacterCatalog.createNew(story, "Ana")!!
        val registered = StoryCharacterCatalog.upsert(story, first).story!!

        val second = StoryCharacterCatalog.createNew(registered, "Ana")!!
        assertFalse(first.id == second.id)
        val result = StoryCharacterCatalog.upsert(registered, second)
        assertFalse(result.accepted)
        assertEquals("Ana", registered.characters.single().name)
    }

    @Test
    fun speakerIdentityRemainsStableWhenFormerAliasIsReleasedAndNameIsReused() {
        val story = Story(title = "Test", premise = "")
        val ana = StoryCharacterCatalog.create(story.id, "Ana")!!
        val registeredAna = StoryCharacterCatalog.upsert(story, ana).story!!
        val renamed = StoryCharacterCatalog.upsert(
            registeredAna,
            ana.copy(name = "Beatriz")
        ).story!!
        assertEquals(listOf("Ana"), renamed.characters.single().aliases)

        val withoutFormerAlias = StoryCharacterCatalog.upsert(
            renamed,
            renamed.characters.single().copy(aliases = emptyList())
        ).story!!
        assertTrue(StoryCharacterCatalog.resolveId(withoutFormerAlias, "Ana") == null)

        val beforeRegistration = splitNarrativeSegments(
            "[[D:Ana]]He vuelto.[[/D]]",
            withoutFormerAlias
        ).single()
        assertNotEquals(ana.id, beforeRegistration.speakerId)
        assertEquals(
            beforeRegistration.speakerId,
            StoryCharacterCatalog.createNew(withoutFormerAlias, "Ana")!!.id
        )

        val newAna = StoryCharacterCatalog.createNew(withoutFormerAlias, "Ana")!!
        val registeredNewAna = StoryCharacterCatalog.upsert(withoutFormerAlias, newAna)
        assertTrue(registeredNewAna.accepted)
        val afterRegistration = splitNarrativeSegments(
            "[[D:Ana]]Esta vez me quedaré.[[/D]]",
            registeredNewAna.story!!
        ).single()
        assertEquals(beforeRegistration.speakerId, afterRegistration.speakerId)
        assertEquals("Beatriz", registeredNewAna.story!!.characters.first { it.id == ana.id }.name)
        assertEquals(newAna.id, registeredNewAna.story!!.characters.first { it.name == "Ana" }.id)
    }

}
