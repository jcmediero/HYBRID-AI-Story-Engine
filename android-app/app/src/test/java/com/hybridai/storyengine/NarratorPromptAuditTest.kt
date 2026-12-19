package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorPromptAuditTest {
    @Test
    fun attributesHistoryOnlyToTheExactPostBudgetMessages() {
        val budget = NarratorPromptBudgetResult(
            history = listOf(
                "user" to "Murray, dame tu informe.",
                "assistant" to "Murray dijo: El informe está preparado."
            ),
            parts = NarratorPromptParts(
                continuity = "",
                selectedMemoryBlocks = "[EVENTO · Informe] Murray preparó el informe.",
                identities = "PERSONAJE · Murray",
                playerInstructions = emptyList(),
                turnDirective = "INTERLOCUTORES DIRECTOS: Murray.",
                playerAction = "Murray, dame tu informe."
            ),
            promptTokens = 3000,
            maximumPromptTokens = 3400,
            initialPromptTokens = 4500,
            removedHistoryMessages = 7,
            removedHistoryCharacters = 1458,
            trimmedSections = listOf("historial reciente")
        )

        val sections = NarratorPromptAudit.sourceSections("SYSTEM CORE", budget)

        assertEquals(
            "USER: Murray, dame tu informe.\nASSISTANT: Murray dijo: El informe está preparado.",
            sections["HISTORIAL_INYECTADO"]
        )
        assertEquals("[EVENTO · Informe] Murray preparó el informe.", sections["MEMORIA_SEGMENTADA"])
        assertEquals("PERSONAJE · Murray", sections["IDENTIDADES"])
        assertFalse(sections.containsKey("ESCENA_RECIENTE"))
    }

    @Test
    fun omitsEmptySectionsAndPreservesSystemAndTurnSources() {
        val budget = NarratorPromptBudgetResult(
            history = listOf("user" to "Liana, recoge las armas."),
            parts = NarratorPromptParts(
                continuity = "",
                selectedMemoryBlocks = "",
                identities = "",
                playerInstructions = listOf("", "(Mi voz era firme, no angustiada)"),
                turnDirective = "INTERLOCUTORES DIRECTOS: Liana.",
                playerAction = "Liana, recoge las armas."
            ),
            promptTokens = 100,
            maximumPromptTokens = 200,
            initialPromptTokens = 100,
            removedHistoryMessages = 0,
            removedHistoryCharacters = 0,
            trimmedSections = emptyList()
        )

        val sections = NarratorPromptAudit.sourceSections("SYSTEM EXACTO", budget)

        assertEquals("SYSTEM EXACTO", sections["SYSTEM_PROMPT"])
        assertTrue(sections.containsKey("INSTRUCCIONES_META"))
        assertEquals("INTERLOCUTORES DIRECTOS: Liana.", sections["DIRECTIVA_TURNO"])
        assertEquals("Liana, recoge las armas.", sections["ACCION_JUGADOR"])
        assertFalse(sections.containsKey("CONTINUIDAD"))
        assertFalse(sections.containsKey("MEMORIA_SEGMENTADA"))
        assertFalse(sections.containsKey("IDENTIDADES"))
    }
}
