package com.hybridai.storyengine.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StoryMemoryValidationTest {
    private val completeEmptyResponse = """
        {
          "summary": "",
          "characters": [],
          "relationships": [],
          "facts": [],
          "locations": [],
          "open_threads": [],
          "protagonist_background": "",
          "protagonist_background_unknowns": [],
          "protagonist_background_hypotheses": [],
          "character_developments": [],
          "memory_blocks": []
        }
    """.trimIndent()

    @Test
    fun acceptsCompleteNoChangeResponse() {
        assertNotNull(StoryMemory.fromOrchestratorJson(completeEmptyResponse))
    }

    @Test
    fun rejectsEmptyObjectThatCouldHideTruncatedOutput() {
        assertNull(StoryMemory.fromOrchestratorJson("{}"))
    }

    @Test
    fun rejectsResponseMissingMemoryBlocks() {
        val truncated = completeEmptyResponse.replace("\"memory_blocks\": []", "")
        assertNull(StoryMemory.fromOrchestratorJson(truncated))
    }

    @Test
    fun rejectsWrongTypesForRequiredArrays() {
        val malformed = completeEmptyResponse.replace("\"facts\": [],", "\"facts\": \"none\",")
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsWrongTypesForRequiredStrings() {
        val malformed = completeEmptyResponse.replace("\"summary\": \"\",", "\"summary\": 42,")
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun acceptsJsonWithSurroundingModelText() {
        assertNotNull(StoryMemory.fromOrchestratorJson("Respuesta:\\n" + completeEmptyResponse + "\\nFin"))
    }

    @Test
    fun acceptsBracesInsideJsonStringValues() {
        val withBraces = completeEmptyResponse.replace(
            "\"summary\": \"\"",
            "\"summary\": \"La puerta tiene {dos} símbolos\""
        )
        assertNotNull(StoryMemory.fromOrchestratorJson(withBraces))
    }

    @Test
    fun rejectsTwoConcatenatedCompleteMemoryObjects() {
        assertNull(StoryMemory.fromOrchestratorJson(completeEmptyResponse + completeEmptyResponse))
    }

    @Test
    fun acceptsValidCharacterDevelopmentAndMemoryBlock() {
        val populated = completeEmptyResponse
            .replace(
                "\"character_developments\": [],",
                "\"character_developments\": [{\"target\":\"Mara\",\"change\":\"Evita responder\",\"evidence\":\"Guardó silencio ante la pregunta\"}],"
            )
            .replace(
                "\"memory_blocks\": []",
                "\"memory_blocks\": [{\"category\":\"secret\",\"owner\":\"Mara\",\"known_by\":[\"Ivo\"],\"title\":\"La carta\",\"content\":\"Mara oculta la carta\",\"tags\":[\"carta\"],\"confidence\":\"confirmed\",\"importance\":4}]"
            )
        assertNotNull(StoryMemory.fromOrchestratorJson(populated))
    }

    @Test
    fun rejectsNonStringElementsInsideContinuityArrays() {
        val malformed = completeEmptyResponse.replace("\"facts\": [],", "\"facts\": [42],")
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsMalformedCharacterDevelopmentEntries() {
        val malformed = completeEmptyResponse.replace(
            "\"character_developments\": [],",
            "\"character_developments\": [{\"target\":\"NPC\"}],"
        )
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsMalformedMemoryBlockEntries() {
        val malformed = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"title\":\"Secreto\",\"content\":\"No tiene estructura completa\"}]"
        )
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun privateBatchAcceptsOnlyPrivateBlockVisibleToPlayerAndRecipient() {
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"secret\",\"owner\":\"Azazel\",\"title\":\"El pacto\",\"content\":\"El pacto sigue oculto\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[\"Alexander\",\"Azazel\"],\"tags\":[\"pacto\"]}]"
        )
        val source = RecoveryMessage(
            sequence = 1L,
            role = "assistant",
            text = "El pacto sigue oculto.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Azazel",
            privateReaders = listOf("Alexander", "Azazel")
        )

        assertNotNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun privateBatchRejectsPublicWorldFactEvenWhenModelMarksItPublic() {
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"world\",\"owner\":\"\",\"title\":\"El pacto\",\"content\":\"El pacto sigue oculto\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[],\"tags\":[\"pacto\"]}]"
        )
        val source = RecoveryMessage(
            sequence = 1L,
            role = "assistant",
            text = "El pacto sigue oculto.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Azazel",
            privateReaders = listOf("Alexander", "Azazel")
        )

        assertNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun privateBatchRejectsMemoryThatOmitsAnAuthorizedReader() {
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"secret\",\"owner\":\"Azazel\",\"title\":\"El pacto\",\"content\":\"El pacto sigue oculto\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[\"Azazel\"],\"tags\":[\"pacto\"]}]"
        )
        val source = RecoveryMessage(
            sequence = 1L,
            role = "assistant",
            text = "El pacto sigue oculto.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Azazel",
            privateReaders = listOf("Alexander", "Azazel")
        )

        assertNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun privateBatchRejectsSharedSummaryAndLegacyFacts() {
        val raw = completeEmptyResponse
            .replace("\"summary\": \"\"", "\"summary\": \"El pacto está roto\"\"")
            .replace("\"memory_blocks\": []", "\"memory_blocks\": []")
        val source = RecoveryMessage(
            sequence = 1L,
            role = "assistant",
            text = "El pacto sigue oculto.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Azazel",
            privateReaders = listOf("Alexander", "Azazel")
        )

        assertNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun legacyPersistedMemoryParserRemainsBackwardCompatible() {
        assertNotNull(StoryMemory.fromJson("""{"summary":"Recuerdo antiguo","facts":["dato"]}"""))
    }

    @Test
    fun rejectsMoreThanOneCharacterDevelopmentPerCompactBatch() {
        val malformed = completeEmptyResponse.replace(
            "\"character_developments\": [],",
            "\"character_developments\": [" +
                "{\"target\":\"Mara\",\"change\":\"Cambio uno\",\"evidence\":\"Prueba uno\"}," +
                "{\"target\":\"Ivo\",\"change\":\"Cambio dos\",\"evidence\":\"Prueba dos\"}],"
        )
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsMemoryBlockContentThatExceedsCompactOutputLimit() {
        val oversized = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"event\",\"owner\":\"\",\"title\":\"Hecho\",\"content\":\"${"x".repeat(161)}\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[]}]"
        )
        assertNull(StoryMemory.fromOrchestratorJson(oversized))
    }

    @Test
    fun acceptsLocationEventWithMessageSequenceAndExactEvidenceFields() {
        val evidence = "Murray sale de la sala del trono y se dirige a la sala oeste."
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje de Murray\",\"content\":\"Murray viaja hacia la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"travelling\",\"origin\":\"sala del trono\",\"destination\":\"sala oeste\",\"story_time\":\"\",\"scene_presence\":\"absent\",\"evidence\":\"$evidence\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        assertNotNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun rejectsTemporalEventWhenEvidenceDoesNotMatchTheReferencedMessage() {
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"travelling\",\"scene_presence\":\"absent\",\"evidence\":\"Murray llega a la sala oeste.\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = "Murray sale de la sala del trono.",
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        assertNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }

    @Test
    fun rejectsRepeatedEvidenceAndOutOfBatchSequence() {
        val evidence = "Murray llega a la sala oeste."
        val repeatedSource = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = "$evidence Después, $evidence",
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        val repeatedRaw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Llegada\",\"content\":\"Murray llega.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"arrived\",\"scene_presence\":\"unknown\",\"destination\":\"sala oeste\",\"evidence\":\"$evidence\"}]"
        )
        assertNull(StoryMemory.fromOrchestratorJson(repeatedRaw, listOf(repeatedSource)))

        val outOfBatch = repeatedSource.copy(sequence = 8L, text = evidence)
        assertNull(StoryMemory.fromOrchestratorJson(repeatedRaw, listOf(outOfBatch)))
    }

    @Test
    fun rejectsTemporalLocationWithoutSequenceOrWithUnknownState() {
        val missingSequence = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"event_state\":\"travelling\",\"scene_presence\":\"absent\",\"evidence\":\"Murray viaja.\"}]"
        )
        val unknownState = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"teleported\",\"scene_presence\":\"absent\",\"evidence\":\"Murray viaja.\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L, role = "assistant", text = "Murray viaja.",
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        assertNull(StoryMemory.fromOrchestratorJson(missingSequence))
        assertNull(StoryMemory.fromOrchestratorJson(unknownState, listOf(source)))
    }

    @Test
    fun npcLocationClaimMustRemainProvisionalWithoutIndependentCorroboration() {
        val evidence = "Murray afirma que está en la sala oeste."
        val raw = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Ubicación declarada\",\"content\":\"Murray afirma estar en la sala oeste.\",\"confidence\":\"hypothesis\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"provisional\",\"scene_presence\":\"unknown\",\"destination\":\"sala oeste\",\"evidence\":\"$evidence\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        assertNotNull(StoryMemory.fromOrchestratorJson(raw, listOf(source)))
    }


    @Test
    fun playerMovementOrderCannotBeRecordedAsCompletedTravel() {
        val evidence = "Murray, ve a la sala oeste."
        val source = RecoveryMessage(
            sequence = 11L, role = "user", text = evidence,
            segmentKind = ChatSegmentKind.PLAYER.key
        )
        val travelling = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Orden\",\"content\":\"Murray va a la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":11,\"event_state\":\"travelling\",\"destination\":\"sala oeste\",\"scene_presence\":\"absent\",\"evidence\":\"$evidence\"}]"
        )
        val ordered = travelling.replace("\"event_state\":\"travelling\"", "\"event_state\":\"ordered\"")
            .replace("\"scene_presence\":\"absent\"", "\"scene_presence\":\"present\"")

        assertNull(StoryMemory.fromOrchestratorJson(travelling, listOf(source)))
        assertNotNull(StoryMemory.fromOrchestratorJson(ordered, listOf(source)))
    }

}
