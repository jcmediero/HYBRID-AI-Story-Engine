package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneMemoryContextBuilderTest {
    @Test
    fun combinesCurrentActionWithOnlyImmediateNarratorContext() {
        val result = SceneMemoryContextBuilder.build(
            currentPlayerAction = "Ana entra en la biblioteca.",
            previousNarratorReply = "Leila espera junto a la ventana."
        )
        assertTrue(result.contains("Ana entra en la biblioteca."))
        assertTrue(result.contains("Leila espera junto a la ventana."))
    }

    @Test
    fun currentPlayerActionHasPriorityWhenContextBudgetIsTight() {
        val result = SceneMemoryContextBuilder.build(
            currentPlayerAction = "Ana pregunta por el secreto.",
            previousNarratorReply = "x".repeat(100),
            maxChars = 32
        )
        assertTrue(result.endsWith("Ana pregunta por el secreto."))
        assertEquals(32, result.length)
    }

    @Test
    fun emptyCurrentActionUsesOnlyImmediateNarratorReply() {
        val result = SceneMemoryContextBuilder.build(
            currentPlayerAction = "",
            previousNarratorReply = "La puerta se abre lentamente."
        )
        assertEquals("La puerta se abre lentamente.", result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveCharacterBudget() {
        SceneMemoryContextBuilder.build("acción", "", maxChars = 0)
    }
    @Test
    fun oversizedCurrentActionPreservesItsBeginning() {
        val action = "Ana entra en la biblioteca y busca el mapa secreto. " + "detalle ".repeat(900)
        val result = SceneMemoryContextBuilder.build(action, "respuesta anterior", maxChars = 40)
        assertEquals(action.take(40), result)
        assertTrue(result.startsWith("Ana entra"))
    }

}
