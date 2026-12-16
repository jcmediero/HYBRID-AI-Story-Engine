package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrchestratorJsonExtractorTest {
    @Test
    fun extractsObjectSurroundedByPlainText() {
        val json = """{"summary":"ok","facts":[]}"""
        assertEquals(json, OrchestratorJsonExtractor.extractSingleObject("Respuesta:\n$json\nFin"))
    }

    @Test
    fun bracesInsideJsonStringsDoNotChangeNesting() {
        val json = """{"summary":"La puerta muestra {dos} símbolos","facts":["Una llave } antigua"]}"""
        assertEquals(json, OrchestratorJsonExtractor.extractSingleObject(json))
    }

    @Test
    fun escapedQuotesAndBackslashesDoNotEndAJsonString() {
        val json = """{"summary":"Dijo \"abre {la puerta}\" y siguió","facts":["ruta \\ archivo"]}"""
        assertEquals(json, OrchestratorJsonExtractor.extractSingleObject(json))
    }

    @Test
    fun rejectsTruncatedObject() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("{\"summary\":\"incompleto\""))
    }

    @Test
    fun rejectsTwoConcatenatedObjects() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("""{"summary":"uno"} {"summary":"dos"}"""))
    }

    @Test
    fun rejectsTrailingStrayBrace() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("""{"summary":"ok"} }"""))
    }

    @Test
    fun rejectsEarlierBraceFragmentInsteadOfSkippingToLaterObject() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("Fragmento {incompleto}; respuesta: " + """{"summary":"ok"}"""))
    }

    @Test
    fun rejectsOpeningBraceInsideTrailingComment() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("""{"summary":"ok"} comentario {pendiente}"""))
    }

    @Test
    fun rejectsInputWithoutObject() {
        assertNull(OrchestratorJsonExtractor.extractSingleObject("sin respuesta estructurada"))
    }
}
