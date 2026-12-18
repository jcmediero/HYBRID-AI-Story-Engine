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
    fun acceptsLocationEventWithMessageSequenceAndExactEvidenceFields() {
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje de Murray\",\"content\":\"Murray viaja hacia la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"travelling\",\"origin\":\"sala del trono\",\"destination\":\"sala oeste\",\"story_time\":\"\",\"scene_presence\":\"absent\",\"evidence\":\"Murray sale de la sala del trono y se dirige a la sala oeste.\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = "Murray sale de la sala del trono y se dirige a la sala oeste.",
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        assertNotNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

    @Test
    fun rejectsTemporalEventWhenEvidenceDoesNotMatchTheReferencedMessage() {
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"travelling\",\"scene_presence\":\"absent\",\"evidence\":\"Murray llega a la sala oeste.\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = "Murray sale de la sala del trono.",
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        assertNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

    @Test
    fun rejectsTemporalEventWhenItsExactEvidenceOccursMoreThanOnceInTheSourceMessage() {
        val evidence = "Murray llega a la sala oeste."
        val sourceText = "$evidence Después, $evidence"
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Llegada\",\"content\":\"Murray llega a la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"arrived\",\"scene_presence\":\"unknown\",\"destination\":\"sala oeste\",\"evidence\":\"$evidence\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = sourceText,
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        assertNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

    @Test
    fun rejectsTemporalEventOutsideThePendingBatchEvenIfItsEvidenceExists() {
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"travelling\",\"scene_presence\":\"absent\",\"evidence\":\"Murray sale de la sala del trono.\"}]"
        )
        val source = RecoveryMessage(
            sequence = 8L,
            role = "assistant",
            text = "Murray sale de la sala del trono.",
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        assertNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

    @Test
    fun rejectsLocationEventWithoutSourceSequence() {
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje de Murray\",\"content\":\"Murray viaja hacia la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":4,\"known_by\":[],\"tags\":[],\"event_state\":\"travelling\",\"origin\":\"sala del trono\",\"destination\":\"sala oeste\",\"scene_presence\":\"absent\",\"evidence\":\"Murray sale de la sala del trono.\"}]"
        )
        assertNull(StoryMemory.fromOrchestratorJson(event))
    }

    @Test
    fun rejectsLocationEventWithFractionalSequenceOrUnknownState() {
        val fractional = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Viaje\",\"content\":\"Murray viaja.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7.5,\"event_state\":\"travelling\",\"scene_presence\":\"absent\",\"evidence\":\"Murray viaja.\"}]"
        )
        val unknownState = fractional.replace("\"source_sequence\":7.5", "\"source_sequence\":7")
            .replace("\"event_state\":\"travelling\"", "\"event_state\":\"teleported\"")
        assertNull(StoryMemory.fromOrchestratorJson(fractional))
        assertNull(StoryMemory.fromOrchestratorJson(unknownState))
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
    fun rejectsConfirmedLocationWhenEvidenceOnlyReportsAnNpcClaim() {
        val evidence = "Murray afirma que está en la sala oeste."
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Ubicación declarada\",\"content\":\"Murray está en la sala oeste.\",\"confidence\":\"confirmed\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"arrived\",\"scene_presence\":\"present\",\"destination\":\"sala oeste\",\"evidence\":\"$evidence\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        assertNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

    @Test
    fun acceptsReportedLocationOnlyAsProvisionalHypothesis() {
        val evidence = "Murray afirma que está en la sala oeste."
        val event = completeEmptyResponse.replace(
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"category\":\"location\",\"owner\":\"Murray\",\"title\":\"Ubicación declarada\",\"content\":\"Murray afirma estar en la sala oeste.\",\"confidence\":\"hypothesis\",\"importance\":3,\"known_by\":[],\"tags\":[],\"source_sequence\":7,\"event_state\":\"provisional\",\"scene_presence\":\"unknown\",\"destination\":\"sala oeste\",\"evidence\":\"$evidence\"}]"
        )
        val source = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        assertNotNull(StoryMemory.fromOrchestratorJson(event, listOf(source)))
    }

}
