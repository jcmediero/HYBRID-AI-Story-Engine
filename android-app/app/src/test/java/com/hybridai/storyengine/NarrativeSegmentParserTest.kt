package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeSegmentParserTest {
    @Test
    fun unmarkedTextRemainsNarrationAndNativeBoundariesRemainSeparate() {
        val parts = splitNarrativeSegments("El bosque calló.\u001eHYBRID_SEGMENT\u001eLa puerta se abrió.")
        assertEquals(2, parts.size)
        assertTrue(parts.all { it.kind == ChatSegmentKind.NARRATION.key })
        assertEquals("El bosque calló.", parts[0].text)
        assertEquals("La puerta se abrió.", parts[1].text)
    }

    @Test
    fun characterDialogueGetsSpeakerMetadataAndCleanVisibleText() {
        val parts = splitNarrativeSegments("La taberna quedó en silencio. [[D:Aria]]No pienso marcharme.[[/D]] La lluvia arreció.")
        assertEquals(3, parts.size)
        assertEquals(ChatSegmentKind.NARRATION.key, parts[0].kind)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts[1].kind)
        assertEquals("Aria", parts[1].speakerName)
        assertEquals("No pienso marcharme.", parts[1].text)
        assertEquals(ChatSegmentKind.NARRATION.key, parts[2].kind)
        assertFalse(parts.any { it.text.contains("[[") || it.text.contains("[[/") })
    }

    @Test
    fun fourthWallAsideIsTypedOnlyWhenTheStoryAllowsIt() {
        val raw = "El viento cambió. [[A:PLAYER]]Eso ha sido una pésima idea.[[/A]]"
        val blocked = splitNarrativeSegments(raw)
        assertEquals(ChatSegmentKind.NARRATION.key, blocked.last().kind)
        assertEquals("Eso ha sido una pésima idea.", blocked.last().text)

        val allowed = splitNarrativeSegments(raw, allowPlayerAside = true)
        assertEquals(ChatSegmentKind.NARRATOR_ASIDE.key, allowed.last().kind)
        assertEquals("Al jugador", allowed.last().speakerName)
    }

    @Test
    fun narratorCharacterMarkerRequiresCharacterPresenceMode() {
        val raw = "[[N:El Cronista]]No olvides esta noche.[[/N]]"
        val blocked = splitNarrativeSegments(raw)
        assertEquals(ChatSegmentKind.NARRATION.key, blocked.single().kind)

        val allowed = splitNarrativeSegments(raw, allowNarratorCharacter = true)
        assertEquals(ChatSegmentKind.NARRATOR_CHARACTER.key, allowed.single().kind)
        assertEquals("El Cronista", allowed.single().speakerName)
    }

    @Test
    fun incompleteDialogueIsPreservedAsTypedPartialOutput() {
        val parts = splitNarrativeSegments("Antes. [[D:Guardia]]No pasarás")
        assertEquals(2, parts.size)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts.last().kind)
        assertEquals("Guardia", parts.last().speakerName)
        assertEquals("No pasarás", parts.last().text)
    }

    @Test
    fun separatorInsideDialogueKeepsTheSameSpeakerForEachBubble() {
        val parts = splitNarrativeSegments("[[D:Aria]]Primera frase.\u001eHYBRID_SEGMENT\u001eSegunda frase.[[/D]]")
        assertEquals(2, parts.size)
        assertTrue(parts.all { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key && it.speakerName == "Aria" })
    }

    @Test
    fun storyPolicyDoesNotEnableAsidesForInvisibleNarrators() {
        val story = Story(title = "Test", premise = "", narratorPresenceMode = "invisible", narratorFourthWall = "both")
        val parts = splitNarrativeSegments("[[A:PLAYER]]Comentario externo.[[/A]]", story)
        assertEquals(ChatSegmentKind.NARRATION.key, parts.single().kind)
    }

    @Test
    fun storyPolicyEnablesOnlyConfiguredFourthWallTargets() {
        val story = Story(title = "Test", premise = "", narratorPresenceMode = "occasional", narratorFourthWall = "reader")
        val player = splitNarrativeSegments("[[A:PLAYER]]Hola.[[/A]]", story)
        val reader = splitNarrativeSegments("[[A:READER]]Hola.[[/A]]", story)
        assertEquals(ChatSegmentKind.NARRATION.key, player.single().kind)
        assertEquals(ChatSegmentKind.NARRATOR_ASIDE.key, reader.single().kind)
    }

    @Test
    fun formatInstructionContainsOnlyEnabledMetaChannels() {
        val instruction = narrativeSegmentFormatInstruction(false, true, false)
        assertTrue(instruction.contains("[[D:Nombre]]"))
        assertTrue(instruction.contains("[[A:READER]]"))
        assertFalse(instruction.contains("[[A:PLAYER]]"))
        assertFalse(instruction.contains("[[N:Nombre]]"))
        assertTrue(instruction.contains("la app las retira"))
    }

    @Test
    fun chatMessageDefaultsKeepLegacyRolesReadable() {
        val player = com.hybridai.storyengine.data.ChatMessage(role = "user", text = "Entro.")
        val narrator = com.hybridai.storyengine.data.ChatMessage(role = "assistant", text = "La puerta se abre.")
        assertEquals(ChatSegmentKind.PLAYER.key, player.segmentKind)
        assertEquals(ChatSegmentKind.NARRATION.key, narrator.segmentKind)
        assertEquals(ChatSegmentKind.NARRATION, ChatSegmentKind.fromKey("future_unknown_kind"))
    }

    @Test
    fun malformedProtocolFragmentsNeverLeakIntoVisibleText() {
        val parts = splitNarrativeSegments("La noche cae. [[D:Aria]]Una frase sin cierre")
        assertTrue(parts.none { it.text.contains("[[") || it.text.contains("[[/") })
        assertEquals("Una frase sin cierre", parts.last().text)
    }

    @Test
    fun incompleteClosingMarkerIsHiddenFromLivePartialOutput() {
        val parts = splitNarrativeSegments("[[D:Aria]]Hola[[/D")
        assertEquals(1, parts.size)
        assertEquals("Hola", parts.single().text)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts.single().kind)
    }

    @Test
    fun malformedSingleBracketAndClosingMarkersNeverLeakIntoVisibleText() {
        val parts = splitNarrativeSegments(
            "Murray responde. [/D] [[/D] [D:Belfish]El consejo está dividido."
        )
        val visible = parts.joinToString(" ") { it.text }

        assertFalse(visible.contains("[/D]"))
        assertFalse(visible.contains("[[/D]"))
        assertFalse(visible.contains("[D:Belfish]"))
        assertTrue(visible.contains("El consejo está dividido."))
    }

    @Test
    fun incompleteSingleBracketSpeakerMarkerAtEndIsRemovedWithoutAffectingEarlierText() {
        val parts = splitNarrativeSegments("El guardia mira hacia la puerta. [D:Aria")
        assertEquals(1, parts.size)
        assertEquals("El guardia mira hacia la puerta.", parts.single().text)
    }


    @Test
    fun singleBracketClosingMarkerEndsSpeakerBeforeTheNextNpc() {
        val parts = splitNarrativeSegments(
            "[[D:Murray]]La frontera está debilitada.[/D] " +
                "[[D:Belfish]]Propongo reforzar el flanco sur.[/D]"
        )

        assertEquals(2, parts.size)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts[0].kind)
        assertEquals("Murray", parts[0].speakerName)
        assertEquals("La frontera está debilitada.", parts[0].text)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts[1].kind)
        assertEquals("Belfish", parts[1].speakerName)
        assertEquals("Propongo reforzar el flanco sur.", parts[1].text)
    }

    @Test
    fun singleBracketOpeningAndClosingMarkersKeepSpeakerAttribution() {
        val parts = splitNarrativeSegments(
            "[D:Murray]Necesitamos más exploradores.[/D] " +
                "[D:Belfish]Yo reforzaría las murallas.[/D]"
        )

        assertEquals(2, parts.size)
        assertEquals("Murray", parts[0].speakerName)
        assertEquals("Necesitamos más exploradores.", parts[0].text)
        assertEquals("Belfish", parts[1].speakerName)
        assertEquals("Yo reforzaría las murallas.", parts[1].text)
        assertTrue(parts.all { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key })
    }

    @Test
    fun ordinaryBracketedWordsAreNotTreatedAsProtocolMarkers() {
        val parts = splitNarrativeSegments("El cartel dice [Día de mercado].")
        assertTrue(parts.single().text.contains("[Día de mercado]"))
    }



    @Test
    fun nextSpeakerMarkerClosesAnUnterminatedPreviousNpcSegment() {
        val parts = splitNarrativeSegments(
            "[[D:Murray]]La frontera está debilitada. " +
                "[[D:Belfish]]Debemos reforzar el flanco sur."
        )

        assertEquals(2, parts.size)
        assertEquals("Murray", parts[0].speakerName)
        assertEquals("La frontera está debilitada.", parts[0].text)
        assertEquals("Belfish", parts[1].speakerName)
        assertEquals("Debemos reforzar el flanco sur.", parts[1].text)
    }

    @Test
    fun markerPrefixInsideAnOrdinaryBracketedWordIsNotTreatedAsAClosingTag() {
        val parts = splitNarrativeSegments("El símbolo [[/Demon]] está grabado en la puerta.")
        assertEquals(1, parts.size)
        assertTrue(parts.single().text.contains("[[/Demon]]"))
        assertEquals(ChatSegmentKind.NARRATION.key, parts.single().kind)
    }

    @Test
    fun narratorContextKeepsSpeakerAttributionWithoutProtocolMarkers() {
        val dialogue = com.hybridai.storyengine.data.ChatMessage(
            role = "assistant",
            text = "No pienso marcharme.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Aria"
        )
        assertEquals("Aria dijo: No pienso marcharme.", dialogue.toNarratorContextText())
        assertFalse(dialogue.toNarratorContextText().contains("[["))
    }

    @Test
    fun canonicalNarrativeTextExcludesExternalAsides() {
        val parts = splitNarrativeSegments(
            "El guardia alzó la espada. [[A:PLAYER]]Eso ha sido imprudente.[[/A]]",
            allowPlayerAside = true
        )
        assertEquals("El guardia alzó la espada.", canonicalNarrativeText(parts))
    }

    @Test
    fun partialClosingBracketIsHiddenDuringStreaming() {
        val parts = splitNarrativeSegments("[[D:Aria]]Hola[[/D]")
        assertEquals("Hola", parts.single().text)
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, parts.single().kind)
    }

    @Test
    fun legacyExplicitSpeakerPrefixesAreTypedWhenTheyMatchTheStoryCatalog() {
        val murray = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Murray", "General", "Veterano"
        )!!
        val belfish = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Belfish", "Ogra", "Comandante"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prefix-story",
            characters = listOf(murray, belfish)
        )

        val parts = splitNarrativeSegments(
            "Murray dijo: La frontera resiste. Belfish respondió: Debemos reforzar el flanco."
                .replace(". Belfish", ".\nBelfish"),
            story
        )

        assertEquals(2, parts.size)
        assertEquals(listOf("Murray", "Belfish"), parts.map { it.speakerName })
        assertEquals(listOf(murray.id, belfish.id), parts.map { it.speakerId })
        assertEquals("La frontera resiste.", parts[0].text)
        assertEquals("Debemos reforzar el flanco.", parts[1].text)
        assertTrue(parts.all { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key })
    }

    @Test
    fun adjacentExactDuplicateLongNpcBubbleIsCollapsedWithinOneGeneratedTurn() {
        val azazel = StoryCharacter(id = "az-id", name = "Azazel")
        val story = Story(title = "Duplicate test", premise = "", characters = listOf(azazel))
        val repeated = "La guerra no se gana con discusiones. Necesitamos actuar ahora."
        val raw = "[[D:Azazel]]$repeated[[/D]] [[D:Azazel]]$repeated[[/D]]"

        val parts = splitNarrativeSegments(raw, story)

        assertEquals(1, parts.size)
        assertEquals("Azazel", parts.single().speakerName)
        assertEquals(repeated, parts.single().text)
    }

    @Test
    fun differentNpcVoicesAreNeverCollapsedEvenWhenTheirWordsMatch() {
        val story = Story(
            title = "Duplicate test",
            premise = "",
            characters = listOf(
                StoryCharacter(id = "az-id", name = "Azazel"),
                StoryCharacter(id = "mu-id", name = "Murray")
            )
        )
        val repeated = "La guerra no se gana con discusiones. Necesitamos actuar ahora."
        val raw = "[[D:Azazel]]$repeated[[/D]] [[D:Murray]]$repeated[[/D]]"

        val parts = splitNarrativeSegments(raw, story)

        assertEquals(2, parts.size)
        assertEquals(listOf("Azazel", "Murray"), parts.map { it.speakerName })
    }

    @Test
    fun unknownLegacySpeakerPrefixRemainsUnclassifiedNarration() {
        val murray = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Murray", "General", "Veterano"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prefix-story",
            characters = listOf(murray)
        )

        val parts = splitNarrativeSegments("El desconocido dijo: No confío en nadie.", story)

        assertEquals(1, parts.size)
        assertEquals(ChatSegmentKind.NARRATION.key, parts.single().kind)
        assertEquals("El desconocido dijo: No confío en nadie.", parts.single().text)
    }

    @Test
    fun legacyPrefixRepairDoesNotRewriteContentInsideProtocolMarkedDialogue() {
        val murray = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Murray", "General", "Veterano"
        )!!
        val belfish = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Belfish", "Ogra", "Comandante"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prefix-story",
            characters = listOf(murray, belfish)
        )

        val parts = splitNarrativeSegments(
            "[[D:Murray]]Belfish dijo: No pienso retirarme.[[/D]]",
            story
        )

        assertEquals(1, parts.size)
        assertEquals("Murray", parts.single().speakerName)
        assertEquals("Belfish dijo: No pienso retirarme.", parts.single().text)
    }

    @Test
    fun mixedProtocolAndLegacySpeakerPrefixesAreBothTypedWithoutNestedMarkers() {
        val murray = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Murray", "General", "Veterano"
        )!!
        val belfish = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "legacy-prefix-story", "Belfish", "Ogra", "Comandante"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prefix-story",
            characters = listOf(murray, belfish)
        )

        val parts = splitNarrativeSegments(
            "[[D:Murray]]Belfish dijo: esa frase no es suya.[[/D]]\nBelfish respondió: El flanco está cubierto.",
            story
        )

        assertEquals(2, parts.size)
        assertEquals(listOf("Murray", "Belfish"), parts.map { it.speakerName })
        assertEquals("Belfish dijo: esa frase no es suya.", parts[0].text)
        assertEquals("El flanco está cubierto.", parts[1].text)
    }

    @Test
    fun explicitDialogueAliasesAreCanonicalizedBeforeTheyBecomeChatBubbles() {
        val story = Story(
            title = "Alias test",
            premise = "",
            characters = listOf(
                StoryCharacter(id = "az-id", name = "Azazel", aliases = listOf("az")),
                StoryCharacter(id = "bel-id", name = "Belfish", aliases = listOf("Bel"))
            )
        )

        val parts = splitNarrativeSegments(
            "[[D:az]]No retrocederé.[[/D]] [[D:Bel]]¡Que empiece la batalla![[/D]]",
            story
        )

        assertEquals(listOf("Azazel", "Belfish"), parts.map { it.speakerName })
        assertEquals(listOf("az-id", "bel-id"), parts.map { it.speakerId })
    }

}
