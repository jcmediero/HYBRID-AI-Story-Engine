package com.hybridai.storyengine

import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorCoreRulesTest {
    @Test
    fun narratorMustPreservePlayerAgencyAndCanonicalNames() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("NÚCLEO v5"))
        assertTrue(prompt.contains("No atribuyas al protagonista ninguna acción"))
        assertTrue(prompt.contains("nombres propios exactamente como figuran en la ficha"))
        assertTrue(prompt.contains("nunca los autocorrijas ni alternes variantes"))
    }

    @Test
    fun narratorMustPreserveEstablishedPhysicalState() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("ropa, desnudez, heridas, postura, rasgos físicos y objetos establecidos"))
        assertTrue(prompt.contains("hasta que un cambio explícito los modifique"))
    }

    @Test
    fun narratorMustTreatTransientActionsAsFiniteAndAdvanceTheScene() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("gestos y contactos físicos como acontecimientos con principio y final"))
        assertTrue(prompt.contains("no lo repitas ni mantengas indefinidamente"))
        assertTrue(prompt.contains("sin atribuir al protagonista una decisión nueva"))
        assertTrue(prompt.contains("no vuelvas a presentar como novedad lo que ya está establecido"))
        assertTrue(prompt.contains("Cada respuesta debe aportar una reacción"))
    }

    @Test
    fun narratorMustRevealBackstoryGraduallyAndAdvanceNpcDialogue() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("mediante pistas graduales"))
        assertTrue(prompt.contains("no confirmes prematuramente misterios"))
        assertTrue(prompt.contains("los NPC responden a lo que se les pregunta"))
        assertTrue(prompt.contains("No repitas frases, advertencias o evasivas ya utilizadas"))
    }

}
