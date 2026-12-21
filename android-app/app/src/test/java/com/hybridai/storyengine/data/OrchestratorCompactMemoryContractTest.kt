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
    fun rejectsUnknownCategoriesAndMoreThanTwoBlocks() {
        val unknownCategory = """{"memory_blocks":[{"category":"mystery_private","owner":"Ana","title":"Dato","content":"Secreto","confidence":"confirmed","importance":4,"known_by":["Ana"],"tags":[]}],"character_developments":[]}"""
        val threeBlocks = """{"memory_blocks":[{"category":"world","owner":"","title":"A","content":"a","confidence":"confirmed","importance":3,"known_by":[],"tags":[]},{"category":"world","owner":"","title":"B","content":"b","confidence":"confirmed","importance":3,"known_by":[],"tags":[]},{"category":"world","owner":"","title":"C","content":"c","confidence":"confirmed","importance":3,"known_by":[],"tags":[]}],"character_developments":[]}"""
        val missingPrivateOwner = """{"memory_blocks":[{"category":"secret","owner":"","title":"Secreto","content":"Dato privado","confidence":"confirmed","importance":3,"known_by":["Ana"],"tags":[]}],"character_developments":[]}"""
        val invalidConfidence = """{"memory_blocks":[{"category":"secret","owner":"Ana","title":"Secreto","content":"Dato privado","confidence":"rumor","importance":3,"known_by":["Ana"],"tags":[]}],"character_developments":[]}"""

        assertNull(StoryMemory.fromOrchestratorJson(unknownCategory))
        assertNull(StoryMemory.fromOrchestratorJson(threeBlocks))
        assertNull(StoryMemory.fromOrchestratorJson(missingPrivateOwner))
        assertNull(StoryMemory.fromOrchestratorJson(invalidConfidence))
    }

    @Test
    fun acceptsLegacyLocationCategoryAsSharedMemory() {
        val location = """{"memory_blocks":[{"category":"location","owner":"","title":"Fortaleza del norte","content":"La fortaleza está sobre el desfiladero.","confidence":"confirmed","importance":4,"known_by":[],"tags":["fortaleza"]}],"character_developments":[]}"""
        assertNotNull(StoryMemory.fromOrchestratorJson(location))
    }

    @Test
    fun compactPromptKeepsKnowledgeAndEvidenceRules() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        assertTrue(prompt.contains("known_by"))
        assertTrue(prompt.contains("evidence"))
        assertTrue(prompt.contains("memory_blocks"))
        assertTrue(prompt.length < 2200)
        assertTrue(prompt.contains("character_candidates"))
        assertTrue(prompt.contains("source_sequence"))
        assertTrue(prompt.contains("scene_presence"))
        assertTrue(prompt.contains("ordered no mueve"))
    }
}
