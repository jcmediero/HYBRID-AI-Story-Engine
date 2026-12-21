package com.hybridai.storyengine

import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorCoreRulesTest {
    @Test
    fun narratorMustPreservePlayerAgencyAndCanonicalNames() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("NÚCLEO v10"))
        assertTrue(prompt.contains("No atribuyas al protagonista ninguna acción"))
        assertTrue(prompt.contains("nombres propios exactamente como figuran en la ficha"))
        assertTrue(prompt.contains("nunca los autocorrijas ni alternes variantes"))
    }


    @Test
    fun playerSovereigntyAndExplicitCorrectionsHaveHighestPromptPriority() {
        val prompt = NarratorCoreRules.toPromptText()
        val sovereignty = prompt.indexOf("SOBERANÍA DEL PROTAGONISTA")
        val corrections = prompt.indexOf("CORRECCIONES Y ESTADOS EXPLÍCITOS")
        val focus = prompt.indexOf("FOCO:")
        val creativity = prompt.indexOf("CREATIVIDAD:")

        assertTrue(sovereignty >= 0)
        assertTrue(corrections > sovereignty)
        assertTrue(focus > corrections)
        assertTrue(creativity > focus)
        assertTrue(prompt.contains("Tampoco amplíes, infieras, completes, reinterpretes ni contradigas"))
        assertTrue(prompt.contains("prevalece sobre perfiles de estilo, tono e intensidad"))
        assertTrue(prompt.contains("No sustituyas una emoción o intención expresamente indicada"))
    }

    @Test
    fun groupDebatesMustBeInteractiveAndActionableRatherThanParallelMonologues() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("debate grupal"))
        assertTrue(prompt.contains("reaccionen a argumentos previos"))
        assertTrue(prompt.contains("propongan medidas concretas con razones, costes o riesgos"))
        assertTrue(prompt.contains("no encadenes monólogos independientes"))
    }

    @Test
    fun narratorDialogueShouldBeNaturalAndAvoidDefaultPhilosophicalMonologues() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("NATURALIDAD Y VOZ PROPIA"))
        assertTrue(prompt.contains("diálogo cotidiano, directo y concreto por defecto"))
        assertTrue(prompt.contains("Evita moralejas, aforismos, reflexiones filosóficas"))
        assertTrue(prompt.contains("no compartas fórmulas, conclusiones ni metáforas entre personajes"))
        assertTrue(prompt.contains("DIÁLOGO HABLADO Y FLUIDEZ"))
        assertTrue(prompt.contains("deben sonar dichos en voz alta"))
        assertTrue(prompt.contains("No construyas cada intervención como un párrafo perfecto"))
        assertTrue(prompt.contains("Si una respuesta sencilla basta, termina ahí"))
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


    @Test
    fun narratorMustGiveNpcsAutonomyWithoutTakingPlayerAgency() {
        val prompt = NarratorCoreRules.toPromptText()
        assertTrue(prompt.contains("los personajes del mundo no son marionetas"))
        assertTrue(prompt.contains("Pueden iniciar conversaciones, tomar iniciativas"))
        assertTrue(prompt.contains("una desobediencia o giro importante necesita una causa verosímil"))
        assertTrue(prompt.contains("el mundo y los NPC pueden evolucionar aunque el protagonista no esté presente"))
        assertTrue(prompt.contains("el protagonista pertenece exclusivamente al jugador"))
        assertTrue(prompt.contains("deja sin resolver cómo responde el protagonista"))
        assertTrue(prompt.contains("ni narrar que este ceda"))
    }
}
