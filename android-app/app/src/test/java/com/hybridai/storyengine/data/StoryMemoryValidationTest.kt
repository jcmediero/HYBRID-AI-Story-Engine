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
        val truncated = completeEmptyResponse.replace("\"memory_blocks\": [],", "")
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
    fun acceptsJsonWrappedInModelFormatting() {
        assertNotNull(StoryMemory.fromOrchestratorJson("Respuesta:\n```json\n$completeEmptyResponse\n```"))
    }

    @Test
        val malformed = completeEmptyResponse.replace("\"facts\": [],", "\"facts\": [42],")
        val malformed = completeEmptyResponse.replace("\\"facts\\": [],", "\\"facts\\": [42],")
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsMalformedCharacterDevelopmentEntries() {
            "\"character_developments\": [],"
            "\"character_developments\": [{\"target\":\"NPC\"}],"
            "\\"character_developments\\": [{\\"target\\":\\"NPC\\"}],"
        )
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun rejectsMalformedMemoryBlockEntries() {
            "\"memory_blocks\": []",
            "\"memory_blocks\": [{\"title\":\"Secreto\",\"content\":\"No tiene estructura completa\"}]"
            "\\"memory_blocks\\": [{\\"title\\":\\"Secreto\\",\\"content\\":\\"No tiene estructura completa\\"}]"
        )
        assertNull(StoryMemory.fromOrchestratorJson(malformed))
    }

    @Test
    fun legacyPersistedMemoryParserRemainsBackwardCompatible() {
        assertNotNull(StoryMemory.fromJson("""{"summary":"Recuerdo antiguo","facts":["dato"]}"""))
    }
}
