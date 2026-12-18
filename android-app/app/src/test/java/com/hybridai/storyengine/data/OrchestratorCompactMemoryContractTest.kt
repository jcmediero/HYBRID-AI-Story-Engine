package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorCompactMemoryContractTest {
    @Test
    fun acceptsCompactNoChangeResponseWithoutAdvancingOnEmptyObject() {
        val noChange = StoryMemory.fromOrchestratorJson(
            """{"memory_blocks":[],"character_developments":[]}"""
        )

        assertNotNull(noChange)
        assertNull(StoryMemory.fromOrchestratorJson("{}"))
        assertNull(StoryMemory.fromOrchestratorJson("""{"memory_blocks":[]}"""))
        assertNull(StoryMemory.fromOrchestratorJson("""{"summary":"sin cambios"}"""))
    }

    @Test
    fun acceptsOneCompleteIncrementalCharacterBlock() {
        val raw = """{"memory_blocks":[{"category":"character","owner":"Murray","title":"Voz","content":"Habla con frases secas.","confidence":"confirmed","importance":4,"known_by":[],"tags":[]}],"character_developments":[]}"""
        val parsed = StoryMemory.fromOrchestratorJson(raw)
        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory())

        assertNotNull(parsed)
        assertEquals(1, merged.blocks.size)
        assertEquals("Murray", merged.blocks.single().owner)
        assertEquals("Habla con frases secas.", merged.blocks.single().content)
    }

    @Test
    fun rejectsMalformedBlockRatherThanCommittingItsRecoveryBatch() {
        val raw = """{"memory_blocks":[{"category":"character","owner":"Murray","title":"Voz","content":"Habla con frases secas."}],"character_developments":[]}"""
        assertNull(StoryMemory.fromOrchestratorJson(raw))
    }

    @Test
    fun compactPromptKeepsKnowledgeAndEvidenceRules() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        assertTrue(prompt.contains("known_by"))
        assertTrue(prompt.contains("evidencia"))
        assertTrue(prompt.contains("memory_blocks"))
        assertTrue(prompt.length < 1100)
    }
}
