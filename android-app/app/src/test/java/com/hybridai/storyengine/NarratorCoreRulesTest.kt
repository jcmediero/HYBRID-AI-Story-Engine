package com.hybridai.storyengine

import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorCoreRulesTest {
    @Test
    fun narratorMustPreservePlayerAgencyAndCanonicalNames() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("NÚCLEO v3"))
        assertTrue(prompt.contains("nunca decidas ni inventes"))
        assertTrue(prompt.contains("grafía canónica exacta de nombres propios"))
        assertTrue(prompt.contains("alias solo si están establecidos"))
    }

    @Test
    fun narratorMustPreserveEstablishedPhysicalState() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("ropa, heridas, postura, rasgos físicos y objetos establecidos"))
        assertTrue(prompt.contains("hasta que un cambio explícito los modifique"))
    }

    @Test
    fun narratorMustRevealBackstoryGraduallyAndAdvanceNpcDialogue() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("gradualmente mediante pistas"))
        assertTrue(prompt.contains("sin adelantar explicaciones decisivas"))
        assertTrue(prompt.contains("Cada intervención de un NPC"))
        assertTrue(prompt.contains("evita evasivas vacías y frases repetidas"))
    }
}
