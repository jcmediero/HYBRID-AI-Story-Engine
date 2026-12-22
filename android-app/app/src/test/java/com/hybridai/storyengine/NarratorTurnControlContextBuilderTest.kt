package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.StoryMemoryBlock
import com.hybridai.storyengine.data.WorldEventRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorTurnControlContextBuilderTest {
    private val murray = StoryCharacter(id = "murray", name = "Murray")
    private val belfish = StoryCharacter(id = "belfish", name = "Belfish")
    private val liana = StoryCharacter(id = "liana", name = "Liana")
    private val characters = listOf(murray, belfish, liana)

    @Test
    fun sceneIdentitySelectionIncludesPlayerEstablishedPresentNpcWithoutForcingDialogue() {
        val history = listOf(ChatMessage(role = "user", text = "Murray aparece ante mí."))
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = "La sala queda en silencio."
        )
        val dialogueContext = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = "La sala queda en silencio."
        )

        assertTrue(names.contains("Murray"))
        assertTrue(dialogueContext.contains("PRESENCIA CONFIRMADA EN EL ESTADO CANÓNICO: Murray"))
        assertFalse(dialogueContext.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun sceneIdentitySelectionExcludesNpcExplicitlySentAway() {
        val history = listOf(ChatMessage(role = "user", text = "Liana se marcha por el pasillo."))
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = "La sala queda en silencio."
        )

        assertFalse(names.contains("Liana"))
    }

    @Test
    fun narratorDialogueAloneDoesNotEstablishNpcPresence() {
        val unverifiedSpeaker = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = emptyList(),
            currentAction = "La conversación continúa."
        )
        val playerEstablished = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana aparece ante mí.")),
            currentAction = "La conversación continúa."
        )
        val departed = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana se marcha por el pasillo.")),
            currentAction = "La conversación continúa."
        )
        val staleAddress = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Murray, dame tu informe.")),
            currentAction = "Camino hacia el bosque."
        )

        assertFalse(unverifiedSpeaker.contains("Liana"))
        assertTrue(playerEstablished.contains("Liana"))
        assertFalse(departed.contains("Liana"))
        assertFalse(staleAddress.contains("Murray"))
    }

    @Test
    fun explicitPresenceAndAbsenceStatementsUpdateSceneMembership() {
        val present = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(
                role = "user",
                text = "Murray está presente y Belfish se encuentra aquí."
            )),
            currentAction = "La reunión comienza."
        )
        val absent = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(
                role = "user",
                text = "Murray está ausente y Belfish está fuera de escena."
            )),
            currentAction = "La reunión comienza."
        )

        assertTrue(present.contains("Murray"))
        assertTrue(present.contains("Belfish"))
        assertFalse(absent.contains("Murray"))
        assertFalse(absent.contains("Belfish"))
    }

    @Test
    fun negatedPresenceAndDepartureStatementsInvertSceneMembership() {
        val explicitlyNotPresent = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Murray aparece ante mí.")),
            currentAction = "Murray no está aquí."
        )
        val explicitlyNotLeaving = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Murray se marcha.")),
            currentAction = "Murray no se marcha."
        )

        assertFalse(explicitlyNotPresent.contains("Murray"))
        assertTrue(explicitlyNotLeaving.contains("Murray"))
    }

    @Test
    fun directAddressDoesNotReactivateAnNpcExplicitlyOutOfScene() {
        val history = listOf(ChatMessage(role = "user", text = "Liana se marcha por el pasillo."))
        val absentCall = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = "Liana, responde"
        )
        val summonCommands = listOf(
            "Liana, ven",
            "Liana, ven conmigo",
            "Liana, entra",
            "Liana, vuelve",
            "Liana, regresa",
            "Liana, acompáñame",
            "Liana, únete a nosotros",
            "Liana, acércate"
        )
        summonCommands.forEach { command ->
            val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
                characters = characters,
                history = history,
                currentAction = command
            )
            assertFalse("$command no debe confirmar una llegada", names.contains("Liana"))
        }

        assertFalse(absentCall.contains("Liana"))

        val absentDialogueContext = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = "Liana, responde"
        )
        val returnedDialogueContext = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = "Liana, ven conmigo"
        )
        val allowedAfterSummon = NarratorTurnControlContextBuilder.expectedDialogueSpeakerNames(
            characters = characters,
            history = history,
            currentAction = "Liana, ven conmigo"
        )
        assertFalse(absentDialogueContext.contains("INTERLOCUTORES DIRECTOS"))
        assertTrue(absentDialogueContext.contains("FUERA DE ESCENA"))
        assertTrue(returnedDialogueContext.contains("CONVOCATORIA PENDIENTE DEL JUGADOR: Liana"))
        assertFalse(returnedDialogueContext.contains("INTERLOCUTORES DIRECTOS"))
        assertEquals(emptyList<String>(), allowedAfterSummon)
    }

    @Test
    fun directAddressAllowsOnlyTheNamedNpcToSpeak() {
        val allowed = NarratorTurnControlContextBuilder.expectedDialogueSpeakerNames(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray, dime qué propones."
        )

        assertEquals(listOf("Murray"), allowed)
    }

    @Test
    fun directAddressToCanonicallyAbsentNpcAllowsNoSubstituteSpeaker() {
        val history = listOf(ChatMessage(role = "user", text = "Liana se marcha por el pasillo."))
        val allowed = NarratorTurnControlContextBuilder.expectedDialogueSpeakerNames(
            characters = characters,
            history = history,
            currentAction = "Liana, responde."
        )

        assertEquals(emptyList<String>(), allowed)
    }

    @Test
    fun groupDebateAllowsOnlyCharactersConfirmedPresentInScene() {
        val history = listOf(
            ChatMessage(role = "user", text = "Murray aparece ante mí."),
            ChatMessage(role = "user", text = "Belfish aparece ante mí.")
        )
        val allowed = NarratorTurnControlContextBuilder.expectedDialogueSpeakerNames(
            characters = characters,
            history = history,
            currentAction = "Necesito que debatamos el siguiente paso."
        )

        assertEquals(listOf("Murray", "Belfish"), allowed)
    }

    @Test
    fun ordinaryOpenTurnDoesNotRestrictNpcDialogueAttribution() {
        val allowed = NarratorTurnControlContextBuilder.expectedDialogueSpeakerNames(
            characters = characters,
            history = emptyList(),
            currentAction = "La reunión continúa."
        )

        assertEquals(null, allowed)
    }

    @Test
    fun groupDebateSelectsLimitedPresentVoicesAndRequiresResponsiveConcreteTurns() {
        val history = listOf(
            ChatMessage(role = "user", text = "Murray aparece ante mí."),
            ChatMessage(role = "user", text = "Belfish aparece ante mí."),
            ChatMessage(role = "user", text = "Liana aparece ante mí.")
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = "Necesito que debatamos entre todos cuál será el siguiente paso en esta guerra."
        )

        assertTrue(context.contains("DEBATE GRUPAL SOLICITADO"))
        assertTrue(context.contains("Voces disponibles y presentes: Murray, Belfish, Liana"))
        assertTrue(context.contains("Elige solo 2 o 3 personajes"))
        assertTrue(context.contains("[[D:Nombre]]"))
        assertTrue(context.contains("reaccionar a un argumento anterior"))
        assertTrue(context.contains("coste o riesgo"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun directAddressPrioritizesTheNamedNpcResponse() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray, dame tu informe"
        )
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
        assertTrue(context.contains("FORMATO DE RESPUESTA OBLIGATORIO"))
        assertTrue(context.contains("[[D:Murray]]respuesta propia de Murray[[/D]]"))
        assertTrue(context.contains("No repitas la pregunta"))
        assertTrue(context.contains("\n"))
        assertFalse(context.contains("\\n"))
    }

    @Test
    fun coordinatedVocativeSelectsEveryAddressedNpc() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray y Belfish, vuestro informe sobre la frontera"
        )
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray, Belfish"))
        assertTrue(context.contains("bloque independiente por cada interlocutor"))
    }



    @Test
    fun coordinatedAddressEmitsAnExplicitSpeakerBlockForEveryNpcInOrder() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray y Belfish, informadme"
        )

        val murrayBlock = context.indexOf("[[D:Murray]]respuesta propia de Murray[[/D]]")
        val belfishBlock = context.indexOf("[[D:Belfish]]respuesta propia de Belfish[[/D]]")
        assertTrue(murrayBlock >= 0)
        assertTrue(belfishBlock > murrayBlock)
        assertTrue(context.contains("No omitas ni combines voces"))
    }

    @Test
    fun directNpcAddressRecognizesUnpunctuatedReportAndBiographyRequests() {
        val report = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray y Belfish informadme"
        )
        val biography = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray hablame de ti"
        )

        assertTrue(report.contains("INTERLOCUTORES DIRECTOS: Murray, Belfish"))
        assertTrue(biography.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun naturalUnpunctuatedQuestionRoutesTheNamedNpc() {
        val questions = listOf(
            "Murray tu que opinas?",
            "Murray que opinas?",
            "Murray tu que piensas de esto?",
            "Murray que crees que deberiamos hacer?"
        )
        questions.forEach { question ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = emptyList(),
                currentAction = question,
                rawCurrentInput = question
            )
            assertTrue("No se resolvió el interlocutor en: $question", context.contains("INTERLOCUTORES DIRECTOS: Murray"))
            assertTrue(context.contains("[[D:Murray]]respuesta propia de Murray[[/D]]"))
        }
    }

    @Test
    fun directCombatOrderWithoutCommaAddressesTheNamedNpc() {
        val gudran = com.hybridai.storyengine.data.StoryCharacter(id = "gudran", name = "Gudran")
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + gudran,
            history = emptyList(),
            currentAction = "Gudran ataca a Azazel"
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Gudran"))
        assertTrue(context.contains("FIDELIDAD A LAS ÓRDENES"))
    }

    @Test
    fun coordinatedNpcAddressWithoutCommaSelectsEveryNamedCharacter() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray y Belfish ahora vosotros"
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray, Belfish"))
    }

    @Test
    fun nowYouCueDirectlyAddressesOneNpc() {
        val bek = com.hybridai.storyengine.data.StoryCharacter(id = "bek", name = "Bek")
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + bek,
            history = emptyList(),
            currentAction = "Bek ahora tú"
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Bek"))
    }

    @Test
    fun mereNarrativeMentionDoesNotForceAnNpcToSpeak() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray aparece ante mí"
        )
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun playerAuthoredDepartureKeepsNpcOutOfScene() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana desaparece por el pasillo.")),
            currentAction = "Murray, dame tu informe"
        )
        assertTrue(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("Liana"))
    }



    @Test
    fun generalCommandKeepsExactTroopAllocationEvenWithoutNamedNpcVocative() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Mis generales, marchad inmediatamente con los 8000 soldados asignados."
        )

        assertTrue(context.contains("FIDELIDAD A LAS ÓRDENES"))
        assertTrue(context.contains("Nunca cambies cifras ni reasignes recursos"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun imperativeMovementOrderDoesNotCompleteNpcDeparture() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Belfish, ve a la sala oeste y vigila el panteón.")),
            currentAction = "Belfish, ve a la sala oeste y vigila el panteón."
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Belfish"))
    }



    @Test
    fun futureMovementOrderDoesNotCompleteNpcDeparture() {
        val command = "Gudran, tú guiarás a los magos negros hacia la entrada norte."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + com.hybridai.storyengine.data.StoryCharacter(id = "gudran", name = "Gudran"),
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Gudran"))
    }

    @Test
    fun seeingAnotherCharacterDoesNotCountAsLeavingTheScene() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Murray ve a Belfish junto a la puerta.")),
            currentAction = "Murray ve a Belfish junto a la puerta."
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun reportedOrderToGuardsDoesNotMarkTheObservedNpcAsDeparted() {
        val command = "Murray ve a Belfish, y luego ordena a los guardias que se marchen."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun explicitlySummonedNpcStaysOffSceneUntilPlayerEstablishesArrival() {
        val azazel = StoryCharacter(id = "azazel", name = "Azazel")
        val summon = "Belfish, necesito que me traigas a Azazel."
        val absentContext = NarratorTurnControlContextBuilder.build(
            characters = characters + azazel,
            history = listOf(ChatMessage(role = "user", text = summon)),
            currentAction = "Murray, responde"
        )

        assertTrue(absentContext.contains("FUERA DE ESCENA"))
        assertTrue(absentContext.contains("Azazel"))
        assertTrue(absentContext.contains("CONVOCATORIA PENDIENTE"))

        val arrival = "(Belfish va a por Azazel y lo trae ante mí.)"
        val returnedContext = NarratorTurnControlContextBuilder.build(
            characters = characters + azazel,
            history = listOf(
                ChatMessage(role = "user", text = "Belfish se marcha al complejo de entrenamiento."),
                ChatMessage(role = "user", text = summon),
                ChatMessage(role = "user", text = arrival)
            ),
            currentAction = "Azazel, informa"
        )

        assertFalse(returnedContext.contains("FUERA DE ESCENA"))
        assertFalse(returnedContext.contains("CONVOCATORIA PENDIENTE"))
    }

    @Test
    fun pluralSummonMarksEveryExplicitlyNamedTargetOffScene() {
        val gudran = StoryCharacter(id = "gudran", name = "Gudran")
        val bek = StoryCharacter(id = "bek", name = "Bek")
        val command = "Traedme a Gudran y a Bek."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + gudran + bek,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = "Murray, responde"
        )

        assertTrue(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("CONVOCATORIA PENDIENTE"))
        assertTrue(context.contains("Gudran"))
        assertTrue(context.contains("Bek"))
    }

    @Test
    fun reportedBringingActionIsNotMisreadAsPlayerSummonOrder() {
        val azazel = StoryCharacter(id = "azazel", name = "Azazel")
        val report = "Murray informa que Belfish trae a Azazel."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + azazel,
            history = listOf(ChatMessage(role = "user", text = report)),
            currentAction = "Murray, responde"
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun directAddressAtEndOfLongRawTurnIsNotLostToPromptExcerptLimit() {
        val raw = "Describo la sala y los preparativos. ".repeat(45) + "Murray, informadme."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = raw)),
            currentAction = raw.take(900),
            rawCurrentInput = raw
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun requestPhrasedAsNecesitoQueActivatesOrderFidelity() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Azazel, necesito que reforcéis las entradas norte y sur."
        )

        assertTrue(context.contains("FIDELIDAD A LAS ÓRDENES"))
    }

    @Test
    fun coordinatedMarchOrderDoesNotCompleteNpcDepartures() {
        val command = "Murray y Belfish, destruid la resistencia fronteriza, podéis llevaros 8000 soldados, marchad inmediatamente."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray, Belfish"))
    }

    @Test
    fun explicitReturnOverridesEarlierDeparture() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(
                ChatMessage(role = "user", text = "Liana desaparece por el pasillo."),
                ChatMessage(role = "user", text = "Liana vuelve a la sala del trono.")
            ),
            currentAction = "Liana, acompáñame"
        )
        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun explicitOnlyUsSceneMarksOtherCatalogCharactersAbsent() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Estamos solos, solo nosotros, Liana y yo.",
            rawCurrentInput = "Estamos solos, solo nosotros, Liana y yo."
        )
        assertTrue(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("Murray"))
        assertTrue(context.contains("Belfish"))
        assertTrue(context.contains("ÚNICOS PERSONAJES"))
        assertTrue(context.contains("Liana"))
    }

    @Test
    fun reportedDepartureOfAnotherCharacterDoesNotMarkSpeakerAbsent() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana informa que Murray desapareció.")),
            currentAction = "Murray, responde"
        )
        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun reportedDepartureDoesNotRemoveTheReportedCharacterFromScene() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Murray informa que Liana desapareció.")),
            currentAction = "Liana, responde"
        )
        assertFalse(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun currentPlayerSummonDoesNotInstantlyBringBackAnAbsentCharacter() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana desaparece por el pasillo.")),
            currentAction = "Liana, acompáñame de nuevo a la sala del trono"
        )
        assertTrue(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("CONVOCATORIA PENDIENTE DEL JUGADOR: Liana"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun continuationAddsNoReplayDirective() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "",
            isContinuation = true
        )
        assertTrue(context.contains("CONTINUACIÓN SIN NUEVA ACCIÓN"))
    }

    @Test
    fun aliasCanBeUsedToAddressCanonicalCharacter() {
        val captain = StoryCharacter(id = "captain", name = "Murray", aliases = listOf("Capitán"))
        val context = NarratorTurnControlContextBuilder.build(
            characters = listOf(captain),
            history = emptyList(),
            currentAction = "Capitán, responde"
        )
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun permanentNarratorContractsAreNotDuplicatedInEveryTurnContext() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Observo la sala"
        )
        assertFalse(context.contains("SOBERANÍA DEL PROTAGONISTA"))
        assertFalse(context.contains("AUTONOMÍA DEL MUNDO"))
        val permanentRules = NarratorCoreRules.toPromptText()
        assertTrue(permanentRules.contains("el protagonista pertenece exclusivamente al jugador"))
        assertTrue(permanentRules.contains("los personajes del mundo no son marionetas"))
    }

    @Test
    fun whisperToNpcRoutesOnlyTheTargetAndMarksTheInteractionPrivate() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Me acerco a Murray y le hablo al oído: necesito contarte algo."
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
        assertTrue(context.contains("solo llegan a Murray"))
        assertFalse(context.contains("[[D:Belfish]]"))
        assertFalse(context.contains("[[D:Liana]]"))
    }

    @Test
    fun indirectRequestToNpcResolvesTheActualRecipient() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Le pido a Murray que se acerque para hablar en privado."
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
    }

    @Test
    fun uniqueShortVocativeResolvesToCanonicalNpcName() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Bel, haz lo misml, ven."
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Belfish"))
        assertTrue(context.contains("[[D:Belfish]]respuesta propia de Belfish[[/D]]"))
    }

    @Test
    fun ambiguousShortVocativeDoesNotGuessBetweenCharacters() {
        val bell = StoryCharacter(id = "bell", name = "Bell")
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + bell,
            history = emptyList(),
            currentAction = "Bel, responde."
        )

        assertFalse(context.contains("INTERLOCUTORES DIRECTOS: Belfish"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS: Bell"))
    }

    @Test
    fun multiNpcRecipientOrderFollowsPlayerTextNotCatalogOrder() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = listOf(belfish, murray, liana),
            history = emptyList(),
            currentAction = "Murray y Belfish, informadme."
        )

        val murrayBlock = context.indexOf("[[D:Murray]]respuesta propia de Murray[[/D]]")
        val belfishBlock = context.indexOf("[[D:Belfish]]respuesta propia de Belfish[[/D]]")
        assertTrue(murrayBlock >= 0)
        assertTrue(belfishBlock > murrayBlock)
    }

    @Test
    fun naturalPrivateConversationRequestResolvesNpcWithoutVocative() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Quiero hablar con Murray en privado."
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
        assertFalse(context.contains("[[D:Belfish]]"))
    }

    @Test
    fun unpunctuatedWhisperCueAfterNpcNameStillRoutesPrivately() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = emptyList(),
            currentAction = "Murray al oído, necesito contarte algo."
        )

        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
    }

    @Test
    fun manualContinuationRetainsPrivateScopeWithoutReissuingNpcCommand() {
        val history = listOf(
            ChatMessage(role = "user", text = "Murray, te hablo al oído. Esto es confidencial."),
            ChatMessage(role = "assistant", text = "Murray responde en voz baja.")
        )
        val privateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = characters,
            history = history,
            currentAction = "",
            rawCurrentInput = history.first().text
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = "",
            isContinuation = true,
            privateInteractionRecipients = privateTargets
        )

        assertTrue(privateTargets.contains("Murray"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
        assertTrue(context.contains("solo llegan a Murray"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
    }

    @Test
    fun followUpHazLoMismoInheritsPreviousPrivateModeForNewNpc() {
        val history = listOf(
            ChatMessage(role = "user", text = "Murray, te hablo al oído. Esto es confidencial."),
            ChatMessage(role = "assistant", text = "Murray responde en voz baja."),
            ChatMessage(role = "user", text = "Bel, haz lo misml, ven.")
        )
        val currentAction = history.last().text
        val privateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = currentAction
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = currentAction,
            privateInteractionRecipients = privateTargets
        )

        assertEquals(listOf("Belfish"), privateTargets)
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Belfish"))
        assertTrue(context.contains("INTERACCIÓN PRIVADA"))
        assertTrue(context.contains("solo llegan a Belfish"))
        assertTrue(context.contains("conversaciones privadas previas"))
        assertTrue(context.contains("no transfieras su contenido"))
        assertFalse(context.contains("solo llegan a Murray"))
    }

    @Test
    fun ordinaryNpcFollowUpDoesNotInheritPrivateModeWithoutSameCue() {
        val history = listOf(
            ChatMessage(role = "user", text = "Murray, te hablo al oído. Esto es confidencial."),
            ChatMessage(role = "assistant", text = "Murray responde en voz baja."),
            ChatMessage(role = "user", text = "Belfish, cuéntame la historia.")
        )
        val currentAction = history.last().text
        val privateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = currentAction
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = currentAction,
            privateInteractionRecipients = privateTargets
        )

        assertTrue(privateTargets.isEmpty())
        assertFalse(context.contains("INTERACCIÓN PRIVADA"))
    }
    @Test
    fun operationalOrdersActivateFidelityForCommonUnlistedVerbs() {
        val commands = listOf(
            "Prepara tres destacamentos.",
            "Despliega ochocientos soldados.",
            "Construye defensas en la entrada norte.",
            "Recluta nuevos exploradores.",
            "Reúne a los capitanes.",
            "Negocia una tregua.",
            "Escolta a los prisioneros.",
            "Captura al mensajero.",
            "Evacúa la fortaleza.",
            "Reparte los suministros.",
            "Reagrupa las tropas.",
            "Mantén la posición.",
            "Custodia el arsenal."
        )

        commands.forEach { command ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = emptyList(),
                currentAction = command,
                rawCurrentInput = command
            )
            assertTrue(
                "La orden no activó la fidelidad: $command",
                context.contains("FIDELIDAD A LAS ÓRDENES")
            )
        }
    }

    @Test
    fun orderFidelityDirectiveKeepsAllocationAndDestinationRequirements() {
        val command = "Gudran, despliega 800 soldados en la entrada norte antes del anochecer."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters + com.hybridai.storyengine.data.StoryCharacter(id = "gudran", name = "Gudran"),
            history = emptyList(),
            currentAction = command,
            rawCurrentInput = command
        )

        assertTrue(context.contains("FIDELIDAD A LAS ÓRDENES"))
        assertTrue(context.contains("destinatarios, objetivo, cantidades"))
        assertTrue(context.contains("destino y plazo"))
    }

    @Test
    fun ordinaryMovementTowardSomeoneOrSomethingDoesNotRemoveNpcFromScene() {
        val descriptions = listOf(
            "Murray se dirige hacia la ventana.",
            "Murray se dirige a Belfish para hablar con él.",
            "Murray se aleja unos pasos de la mesa."
        )

        descriptions.forEach { description ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = listOf(ChatMessage(role = "user", text = description)),
                currentAction = "La conversación continúa."
            )
            assertFalse(
                "El movimiento local no debe sacar a Murray de escena: $description",
                context.contains("FUERA DE ESCENA")
            )
        }
    }

    @Test
    fun explicitPlayerMovementOrderDoesNotMarkDepartureBeforeExecution() {
        val command = "Murray, dirígete a la sala oeste y reúne a los guardias."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun directMissionOrderFollowedByMarchadDoesNotCompleteDeparture() {
        val command = "Murray, destruid la resistencia fronteriza y marchad inmediatamente."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun visualPerceptionPhrasesDoNotMarkNpcAsDeparted() {
        val descriptions = listOf(
            "Murray ve a la ventana desde su asiento.",
            "Murray ve al capitán desde el balcón.",
            "Murray ve hacia el horizonte."
        )

        descriptions.forEach { description ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = listOf(ChatMessage(role = "user", text = description)),
                currentAction = "La conversación continúa."
            )
            assertFalse(
                "Una descripción visual no debe sacar a Murray de escena: $description",
                context.contains("FUERA DE ESCENA")
            )
        }
    }

    @Test
    fun explicitVocativeMovementUsingVeAIsStillOnlyAnOrder() {
        val command = "Murray, ve a la sala oeste."
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = command)),
            currentAction = command
        )

        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun postposedVocativeQuestionRoutesTheNamedNpcWithOrWithoutComma() {
        listOf(
            "¿Qué insinúas, Liana?",
            "que insinuas liana?"
        ).forEach { question ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = emptyList(),
                currentAction = question,
                rawCurrentInput = question
            )
            assertTrue("No se resolvió el vocativo pospuesto: $question", context.contains("INTERLOCUTORES DIRECTOS: Liana"))
            assertTrue(context.contains("[[D:Liana]]respuesta propia de Liana[[/D]]"))
        }
    }

    @Test
    fun questionAboutNpcDoesNotMistakeTheNpcForTheAddressee() {
        listOf(
            "¿Qué sabes de Liana?",
            "¿Qué le ocurrió a Liana?"
        ).forEach { question ->
            val context = NarratorTurnControlContextBuilder.build(
                characters = characters,
                history = emptyList(),
                currentAction = question,
                rawCurrentInput = question
            )
            assertFalse("Una mención como objeto no debe crear interlocutor: $question", context.contains("INTERLOCUTORES DIRECTOS"))
        }
    }

    @Test
    fun postposedVocativeDoesNotBringBackAnNpcExplicitlyOutOfScene() {
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = listOf(ChatMessage(role = "user", text = "Liana se marcha por el pasillo.")),
            currentAction = "¿Qué insinúas, Liana?"
        )
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS"))
        assertTrue(context.contains("FUERA DE ESCENA"))
    }

    @Test
    fun directAddressResolverRecognizesPrefixAndPostposedVocatives() {
        assertEquals(
            listOf("Liana"),
            NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                characters,
                "Liana, ¿qué insinúas?"
            )
        )
        assertEquals(
            listOf("Liana"),
            NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                characters,
                "¿Qué insinúas Liana?"
            )
        )
    }

    @Test
    fun directAddressResolverDoesNotTreatACharacterMentionAsVocative() {
        assertTrue(
            NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                characters,
                "¿Qué insinúas sobre Liana?"
            ).isEmpty()
        )
    }

    @Test
    fun directAddressResolverIgnoresParentheticalMetaInstructions() {
        val addressed = NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
            characters = characters,
            currentAction = "La reunión continúa.",
            rawCurrentInput = "La reunión continúa. (Murray, responde.)"
        )

        assertTrue(addressed.isEmpty())
    }

    @Test
    fun directAddressResolverSupportsAliasesAndCoordinatedVocatives() {
        val aliasCharacters = listOf(
            StoryCharacter(id = "belfish", name = "Belfish", aliases = listOf("Bel")),
            liana
        )
        assertEquals(
            listOf("Belfish"),
            NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                aliasCharacters,
                "Bel, ¿qué insinúas?"
            )
        )
        assertEquals(
            listOf("Liana", "Belfish"),
            NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                aliasCharacters,
                "Liana y Bel, ¿qué queréis decir?"
            )
        )
    }


    @Test
    fun validatedNarratorArrivalResolvesPendingSummonAndEnablesNpcResponse() {
        val summon = ChatMessage(sequence = 3L, role = "user", text = "Necesito que traigas a Liana.")
        val arrivalText = "Liana entra en la sala del trono."
        val arrival = StoryMemoryBlock(
            id = "liana-arrival", category = "location", owner = "Liana",
            title = "Llegada de Liana", content = arrivalText,
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "sala del trono", scenePresence = "present", evidence = arrivalText
            )
        )
        val history = listOf(
            ChatMessage(sequence = 2L, role = "user", text = "Estamos en la sala del trono."),
            summon,
            ChatMessage(sequence = 4L, role = "assistant", text = arrivalText)
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters, history = history, currentAction = "Liana, informa",
            worldEventBlocks = listOf(arrival)
        )
        val sceneNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "Liana, informa",
            worldEventBlocks = listOf(arrival)
        )
        assertTrue(context.contains("INTERLOCUTORES DIRECTOS: Liana"))
        assertFalse(context.contains("CONVOCATORIA PENDIENTE"))
        assertFalse(context.contains("FUERA DE ESCENA"))
        assertTrue(sceneNames.contains("Liana"))
    }

    @Test
    fun validatedNarratorDepartureKeepsNpcOutOfSceneAndBlocksDirectDialogue() {
        val departureText = "Murray sale de la sala del trono y viaja hacia la sala oeste."
        val departure = StoryMemoryBlock(
            id = "murray-departure", category = "location", owner = "Murray",
            title = "Viaje de Murray", content = departureText,
            worldEvent = WorldEventRecord(
                sourceSequence = 5L, sourceRole = "narrator", state = "travelling",
                origin = "sala del trono", destination = "sala oeste",
                scenePresence = "absent", evidence = departureText
            )
        )
        val history = listOf(
            ChatMessage(sequence = 3L, role = "user", text = "Murray está presente."),
            ChatMessage(sequence = 4L, role = "user", text = "Murray, dirígete a la sala oeste."),
            ChatMessage(sequence = 5L, role = "assistant", text = departureText)
        )
        val context = NarratorTurnControlContextBuilder.build(
            characters = characters, history = history, currentAction = "Murray, responde",
            worldEventBlocks = listOf(departure)
        )
        assertTrue(context.contains("FUERA DE ESCENA SEGÚN EL ESTADO CANÓNICO"))
        assertFalse(context.contains("INTERLOCUTORES DIRECTOS: Murray"))
    }

    @Test
    fun olderNarratorEventCannotOverrideNewerPlayerPresenceCorrection() {
        val olderArrival = StoryMemoryBlock(
            id = "old-arrival", category = "location", owner = "Liana",
            title = "Llegada antigua", content = "Liana había entrado en la sala.",
            worldEvent = WorldEventRecord(
                sourceSequence = 6L, sourceRole = "narrator", state = "arrived",
                destination = "sala del trono", scenePresence = "present",
                evidence = "Liana entra en la sala."
            )
        )
        val history = listOf(
            ChatMessage(sequence = 6L, role = "assistant", text = "Liana entra en la sala."),
            ChatMessage(sequence = 7L, role = "user", text = "Liana se marcha por el pasillo.")
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La reunión continúa.",
            worldEventBlocks = listOf(olderArrival)
        )
        assertFalse(names.contains("Liana"))
    }

    @Test
    fun npcDialogueClaimDoesNotBecomeCanonicalScenePresence() {
        val claim = StoryMemoryBlock(
            id = "liana-claim", category = "location", owner = "Liana",
            title = "Declaración de Liana", content = "Liana afirma que está aquí.",
            worldEvent = WorldEventRecord(
                sourceSequence = 2L, sourceRole = "npc", state = "arrived",
                destination = "sala del trono", scenePresence = "present",
                evidence = "Estoy aquí."
            )
        )
        val history = listOf(
            ChatMessage(
                sequence = 2L, role = "assistant", text = "Estoy aquí.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana"
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La conversación continúa.",
            worldEventBlocks = listOf(claim)
        )
        assertFalse(names.contains("Liana"))
    }

    @Test
    fun rawAssistantNarrationStillCannotValidateItsOwnEntranceWithoutLedgerEvidence() {
        val history = listOf(
            ChatMessage(sequence = 2L, role = "assistant", text = "Liana entra en la sala del trono.")
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La conversación continúa."
        )
        assertFalse(names.contains("Liana"))
    }

    @Test
    fun orderCanRecordNpcAsPresentWithoutStartingDeparture() {
        val orderedWhilePresent = StoryMemoryBlock(
            id = "murray-order-present", category = "location", owner = "Murray",
            title = "Orden recibida en escena",
            content = "Murray recibe la orden de dirigirse a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 2L, sourceRole = "player", state = "ordered",
                origin = "sala del trono", destination = "sala oeste",
                scenePresence = "present",
                evidence = "Murray, ve a la sala oeste."
            )
        )
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Murray está presente.")
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La reunión continúa.",
            worldEventBlocks = listOf(orderedWhilePresent)
        )
        assertTrue(names.contains("Murray"))
    }

    @Test
    fun hypotheticalNarratorTravelDoesNotChangeCanonicalScenePresence() {
        val history = listOf(ChatMessage(sequence = 3L, role = "user", text = "Murray está presente."))
        val uncertainDeparture = StoryMemoryBlock(
            id = "murray-uncertain-departure", category = "location", owner = "Murray",
            title = "Posible salida de Murray", content = "Quizá Murray se dirija a la sala oeste.",
            confidence = "hypothesis",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "provisional",
                destination = "sala oeste", scenePresence = "unknown",
                evidence = "Quizá Murray se dirija a la sala oeste."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La reunión continúa.",
            worldEventBlocks = listOf(uncertainDeparture)
        )
        assertTrue(names.contains("Murray"))
    }

    @Test
    fun arrivalAtUnknownDestinationDoesNotMakeNpcPresentInCurrentScene() {
        val history = listOf(ChatMessage(sequence = 3L, role = "user", text = "Murray está aquí."))
        val arrival = StoryMemoryBlock(
            id = "murray-arrived-unknown-scene", category = "location", owner = "Murray",
            title = "Llegada de Murray", content = "Murray ha llegado a la fortaleza del este.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "fortaleza del este", scenePresence = "unknown",
                evidence = "Murray ha llegado a la fortaleza del este."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "Murray, responde",
            worldEventBlocks = listOf(arrival)
        )
        assertFalse(names.contains("Murray"))
    }


    @Test
    fun narratorArrivalAtDifferentNamedLocationCannotEnterActiveScene() {
        val history = listOf(
            ChatMessage(sequence = 2L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 3L, role = "user", text = "Necesito que traigas a Murray.")
        )
        val arrival = StoryMemoryBlock(
            id = "murray-arrived-elsewhere", category = "location", owner = "Murray",
            title = "Llegada a otra localización",
            content = "Murray ha llegado a la fortaleza del este.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "fortaleza del este", scenePresence = "present",
                evidence = "Murray ha llegado a la fortaleza del este."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "Murray, informa.", worldEventBlocks = listOf(arrival)
        )
        assertFalse(names.contains("Murray"))
    }

    @Test
    fun narratorArrivalAtCurrentPlayerAnchoredSceneCanResolveSummon() {
        val history = listOf(
            ChatMessage(sequence = 2L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 3L, role = "user", text = "Necesito que traigas a Murray.")
        )
        val arrival = StoryMemoryBlock(
            id = "murray-arrived-throne-room", category = "location", owner = "Murray",
            title = "Llegada a la sala del trono",
            content = "Murray entra en la sala del trono.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "la sala del trono", scenePresence = "present",
                evidence = "Murray entra en la sala del trono."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "Murray, informa.", worldEventBlocks = listOf(arrival)
        )
        assertTrue(names.contains("Murray"))
    }

    @Test
    fun singularPlayerSceneStatementAnchorsNpcArrival() {
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Estoy en la sala del trono."),
            ChatMessage(sequence = 2L, role = "user", text = "Necesito que traigas a Murray.")
        )
        val arrival = StoryMemoryBlock(
            id = "murray-arrived-singular-scene", category = "location", owner = "Murray",
            title = "Llegada a la sala del trono",
            content = "Murray entra en la sala del trono.",
            worldEvent = WorldEventRecord(
                sourceSequence = 3L, sourceRole = "narrator", state = "arrived",
                destination = "sala del trono", scenePresence = "present",
                evidence = "Murray entra en la sala del trono."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "Murray, informa.", worldEventBlocks = listOf(arrival)
        )
        assertTrue(names.contains("Murray"))
    }

    @Test
    fun changingSceneClearsPreviouslyConfirmedNpcPresence() {
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Murray está aquí."),
            ChatMessage(sequence = 2L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 3L, role = "user", text = "Ahora estamos en la sala oeste.")
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "Murray, responde."
        )
        assertFalse(names.contains("Murray"))
    }

    @Test
    fun explicitPlayerSceneChangeAllowsArrivalAtNewLocation() {
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 3L, role = "user", text = "Ahora estamos en la sala de guerra.")
        )
        val arrival = StoryMemoryBlock(
            id = "murray-arrived-war-room", category = "location", owner = "Murray",
            title = "Llegada a la sala de guerra",
            content = "Murray llega a la sala de guerra.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "sala de guerra", scenePresence = "present",
                evidence = "Murray llega a la sala de guerra."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "Murray, informa.", worldEventBlocks = listOf(arrival)
        )
        assertTrue(names.contains("Murray"))
    }

    @Test
    fun staleArrivalCannotOverrideSceneChangedBackByPlayer() {
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 3L, role = "user", text = "Ahora estamos en la sala oeste."),
            ChatMessage(sequence = 5L, role = "user", text = "Ahora estamos en la sala del trono.")
        )
        val staleArrival = StoryMemoryBlock(
            id = "murray-stale-west-arrival", category = "location", owner = "Murray",
            title = "Llegada antigua a sala oeste",
            content = "Murray llega a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "sala oeste", scenePresence = "present",
                evidence = "Murray llega a la sala oeste."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history,
            currentAction = "La reunión continúa.", worldEventBlocks = listOf(staleArrival)
        )
        assertFalse(names.contains("Murray"))
    }

    @Test
    fun narratorArrivalCannotEstablishPresenceWithoutPlayerSceneAnchor() {
        val arrival = StoryMemoryBlock(
            id = "murray-arrival-no-anchor", category = "location", owner = "Murray",
            title = "Llegada sin escena confirmada",
            content = "Murray entra en la sala del trono.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "arrived",
                destination = "sala del trono", scenePresence = "present",
                evidence = "Murray entra en la sala del trono."
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = emptyList(),
            currentAction = "Murray, informa.", worldEventBlocks = listOf(arrival)
        )
        assertFalse(names.contains("Murray"))
    }

    @Test
    fun playerMovementOrderCannotSummonAnNpcWhosePresenceIsUnknown() {
        val orderText = "Murray, ve a la sala oeste."
        val order = StoryMemoryBlock(
            id = "murray-player-order", category = "location", owner = "Murray",
            title = "Orden de movimiento", content = "Murray recibe la orden de ir a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "player", state = "ordered",
                destination = "sala oeste", scenePresence = "present", evidence = orderText
            )
        )
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = emptyList(), currentAction = "La reunión continúa.",
            worldEventBlocks = listOf(order)
        )
        assertFalse(names.contains("Murray"))
    }

    @Test
    fun playerMovementOrderPreservesNpcAlreadyConfirmedPresent() {
        val orderText = "Murray, ve a la sala oeste."
        val order = StoryMemoryBlock(
            id = "murray-player-order-present", category = "location", owner = "Murray",
            title = "Orden de movimiento", content = "Murray recibe la orden de ir a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "player", state = "ordered",
                destination = "sala oeste", scenePresence = "present", evidence = orderText
            )
        )
        val history = listOf(ChatMessage(sequence = 3L, role = "user", text = "Murray está aquí."))
        val names = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters, history = history, currentAction = "La reunión continúa.",
            worldEventBlocks = listOf(order)
        )
        assertTrue(names.contains("Murray"))
    }


    @Test
    fun sharedSceneProjectionMatchesIndependentProjectionForPresencePrivacyAndDirectives() {
        val history = listOf(
            ChatMessage(sequence = 1L, role = "user", text = "Estamos en la sala del trono."),
            ChatMessage(sequence = 2L, role = "user", text = "Necesito que traigas a Liana."),
            ChatMessage(sequence = 3L, role = "assistant", text = "Liana entra en la sala del trono.")
        )
        val arrivalText = "Liana entra en la sala del trono."
        val arrival = StoryMemoryBlock(
            id = "liana-arrival-shared-projection",
            category = "location",
            owner = "Liana",
            title = "Llegada de Liana",
            content = arrivalText,
            worldEvent = WorldEventRecord(
                sourceSequence = 3L,
                sourceRole = "narrator",
                state = "arrived",
                destination = "sala del trono",
                scenePresence = "present",
                evidence = arrivalText
            )
        )
        val worldEvents = listOf(arrival)
        val action = "Liana, en privado, necesito hablar contigo."
        val projection = NarratorTurnControlContextBuilder.createSceneProjection(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            worldEventBlocks = worldEvents
        )

        val independentSceneNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            worldEventBlocks = worldEvents
        )
        val sharedSceneNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            worldEventBlocks = worldEvents,
            sceneProjection = projection
        )
        assertEquals(independentSceneNames, sharedSceneNames)

        val independentPrivateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            worldEventBlocks = worldEvents
        )
        val sharedPrivateTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            worldEventBlocks = worldEvents,
            sceneProjection = projection
        )
        assertEquals(independentPrivateTargets, sharedPrivateTargets)
        assertEquals(listOf("Liana"), sharedPrivateTargets)

        val independentDirective = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            privateInteractionRecipients = independentPrivateTargets,
            worldEventBlocks = worldEvents
        )
        val sharedDirective = NarratorTurnControlContextBuilder.build(
            characters = characters,
            history = history,
            currentAction = action,
            rawCurrentInput = action,
            privateInteractionRecipients = sharedPrivateTargets,
            worldEventBlocks = worldEvents,
            sceneProjection = projection
        )
        assertEquals(independentDirective, sharedDirective)
    }

}
