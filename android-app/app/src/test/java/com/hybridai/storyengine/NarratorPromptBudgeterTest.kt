package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorPromptBudgeterTest {

    @Test
    fun compactsStoryConfigurationBeforeCanonicalContinuityAndRecentDialogue() {
        val configuration = "VOZ Y PREMISA " + "c".repeat(900)
        val continuity = "CANONICAL_LOCATION: throne room"
        val history = listOf(
            "user" to "PLAYER_ORDER_1",
            "assistant" to "NPC_REPLY_1",
            "user" to "PLAYER_ORDER_2",
            "assistant" to "NPC_REPLY_2"
        )
        val parts = NarratorPromptParts(
            continuity = continuity,
            selectedMemoryBlocks = "",
            identities = "",
            personality = configuration,
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, responde directamente."
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 430
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.fits)
        assertTrue(result.trimmedSections.contains("configuración narrativa"))
        assertTrue(result.parts.personality.length < configuration.length)
        assertTrue(result.parts.continuity.contains("CANONICAL_LOCATION"))
        assertEquals(history, result.history)
        assertTrue(result.parts.turnDirective.contains("Murray"))
        assertTrue(result.parts.playerAction.contains("responde directamente"))
    }

    @Test
    fun canonicalContinuityIsNeverCompactedWhenTheFourMessageFloorPreventsPruning() {
        val history = listOf(
            "user" to "RECENT_PLAYER_TURN",
            "assistant" to "RECENT_NPC_REPLY",
            "user" to "LATEST_PLAYER_TURN",
            "assistant" to "LATEST_NPC_REPLY"
        )
        val continuity = "RESUMEN: La ciudad está rodeada.\nLUGARES:\n- Fortaleza norte\nHECHOS CANÓNICOS:\n- Murray descubrió una emboscada."
        val parts = NarratorPromptParts(
            continuity = continuity,
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, responde."
        )
        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 100
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertFalse(result.fits)
        assertEquals(continuity, result.parts.continuity)
        assertEquals(history, result.history)
        assertTrue(result.parts.continuity.contains("LUGARES:"))
        assertTrue(result.parts.continuity.contains("HECHOS CANÓNICOS:"))
    }

    @Test
    fun removesOldestHistoryBeforeTouchingCanonicalContinuity() {
        val history = listOf(
            "user" to "OLDER_PLAYER_TURN " + "u".repeat(80),
            "assistant" to "OLDER_NPC_REPLY " + "r".repeat(80),
            "user" to "MIDDLE_PLAYER_TURN",
            "assistant" to "MIDDLE_NPC_REPLY",
            "user" to "RECENT_PLAYER_TURN",
            "assistant" to "RECENT_NPC_REPLY"
        )
        val continuity = "RESUMEN: La ciudad está rodeada.\nLUGARES:\n- Fortaleza norte\nHECHOS CANÓNICOS:\n- Murray descubrió una emboscada."
        val parts = NarratorPromptParts(
            continuity = continuity,
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, responde."
        )
        val fullLength = "SYSTEM".length + history.sumOf { it.second.length } + parts.buildMessage().length
        val oldestTurnLength = history.take(2).sumOf { it.second.length }
        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = fullLength - oldestTurnLength + 1
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.fits)
        assertEquals(continuity, result.parts.continuity)
        assertEquals(2, result.removedHistoryMessages)
        assertEquals(history.drop(2), result.history)
    }

    @Test
    fun removesOldestHistoryBeforeTouchingRecentTurns() {
        val history = (1..6).map { index ->
            (if (index % 2 == 0) "assistant" else "user") to "HISTORY_$index " + "x".repeat(35)
        }
        val parts = NarratorPromptParts(
            // No optional context remains to compact, so this exercises whole-turn pruning.
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, responde ahora."
        )

        val fullLength = "SYSTEM".length + history.sumOf { it.second.length } + parts.buildMessage().length
        val oldestTurnLength = history.take(2).sumOf { it.second.length }
        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = fullLength - oldestTurnLength + 1
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.removedHistoryMessages >= 2)
        assertTrue(result.history.size >= 4)
        assertTrue(result.history.last().second.contains("HISTORY_6"))
        assertTrue(result.history.zipWithNext().all { (left, right) -> left.first != right.first })
        assertTrue(result.parts.playerAction.contains("Murray, responde ahora."))
        assertTrue(result.promptTokens <= result.maximumPromptTokens)
    }


    @Test
    fun neverSilentlyRemovesTheFourMostRecentMessagesWhenPromptCannotFit() {
        val history = (1..6).map { index ->
            (if (index % 2 == 0) "assistant" else "user") to "RECENT_$index " + "x".repeat(100)
        }
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "MANDATORY_DIRECTIVE",
            playerAction = "MANDATORY_ACTION " + "y".repeat(220)
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 100
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertFalse(result.fits)
        assertEquals(4, result.history.size)
        assertEquals(listOf("user", "assistant", "user", "assistant"), result.history.map { it.first })
        assertTrue(result.history.all { it.second.length >= 72 })
        assertTrue(result.history.last().second.contains("RECENT_6"))
        assertTrue(result.parts.playerAction.startsWith("MANDATORY_ACTION"))
        assertTrue(result.parts.turnDirective.contains("MANDATORY_DIRECTIVE"))
        assertTrue("historial reciente" in result.trimmedSections)
    }


    @Test
    fun historyCompactionPreservesTheBeginningAndEndOfEachRetainedMessage() {
        val history = listOf(
            "user" to "ORDER_START_" + "a".repeat(100) + "_ORDER_END",
            "assistant" to "REPLY_START_" + "b".repeat(100) + "_REPLY_END",
            "user" to "FOLLOWUP_START_" + "c".repeat(100) + "_FOLLOWUP_END",
            "assistant" to "LAST_START_" + "d".repeat(100) + "_LAST_END"
        )
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "KEEP_DIRECTIVE",
            playerAction = "CURRENT_ACTION"
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 260
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.trimmedSections.contains("historial reciente"))
        assertTrue(result.history.all { it.second.contains("[…]") })
        assertTrue(result.history[0].second.startsWith("ORDER_START_"))
        assertTrue(result.history[0].second.endsWith("_ORDER_END"))
        assertTrue(result.history[1].second.startsWith("REPLY_START_"))
        assertTrue(result.history[1].second.endsWith("_REPLY_END"))
        assertTrue(result.history[2].second.startsWith("FOLLOWUP_START_"))
        assertTrue(result.history[2].second.endsWith("_FOLLOWUP_END"))
        assertTrue(result.history[3].second.startsWith("LAST_START_"))
        assertTrue(result.history[3].second.endsWith("_LAST_END"))
    }

    @Test
    fun completeTurnRemovalNeverCrossesTheFourMessageFloor() {
        val history = (1..5).map { index ->
            (if (index % 2 == 0) "assistant" else "user") to "ODD_$index " + "x".repeat(90)
        }
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "KEEP_DIRECTIVE",
            playerAction = "KEEP_ACTION " + "y".repeat(200)
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 100
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertFalse(result.fits)
        assertEquals(5, result.history.size)
        assertEquals(listOf("user", "assistant", "user", "assistant", "user"), result.history.map { it.first })
        assertTrue(result.history.all { it.second.length >= 72 })
    }


    @Test
    fun removesAllAssistantSegmentsFromAnOldestMultiSpeakerTurnTogether() {
        val history = listOf(
            "user" to "FIRST_PLAYER_TURN " + "u".repeat(80),
            "assistant" to "MURRAY_REPLY " + "m".repeat(80),
            "assistant" to "BELFISH_REPLY " + "b".repeat(80),
            "assistant" to "LIANA_REPLY " + "l".repeat(80),
            "user" to "SECOND_PLAYER_TURN " + "v".repeat(35),
            "assistant" to "SECOND_REPLY " + "r".repeat(35),
            "user" to "THIRD_PLAYER_TURN " + "w".repeat(35),
            "assistant" to "THIRD_REPLY " + "s".repeat(35)
        )
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "DIRECTIVE",
            playerAction = "CURRENT_ACTION"
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = history,
                parts = parts,
                maxPromptTokens = 500
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.fits)
        assertEquals(4, result.removedHistoryMessages)
        assertEquals(4, result.history.size)
        assertTrue(result.history.first().second.startsWith("SECOND_PLAYER_TURN"))
        assertTrue(result.history.none { it.second.contains("MURRAY_REPLY") })
        assertTrue(result.history.none { it.second.contains("BELFISH_REPLY") })
        assertTrue(result.history.none { it.second.contains("LIANA_REPLY") })
    }

    // The leading memory anchor must survive compaction even under a tight budget.
    @Test
    fun compactsOptionalContextButNeverCutsPlayerActionOrTurnDirective() {
        val parts = NarratorPromptParts(
            continuity = "CONTINUITY " + "c".repeat(500),
            selectedMemoryBlocks = "MURRAY_PRIVATE_MEMORY\n" + "m".repeat(400) + "\nREGLAS DE CERTEZA Y CONOCIMIENTO: no transfieras secretos.",
            identities = "MURRAY_IDENTITY " + "i".repeat(500),
            playerInstructions = listOf("PROTAGONIST_SOVEREIGNTY: Never invent the player's actions, thoughts, feelings, or decisions."),
            turnDirective = "PRIVATE WHISPER: only Murray can hear.",
            playerAction = "Murray, te hablo al oído."
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = emptyList(),
                parts = parts,
                maxPromptTokens = 1200
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.trimmedSections.isNotEmpty())
        assertTrue(result.parts.turnDirective.contains("only Murray can hear"))
        assertTrue(result.parts.playerInstructions.any { it.contains("PROTAGONIST_SOVEREIGNTY") })
        assertTrue(result.parts.playerAction.contains("Murray, te hablo al oído."))
        assertTrue(result.parts.selectedMemoryBlocks.contains("MURRAY_PRIVATE_MEMORY"))
        assertTrue(result.parts.selectedMemoryBlocks.contains("REGLAS DE CERTEZA Y CONOCIMIENTO"))
        assertTrue(result.parts.identities.startsWith("MURRAY_IDENTITY"))
        assertTrue(result.promptTokens <= result.maximumPromptTokens)
    }

    @Test
    fun reportsUnfitWhenMandatoryPlayerActionCannotFitWithoutTruncation() {
        val action = "MANDATORY_ACTION " + "x".repeat(500)
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = "",
            turnDirective = "MANDATORY_DIRECTIVE",
            playerAction = action
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM " + "s".repeat(300),
                history = emptyList(),
                parts = parts,
                maxPromptTokens = 100
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertFalse(result.fits)
        assertEquals(action, result.parts.playerAction)
        assertTrue(result.parts.turnDirective.contains("MANDATORY_DIRECTIVE"))
    }

    @Test
    fun memoryCompactionPreservesLatestLocationAndKnowledgeRules() {
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "OLDER OPTIONAL FACTS " + "o".repeat(300) +
                "\n[LOCATION · Fortaleza actual · HECHO CONFIRMADO]\n" +
                "Estado temporal: último dato de ubicación registrado. Solo un evento posterior explícito puede sustituir esta referencia.\n" +
                "El grupo se encuentra en la Fortaleza actual.\n" +
                "[EVENT · Escudo · HECHO CONFIRMADO]\n" +
                "Murray examina el escudo de plata.\n" +
                "REGLAS DE CERTEZA Y CONOCIMIENTO: no transfieras secretos.",
            identities = "NPC_IDENTITIES " + "i".repeat(500),
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, ¿qué ves?"
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = emptyList(),
                parts = parts,
                maxPromptTokens = 900
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.fits)
        assertTrue(result.parts.selectedMemoryBlocks.contains("Fortaleza actual"))
        assertTrue(result.parts.selectedMemoryBlocks.contains("último dato de ubicación registrado"))
        assertTrue(result.parts.selectedMemoryBlocks.contains("REGLAS DE CERTEZA Y CONOCIMIENTO"))
    }

    @Test
    fun identityCompactionRemovesWholeTrailingNpcBlocksWithoutCuttingTheFirstProfile() {
        val system = "SYSTEM"
        val firstBlock = "PERSONAJE · Murray · ID 1\nIdentidad estable: Murray es un general pragmático.\nBiografía confirmada: Murray conoce la frontera norte."
        val secondBlock = "PERSONAJE · Liana · ID 2\nIdentidad estable: Liana es una consejera sabia.\nBiografía confirmada: Liana conoce los secretos de la corte."
        val identities = "REPARTO REGISTRADO: Murray, Liana\nIDENTIDADES INDIVIDUALES ACTIVAS\nSEPARACIÓN DE VOCES\n$firstBlock\n\n$secondBlock"
        val parts = NarratorPromptParts(
            continuity = "",
            selectedMemoryBlocks = "",
            identities = identities,
            turnDirective = "DIRECT SPEAKER: Murray",
            playerAction = "Murray, responde."
        )
        val fullLength = system.length + parts.buildMessage().length
        val secondBlockLength = secondBlock.length + 2
        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = system,
                history = emptyList(),
                parts = parts,
                maxPromptTokens = fullLength - secondBlockLength + 5
            ) { prompt, messages -> prompt.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.fits)
        assertTrue(result.parts.identities.contains("PERSONAJE · Murray"))
        assertTrue(result.parts.identities.contains("Biografía confirmada: Murray conoce la frontera norte."))
        assertFalse(result.parts.identities.contains("PERSONAJE · Liana"))
        assertFalse(result.parts.identities.contains("Liana es una consejera sabia"))
    }


    @Test
    fun memoryCompactionPreservesCanonicalLocationEventsAndKnowledgeRules() {
        val memory = """
            [CHARACTER · Murray · HECHO CONFIRMADO]
            Descripción estable: general lagarto, profesional y perfeccionista.

            [LOCATION · Murray · HECHO CONFIRMADO]
            Estado del desplazamiento: EN TRÁNSITO.
            Origen: sala del trono
            Destino: sala oeste
            Orden temporal: secuencia 18; fuente narrator.
            Evidencia literal: «Murray sale de la sala del trono y se dirige a la sala oeste.»

            [EVENT · Murray · HECHO CONFIRMADO]
            Estado del acontecimiento: CONFIRMADO.
            Orden temporal: secuencia 20; fuente narrator.
            Evidencia literal: «Murray descubre una emboscada en el paso norte.»

            REGLAS DE CERTEZA Y CONOCIMIENTO: los rumores no son hechos.
        """.trimIndent()
        val parts = NarratorPromptParts(
            continuity = "CONTINUIDAD " + "x".repeat(300),
            selectedMemoryBlocks = memory,
            identities = "",
            turnDirective = "DIRECTIVA OBLIGATORIA",
            playerAction = "ACCIÓN ACTUAL"
        )

        val result = kotlinx.coroutines.runBlocking {
            NarratorPromptBudgeter.fit(
                systemPrompt = "SYSTEM",
                history = emptyList(),
                parts = parts,
                maxPromptTokens = 240
            ) { system, messages -> system.length + messages.sumOf { it.second.length } }
        }

        assertTrue(result.trimmedSections.contains("memoria segmentada"))
        assertTrue(result.parts.selectedMemoryBlocks.contains("Estado del desplazamiento: EN TRÁNSITO."))
        assertTrue(result.parts.selectedMemoryBlocks.contains("Estado del acontecimiento: CONFIRMADO."))
        assertTrue(result.parts.selectedMemoryBlocks.contains("REGLAS DE CERTEZA Y CONOCIMIENTO:"))
        assertFalse(result.parts.selectedMemoryBlocks.contains("\\n\\n"))
    }

}
