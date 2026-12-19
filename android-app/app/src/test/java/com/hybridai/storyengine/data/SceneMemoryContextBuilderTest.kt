package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneMemoryContextBuilderTest {
    @Test
    fun retrievalQueryUsesOnlyTheCurrentPlayerAction() {
        val action = "¿Qué insinúas, Liana?"
        val result = SceneMemoryContextBuilder.build(action)
        assertEquals(action, result)
    }

    @Test
    fun emptyPlayerActionDoesNotReuseNarratorGeneratedText() {
        val result = SceneMemoryContextBuilder.build("")
        assertEquals("", result)
    }

    @Test
    fun currentPlayerActionIsBoundedWithoutChangingItsBeginning() {
        val action = "Liana, informa. " + "detalle ".repeat(100)
        val result = SceneMemoryContextBuilder.build(action, maxChars = 32)
        assertEquals(action.take(32), result)
        assertTrue(result.startsWith("Liana, informa."))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveCharacterBudget() {
        SceneMemoryContextBuilder.build("acción", maxChars = 0)
    }
}
