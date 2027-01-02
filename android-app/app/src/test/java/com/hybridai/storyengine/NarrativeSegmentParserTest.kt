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
    fun privateInteractionTypesBareCanonicalSpeakerPrefixesBeforeFiltering() {
        val azazel = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-prefix-story", "Azazel", "General", "Orco"
        )!!
        val leila = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-prefix-story", "Leila", "Consejera", "Elfa"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "private-prefix-story",
            characters = listOf(azazel, leila)
        )
        val raw = "La sala quedó en silencio.\nLeila: He oído vuestro secreto.\nAzazel: No diré nada."

        val privateParts = splitNarrativeSegments(raw, story, privateInteraction = true)
        val filtered = filterPrivateInteractionSegments(privateParts, listOf("Azazel"))
        val ordinaryParts = splitNarrativeSegments(raw, story)

        assertEquals(
            listOf(ChatSegmentKind.NARRATION.key, ChatSegmentKind.CHARACTER_DIALOGUE.key, ChatSegmentKind.CHARACTER_DIALOGUE.key),
            privateParts.map { it.kind }
        )
        assertEquals(listOf("Azazel"), filtered.filter {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key
        }.map { it.speakerName })
        assertTrue(filtered.none { it.text.contains("He oído vuestro secreto") })
        assertEquals(ChatSegmentKind.NARRATION.key, ordinaryParts.last().kind)
    }

    @Test
    fun privateInteractionDropsUnknownLineStartSpeakerPrefixes() {
        val azazel = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-unknown-speaker-story", "Azazel", "General", "Orco"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "private-unknown-speaker-story",
            characters = listOf(azazel)
        )
        val raw = "La sala quedó en silencio.\nGuardia desconocido: He oído vuestro secreto.\nAzazel: Lo mantendré."

        val parsed = splitNarrativeSegments(raw, story, privateInteraction = true)
        val filtered = filterPrivateInteractionSegments(parsed, listOf("Azazel"))

        assertTrue(parsed.any {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                it.speakerName == "__UNKNOWN_PRIVATE_SPEAKER__"
        })
        assertTrue(filtered.none { it.text.contains("He oído vuestro secreto") })
        assertTrue(filtered.any { it.speakerName == "Azazel" })
    }

    @Test
    fun privateInteractionDropsUnknownSpeakerAfterNarrativeSentenceOnSameLine() {
        val azazel = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-inline-unknown-story", "Azazel", "General", "Orco"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "private-inline-unknown-story",
            characters = listOf(azazel)
        )
        val raw = "La sala quedó en silencio. Guardia desconocido: He oído vuestro secreto. " +
            "Azazel: Lo mantendré."

        val parsed = splitNarrativeSegments(raw, story, privateInteraction = true)
        val filtered = filterPrivateInteractionSegments(parsed, listOf("Azazel"))

        assertTrue(parsed.any {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                it.speakerName == "__UNKNOWN_PRIVATE_SPEAKER__"
        })
        assertFalse(filtered.any { it.text.contains("He oído vuestro secreto") })
        assertTrue(filtered.any {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                it.speakerName == "Azazel" && it.text == "Lo mantendré."
        })
    }

    @Test
    fun privateInteractionDropsUnknownSpeakerWhenStoryHasNoCharacterCatalog() {
        val story = Story(
            title = "Test",
            premise = "",
            id = "private-empty-catalog-story",
            characters = emptyList()
        )
        val raw = "La sala quedó en silencio.\nGuardia desconocido: He oído vuestro secreto."

        val parsed = splitNarrativeSegments(raw, story, privateInteraction = true)
        val filtered = filterPrivateInteractionSegments(parsed, listOf("Azazel"))

        assertTrue(parsed.any {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                it.speakerName == "__UNKNOWN_PRIVATE_SPEAKER__"
        })
        assertTrue(filtered.none { it.text.contains("He oído vuestro secreto") })
    }

    @Test
    fun interruptedPrivateOutputUsesTheSameSpeakerFilterAsCompletedOutput() {
        val azazel = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-partial-story", "Azazel", "General", "Orco"
        )!!
        val leila = com.hybridai.storyengine.data.StoryCharacterCatalog.create(
            "private-partial-story", "Leila", "Consejera", "Elfa"
        )!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "private-partial-story",
            characters = listOf(azazel, leila)
        )
        val partial = "La sala quedó en silencio.\nLeila: He oído vuestro secreto.\nAzazel: Lo mantendré."

        val safe = splitPrivateInteractionSegments(partial, story, listOf("Azazel"))

        assertTrue(safe.any { it.text == "La sala quedó en silencio." })
        assertTrue(safe.any {
            it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                it.speakerName == "Azazel" && it.text == "Lo mantendré."
        })
        assertFalse(safe.any { it.text.contains("He oído vuestro secreto") })
    }

    @Test
    fun privateFormatInstructionRequiresMarkedNpcSpeechAndNarrationBoundary() {
        val instruction = narrativeSegmentFormatInstruction(
            allowPlayerAside = false,
            allowReaderAside = false,
            allowNarratorCharacter = false,
            privateInteraction = true
        )
        assertTrue(instruction.contains("INTERACCIÓN PRIVADA"))
        assertTrue(instruction.contains("narración sin marcas"))
        val ordinary = narrativeSegmentFormatInstruction(false, false, false)
        assertFalse(ordinary.contains("INTERACCIÓN PRIVADA"))
    }

    @Test
    fun privateInteractionDropsUnauthorizedAndUnknownNpcDialogueButKeepsRecipientAndNarration() {
        val segments = listOf(
            NarrativeSegment("La sala queda en silencio."),
            NarrativeSegment("Lo mantendré en secreto.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel"),
            NarrativeSegment("Leila lo ha oído todo.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Leila"),
            NarrativeSegment("No sé quién lo dijo.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Desconocido")
        )

        val filtered = filterPrivateInteractionSegments(segments, listOf("Azazel"))

        assertEquals(
            listOf("La sala queda en silencio.", "Lo mantendré en secreto."),
            filtered.map { it.text }
        )
        assertEquals(listOf("", "Azazel"), filtered.map { it.speakerName })
    }

    @Test
    fun privateInteractionTypesDisabledMetaChannelsSoTheyCannotBecomeNarration() {
        val story = Story(
            title = "Private parser test",
            premise = "",
            id = "private-meta-channel-story",
            narratorPresenceMode = "invisible",
            narratorFourthWall = "none"
        )
        val raw = "[[N:Leila]]He oído vuestro secreto.[[/N]] " +
            "[[A:PLAYER]]Leila lo ha oído.[[/A]] " +
            "[[D:Azazel]]No diré nada.[[/D]]"

        val parsed = splitNarrativeSegments(raw, story, privateInteraction = true)
        val filtered = filterPrivateInteractionSegments(parsed, listOf("Azazel"))

        assertEquals(
            listOf(
                ChatSegmentKind.NARRATOR_CHARACTER.key,
                ChatSegmentKind.NARRATOR_ASIDE.key,
                ChatSegmentKind.CHARACTER_DIALOGUE.key
            ),
            parsed.map { it.kind }
        )
        assertEquals(listOf("No diré nada."), filtered.map { it.text })
    }

    @Test
    fun privateInteractionDropsNarratorCharacterChannelToPreventSpeakerBypass() {
        val segments = listOf(
            NarrativeSegment(
                "Lo he oído todo.",
                ChatSegmentKind.NARRATOR_CHARACTER.key,
                "Leila"
            ),
            NarrativeSegment(
                "Leila lo ha oído.",
                ChatSegmentKind.NARRATOR_ASIDE.key,
                "Al jugador"
            ),
            NarrativeSegment(
                "La sala quedó en silencio."
            ),
            NarrativeSegment(
                "No diré nada.",
                ChatSegmentKind.CHARACTER_DIALOGUE.key,
                "Azazel"
            )
        )

        val filtered = filterPrivateInteractionSegments(segments, listOf("Azazel"))

        assertEquals(
            listOf("La sala quedó en silencio.", "No diré nada."),
            filtered.map { it.text }
        )
        assertEquals(ChatSegmentKind.CHARACTER_DIALOGUE.key, filtered.last().kind)
    }

    @Test
    fun privateInteractionWithNoResolvedRecipientDropsAllNpcDialogue() {
        val segments = listOf(
            NarrativeSegment("La sala queda en silencio."),
            NarrativeSegment("Entendido.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel"),
            NarrativeSegment("Lo he oído todo.", ChatSegmentKind.NARRATOR_CHARACTER.key, "Leila")
        )

        val filtered = filterPrivateInteractionSegments(segments, emptyList())

        assertEquals(listOf("La sala queda en silencio."), filtered.map { it.text })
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
