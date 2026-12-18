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
}
