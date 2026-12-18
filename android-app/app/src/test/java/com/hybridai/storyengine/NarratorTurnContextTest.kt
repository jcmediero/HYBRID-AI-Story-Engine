package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorTurnContextTest {
    @Test
    fun keepsAllChangingContextAndPlayerActionInOneFinalMessage() {
        val result = buildNarratorTurnMessage(
            continuity = "Ecequiel conserva la llave.",
            selectedMemoryBlocks = "Lysandra desconoce el origen de la llave.",
            identities = "Liana es la hermana de Ecequiel.",
            personality = "Lysandra mantiene su carácter reservado.",
            playerInstructions = listOf("(Mantén el misterio)", "   "),
            turnDirective = "",
            playerAction = "Pregunto a Lysandra por la llave."
        )

        assertTrue(result.contains("CONTINUIDAD CANÓNICA:"))
        assertTrue(result.contains("MEMORIA SEGMENTADA RECUPERADA:"))
        assertTrue(result.contains("IDENTIDADES:"))
        assertTrue(result.contains("PERSONALIDAD:"))
        assertTrue(result.contains("(Mantén el misterio)"))
        assertTrue(result.contains("Pregunto a Lysandra por la llave."))
        assertTrue(result.indexOf("CONTEXTO DE REFERENCIA") < result.indexOf("ACCIÓN DEL JUGADOR"))
        assertEquals(1, Regex("Pregunto a Lysandra por la llave\\.").findAll(result).count())
        assertFalse(result.substring(result.indexOf("ACCIÓN DEL JUGADOR")).contains("CONTEXTO DE REFERENCIA"))
    }

    @Test
    fun omitsEmptySectionsAndPreservesOpeningDirective() {
        val result = buildNarratorTurnMessage(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            personality = "",
            playerInstructions = emptyList(),
            turnDirective = "APERTURA: presenta el entorno sin decidir acciones del protagonista.",
            playerAction = ""
        )

        assertFalse(result.contains("CONTEXTO DE REFERENCIA"))
        assertFalse(result.contains("IDENTIDADES:"))
        assertTrue(result.startsWith("APERTURA:"))
        assertTrue(result.contains("sin decidir acciones del protagonista"))
    }

    @Test
    fun preservesContinuationDirectiveAlongsidePlayerAction() {
        val result = buildNarratorTurnMessage(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            personality = "",
            playerInstructions = emptyList(),
            turnDirective = "CONTINUACIÓN: retoma el punto exacto.",
            playerAction = ""
        )

        assertEquals("CONTINUACIÓN: retoma el punto exacto.", result)
    }

    @Test
    fun placesDirectSpeakerAndSceneControlsAfterThePlayerAction() {
        val result = buildNarratorTurnMessage(
            continuity = "La frontera sigue en disputa.",
            selectedMemoryBlocks = "",
            identities = "Murray es un general lagarto.",
            personality = "",
            playerInstructions = emptyList(),
            turnDirective = listOf(
                "CONTINUACIÓN: retoma el punto exacto.",
                "FIDELIDAD A LAS ÓRDENES: conserva las cantidades.",
                "INTERLOCUTORES DIRECTOS: Murray, Belfish.",
                "FORMATO DE RESPUESTA OBLIGATORIO: emite un bloque por interlocutor.",
                "FUERA DE ESCENA SEGÚN EL ESTADO CANÓNICO: Liana."
            ).joinToString("\n"),
            playerAction = "Murray y Belfish, informadme por separado."
        )

        val actionIndex = result.indexOf("Murray y Belfish, informadme por separado.")
        val priorityIndex = result.indexOf("DIRECTIVAS PRIORITARIAS DE EJECUCIÓN")
        assertTrue(actionIndex >= 0)
        assertTrue(priorityIndex > actionIndex)
        assertTrue(result.contains("INTERLOCUTORES DIRECTOS: Murray, Belfish."))
        assertTrue(result.contains("FUERA DE ESCENA SEGÚN EL ESTADO CANÓNICO: Liana."))
        assertFalse(result.substring(priorityIndex).contains("CONTINUACIÓN:"))
        assertTrue(result.indexOf("CONTEXTO DE REFERENCIA") < actionIndex)
    }

    @Test
    fun detectsRegenerationAsReplayOfExistingPlayerAction() {
        assertTrue(isExistingPlayerTurnReplay(
            addUserMessage = false,
            isOpening = false,
            isContinuation = false,
            promptText = "Pregunto por la llave."
        ))
    }

    @Test
    fun doesNotTreatNewTurnsOpeningsOrContinuationsAsRegeneration() {
        assertFalse(isExistingPlayerTurnReplay(true, false, false, "Nueva acción"))
        assertFalse(isExistingPlayerTurnReplay(false, true, false, ""))
        assertFalse(isExistingPlayerTurnReplay(false, false, true, ""))
        assertFalse(isExistingPlayerTurnReplay(false, false, false, ""))
    }

    @Test
    fun boundsLongPlayerActionWhilePreservingItsBeginningAndEnding() {
        val raw = "INICIO " + "x".repeat(2400) + " ORDEN FINAL: Murray, informa."
        val excerpt = excerptPlayerActionForPrompt(raw)

        assertTrue(excerpt.length <= 1800)
        assertTrue(excerpt.startsWith("INICIO"))
        assertTrue(excerpt.contains("fragmento intermedio omitido"))
        assertTrue(excerpt.endsWith("ORDEN FINAL: Murray, informa."))
    }

    @Test
    fun keepsShortPlayerActionsUnchanged() {
        val raw = "Murray, informa."
        assertEquals(raw, excerptPlayerActionForPrompt(raw))
    }

    @Test
    fun addsSafeFallbackWhenNoContextOrDirectiveExists() {
        val result = buildNarratorTurnMessage(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            personality = "",
            playerInstructions = emptyList(),
            turnDirective = "",
            playerAction = ""
        )

        assertEquals("Continúa desde el último acontecimiento, sin resumir lo anterior.", result)
    }
}
