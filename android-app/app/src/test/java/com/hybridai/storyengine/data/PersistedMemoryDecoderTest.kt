package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

class PersistedMemoryDecoderTest {
    @Test
    fun acceptsLegacyStoryMemoryWithOnlyRecognizedFields() {
        val parsed = PersistedMemoryDecoder.parseStoryMemory(
            """{"summary":"Recuerdo antiguo","facts":["El puente cayó"]}"""
        )
        assertEquals("Recuerdo antiguo", parsed.summary)
        assertEquals(listOf("El puente cayó"), parsed.facts)
    }

    @Test
    fun acceptsAnEmptyLegacyStoryMemoryWhenItsShapeIsRecognized() {
        val parsed = PersistedMemoryDecoder.parseStoryMemory("""{"summary":"","facts":[]}""")
        assertEquals("", parsed.summary)
        assertEquals(emptyList<String>(), parsed.facts)
    }

    @Test
    fun rejectsMalformedPersistedJson() {
        assertThrows(Exception::class.java) {
            PersistedMemoryDecoder.parseStoryMemory("""{"summary":""")
        }
        assertThrows(Exception::class.java) {
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":""")
        }
        assertThrows(Exception::class.java) {
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":""")
        }
        assertThrows(Exception::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory("""{"directives":""")
        }
    }

    @Test
    fun rejectsStoryMemoryWithoutRecognizedFields() {
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseStoryMemory("""{"unknown":"value"}""")
        }
    }

    @Test
    fun rejectsMalformedStoryMemoryArraysInsteadOfDroppingEntries() {
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseStoryMemory("""{"facts":"not-an-array"}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseStoryMemory("""{"facts":["valid",42]}""")
        }
    }

    @Test
    fun rejectsStoryMemoryArraysAndStringsThatWouldBeTruncated() {
        val tooManyFacts = (1..16).joinToString(",") { "\"fact-$it\"" }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseStoryMemory("""{"facts":[$tooManyFacts]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseStoryMemory(
                JSONObject().put("summary", "x".repeat(1501)).toString()
            )
        }
    }

    @Test
    fun acceptsEmptyAndLegacySegmentedMemoryShapes() {
        assertEquals(
            0,
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":[]}""").blocks.size
        )
        val legacy = """{"memory_blocks":[{"title":"El pacto","content":"Se firmó bajo la torre."}]}"""
        val parsed = PersistedMemoryDecoder.parseSegmentedMemory(legacy)
        assertEquals(1, parsed.blocks.size)
        assertEquals("El pacto", parsed.blocks.single().title)
    }

    @Test
    fun rejectsMalformedSegmentedBlocksAndNestedArrays() {
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":[{"title":"A","content":"B","tags":"not-array"}]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":[{"title":"A","content":""}]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":[{"title":"A","content":"B","known_by":[42]}]}""")
        }
    }

    @Test
    fun rejectsSegmentedMemoryBeyondRetentionLimit() {
        val block = """{"title":"T","content":"C"}"""
        val blocks = (1..501).joinToString(",") { block }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseSegmentedMemory("""{"blocks":[$blocks]}""")
        }
    }

    @Test
    fun acceptsEmptyAndValidNarrativeMemory() {
        assertEquals(
            0,
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":[]}""").characters.size
        )
        val parsed = PersistedMemoryDecoder.parseNarrativeMemory(
            """{"characters":[{"name":"Liana","aliases":["consejera"],"relationship":"aliada","confidence":"confirmed","evidence":"El jugador la presentó."}]}"""
        )
        assertEquals("Liana", parsed.characters.single().name)
    }

    @Test
    fun rejectsMalformedNarrativeIdentityAndAliases() {
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":[{"name":"Liana","aliases":"consejera"}]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":[{"name":"Liana","aliases":["consejera","consejera"]}]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":[{"name":""}]}""")
        }
    }

    @Test
    fun rejectsNarrativeMemoryBeyondIdentityLimit() {
        val characters = (1..25).joinToString(",") { """{"name":"NPC-$it"}""" }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parseNarrativeMemory("""{"characters":[$characters]}""")
        }
    }

    @Test
    fun acceptsEmptyPersonalityMemoryAndLegacySingleCollection() {
        assertEquals(
            0,
            PersistedMemoryDecoder.parsePersonalityMemory(
                """{"directives":[],"evolution":[]}"""
            ).directives.size
        )
        val legacy = """{"directives":[{"target":"Liana","instruction":"Habla con ironía."}]}"""
        assertEquals(
            1,
            PersistedMemoryDecoder.parsePersonalityMemory(legacy).directives.size
        )
    }

    @Test
    fun rejectsMalformedPersonalityRecordsAndUnknownEvolutionStates() {
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory("""{"directives":[{"target":"Liana"}]}""")
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory(
                """{"evolution":[{"target":"Liana","change":"Cambio","evidence":"Escena","status":"permanent"}]}"""
            )
        }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory("""{"directives":"broken"}""")
        }
    }

    @Test
    fun rejectsPersonalityMemoryBeyondEitherRetentionLimit() {
        val directive = """{"target":"NPC","instruction":"Mantén la calma."}"""
        val directives = (1..25).joinToString(",") { directive }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory("""{"directives":[$directives]}""")
        }
        val evolution = """{"target":"NPC","change":"Cambio","evidence":"Prueba"}"""
        val evolutions = (1..33).joinToString(",") { evolution }
        assertThrows(IllegalStateException::class.java) {
            PersistedMemoryDecoder.parsePersonalityMemory("""{"evolution":[$evolutions]}""")
        }
    }
}
