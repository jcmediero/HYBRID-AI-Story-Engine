package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptBudgeterTest {
    @Test
    fun keepsTheWholePendingBatchAndFitsWithinThePromptBudget() {
        val pending = "USER: action one\nASSISTANT: consequence one\nUSER: action two"
        val prompt = OrchestratorPromptBudgeter.build(
            instructions = "CORE INSTRUCTIONS AND JSON SCHEMA",
            pendingEvents = pending,
            optionalSections = listOf(
                OrchestratorPromptBudgeter.OptionalSection("PREMISA", "P".repeat(900), 300),
                OrchestratorPromptBudgeter.OptionalSection("MEMORIA", "M".repeat(900), 500),
                OrchestratorPromptBudgeter.OptionalSection("CONTEXTO RECIENTE", "R".repeat(900), 900)
            ),
            maxChars = 700
        )
        assertTrue(prompt.length <= 700)
        assertTrue(prompt.contains(pending))
        assertTrue(prompt.contains("CORE INSTRUCTIONS AND JSON SCHEMA"))
    }

    @Test
    fun rejectsMandatoryEventsThatCannotFitInsteadOfSilentlyDroppingThem() {
        try {
            OrchestratorPromptBudgeter.build(
                instructions = "CORE",
                pendingEvents = "P".repeat(100),
                optionalSections = emptyList(),
                maxChars = 50
            )
            throw AssertionError("Expected mandatory prompt overflow")
        } catch (_: IllegalArgumentException) {
            // Expected: caller must leave the recovery cursor unchanged.
        }
    }

    @Test
    fun exactTokenBudgetTrimsOptionalSectionsButPreservesEveryPendingEvent() {
        val pending = "USER: " + "P".repeat(280) + "\\nASSISTANT: " + "Q".repeat(280)
        val instructions = "CORE INSTRUCTIONS AND REQUIRED JSON SCHEMA"
        val result = kotlinx.coroutines.runBlocking {
            OrchestratorPromptBudgeter.fitToTokenBudget(
                instructions = instructions,
                pendingEvents = pending,
                optionalSections = listOf(
                    OrchestratorPromptBudgeter.OptionalSection("PREMISA", "HIGH_PRIORITY " + "H".repeat(300), 320),
                    OrchestratorPromptBudgeter.OptionalSection("STORYLINE", "LOW_PRIORITY " + "L".repeat(800), 800)
                ),
                maxPromptTokens = 800,
                countTokens = { it.length }
            )
        }

        assertTrue(result.fits)
        assertTrue(result.prompt.contains(pending))
        assertTrue(result.prompt.contains(instructions))
        assertTrue(result.prompt.contains("HIGH_PRIORITY"))
        assertTrue(result.removedOptionalCharacters > 0)
        assertTrue(result.promptTokens <= result.maximumPromptTokens)
    }

    @Test
    fun exactTokenBudgetFailsClosedWhenMandatoryRecoveryBatchIsTooLarge() {
        val pending = "USER: " + "P".repeat(800)
        val result = kotlinx.coroutines.runBlocking {
            OrchestratorPromptBudgeter.fitToTokenBudget(
                instructions = "CORE INSTRUCTIONS",
                pendingEvents = pending,
                optionalSections = listOf(
                    OrchestratorPromptBudgeter.OptionalSection("STORYLINE", "OPTIONAL", 100)
                ),
                maxPromptTokens = 200,
                countTokens = { it.length }
            )
        }

        assertTrue(!result.fits)
        assertTrue(result.prompt.contains(pending))
        assertTrue(result.prompt.contains("CORE INSTRUCTIONS"))
    }
}
