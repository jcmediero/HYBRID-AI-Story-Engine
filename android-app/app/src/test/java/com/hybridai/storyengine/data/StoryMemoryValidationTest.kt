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
    fun privateBatchAcceptsOnlyMemoryBlocksScopedToItsExactAudience() {
        val source = RecoveryMessage(
            sequence = 21L,
            role = "assistant",
            text = "El pacto es secreto.",
            privateReaders = listOf("Alexander", "Azazel")
        )
        val unscoped = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"secret\",\"owner\":\"Azazel\",\"title\":\"Pacto\",\"content\":\"Existe un pacto\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[]}]"
        )
        val wrongAudience = unscoped.replace("\"known_by\":[]", "\"known_by\":[\"Alexander\",\"Belfish\"]")
        val exactAudience = unscoped.replace("\"known_by\":[]", "\"known_by\":[\"Alexander\",\"Azazel\"]")

        assertNull(StoryMemory.fromOrchestratorJson(unscoped, listOf(source)))
        assertNull(StoryMemory.fromOrchestratorJson(wrongAudience, listOf(source)))
        assertNotNull(StoryMemory.fromOrchestratorJson(exactAudience, listOf(source)))
    }

    @Test
    fun privateBatchRejectsGlobalFactsAndUnscopedPersonalityProposals() {
        val source = RecoveryMessage(
            sequence = 22L,
            role = "assistant",
            text = "La ruta secreta está comprometida.",
            privateReaders = listOf("Alexander", "Azazel")
        )
        val globalFact = completeEmptyResponse.replace(
            "\"facts\": [],",
            "\"facts\": [\"La ruta secreta está comprometida.\"],"
        )
        val personalityChange = completeEmptyResponse.replace(
            "\"character_developments\": [],",
            "\"character_developments\": [{\"target\":\"Azazel\",\"change\":\"Guarda el secreto\",\"evidence\":\"No lo revela\"}],"
        )

        assertNull(StoryMemory.fromOrchestratorJson(globalFact, listOf(source)))
        assertNull(StoryMemory.fromOrchestratorJson(personalityChange, listOf(source)))
        assertNotNull(StoryMemory.fromOrchestratorJson(completeEmptyResponse, listOf(source)))
    }

    @Test
    fun privateBatchRejectsMixedReaderScopes() {
        val first = RecoveryMessage(
            sequence = 31L, role = "user", text = "Secreto de Azazel.",
            privateReaders = listOf("Alexander", "Azazel")
        )
        val second = RecoveryMessage(
            sequence = 32L, role = "user", text = "Secreto de Belfish.",
            privateReaders = listOf("Alexander", "Belfish")
        )
        assertNull(StoryMemory.fromOrchestratorJson(completeEmptyResponse, listOf(first, second)))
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
