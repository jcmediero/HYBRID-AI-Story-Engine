package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentedStoryMemoryTest {
    @Test
    fun protagonistCueDoesNotMatchInsideAnotherWord() {
        val protagonist = StoryMemoryBlock(
            id = "protagonist", category = "protagonist", title = "Pasado",
            content = "Su infancia transcurrió junto al mar.", importance = 3
        )
        val world = StoryMemoryBlock(
            id = "world", category = "world", title = "Apoyo",
            content = "El gremio ofrece apoyo a los viajeros.", importance = 3
        )

        val result = SegmentedStoryMemory(listOf(protagonist, world))
            .selectForScene("El gremio ofrece apoyo.", maxChars = 1000)

        assertTrue(result.indexOf("Apoyo") < result.indexOf("Pasado"))
    }

    @Test
    fun shortFirstPersonCueStillActivatesProtagonistMemory() {
        val protagonist = StoryMemoryBlock(
            id = "protagonist", category = "protagonist", title = "Historia personal",
            content = "Su origen está ligado a una antigua ciudad.", importance = 3
        )
        val world = StoryMemoryBlock(
            id = "world", category = "world", title = "Vida del reino",
            content = "La vida cotidiana transcurre junto al río.", importance = 3
        )

        val result = SegmentedStoryMemory(listOf(world, protagonist))
            .selectForScene("mi vida cambió aquella noche.", maxChars = 1000)

        assertTrue(result.indexOf("Historia personal") < result.indexOf("Vida del reino"))
    }

    @Test
    fun retrievesRelevantDetailsBeyondTheFirstEighteenHundredCharacters() {
        val longContent = "relleno ".repeat(300) + "El mapa secreto se llama Zafiro."
        val relevant = StoryMemoryBlock(
            id = "long", category = "world", title = "Archivo antiguo",
            content = longContent, importance = 3
        )
        val unrelated = StoryMemoryBlock(
            id = "short", category = "world", title = "Registro menor",
            content = "Un registro sin relación.", importance = 3
        )

        val result = SegmentedStoryMemory(listOf(unrelated, relevant))
            .selectForScene("Busco el mapa Zafiro.", maxChars = 20000)

        assertTrue(result.indexOf("Archivo antiguo") < result.indexOf("Registro menor"))
        assertTrue(result.contains("Zafiro"))
    }

    @Test
    fun skipsAnOversizedIntermediateBlockWhenLaterRelevantBlockFits() {
        val first = StoryMemoryBlock(
            id = "first", category = "world", title = "Alpha",
            content = "a".repeat(35), importance = 5
        )
        val tooLarge = StoryMemoryBlock(
            id = "middle", category = "world", title = "Beta",
            content = "b".repeat(90), importance = 4
        )
        val compact = StoryMemoryBlock(
            id = "last", category = "world", title = "Gamma",
            content = "c".repeat(20), importance = 3
        )

        val result = SegmentedStoryMemory(listOf(first, tooLarge, compact))
            .selectForScene("alpha beta gamma", maxChars = 60)

        assertTrue(result.contains("Alpha"))
        assertTrue(result.contains("Gamma"))
        assertTrue(!result.contains("Beta"))
    }

    @Test
    fun recoveredMemoryPreservesConfirmedUnknownAndHypothesisLevels() {
        val memory = SegmentedStoryMemory(
            listOf(
                StoryMemoryBlock(
                    id = "confirmed", category = "world", title = "La puerta existe",
                    content = "La puerta está en el sótano.", confidence = "confirmed", importance = 5
                ),
                StoryMemoryBlock(
                    id = "unknown", category = "protagonist", title = "Origen desconocido",
                    content = "No se conoce quién lo encontró.", confidence = "unknown", importance = 5
                ),
                StoryMemoryBlock(
                    id = "hypothesis", category = "relationship", owner = "Ethequiel", title = "Posible parentesco",
                    content = "Podrían ser hermanos, pero no hay pruebas.", confidence = "hypothesis",
                    knownBy = listOf("Ethequiel"), importance = 5
                )
            )
        )

        val result = memory.selectForScene("Ethequiel puerta sótano origen hermanos", knownCharacterNames = listOf("Ethequiel"), maxChars = 5000, priorityCharacterNames = listOf("Ethequiel"))

        assertTrue(result.contains("HECHO CONFIRMADO"))
        assertTrue(result.contains("DATO DESCONOCIDO"))
        assertTrue(result.contains("HIPÓTESIS NO CONFIRMADA"))
        assertTrue(result.contains("nunca se convierten en hechos"))
        assertTrue(result.contains("No deduzcas parentescos, identidades"))
        assertTrue(result.contains("lista vacía significa nadie"))
        assertTrue(result.contains("lista vacía significa público"))
    }

    @Test
    fun characterOwnerMatchingIsCaseInsensitiveAndDoesNotMatchSubstrings() {
        val leila = StoryMemoryBlock(
            id = "leila", category = "character", owner = "Leila",
            title = "Ficha de Leila", content = "Leila protege el santuario.", importance = 3
        )
        val ana = StoryMemoryBlock(
            id = "ana", category = "character", owner = "Ana",
            title = "Ficha de Ana", content = "Leila entra en la sala y Ana conoce el camino. Leila entra en la sala.", importance = 5
        )

        val result = SegmentedStoryMemory(listOf(ana, leila))
            .selectForScene("LEILA entra en la sala.", knownCharacterNames = listOf("Leila", "Ana"), maxChars = 1000)

        assertTrue(result.contains("Ficha de Leila"))
        assertTrue(!result.contains("Ficha de Ana"))
    }

    @Test
    fun explicitlyMentionedCharactersAreIsolatedEvenWhenOtherProfilesMatchStrongly() {
        val leila = StoryMemoryBlock(
            id = "leila", category = "character", owner = "Leila",
            title = "Ficha de Leila", content = "Leila entra en la sala.", importance = 3
        )
        val ana = StoryMemoryBlock(
            id = "ana", category = "character", owner = "Ana",
            title = "Ficha de Ana", content = "Leila entra en la sala y Ana conoce el camino.", importance = 5
        )
        val relationship = StoryMemoryBlock(
            id = "ana-link", category = "relationship", owner = "Ana",
            title = "Secreto de Ana", content = "Ana oculta una alianza.", knownBy = listOf("Ana"), importance = 5
        )

        val leilaOnly = SegmentedStoryMemory(listOf(ana, relationship, leila))
            .selectForScene("LEILA entra en la sala.", knownCharacterNames = listOf("Leila", "Ana"), maxChars = 2000, priorityCharacterNames = listOf("Leila"))
        assertTrue(leilaOnly.contains("Ficha de Leila"))
        assertTrue(!leilaOnly.contains("Ficha de Ana"))
        assertTrue(!leilaOnly.contains("Secreto de Ana"))

        val both = SegmentedStoryMemory(listOf(ana, relationship, leila))
            .selectForScene("LEILA habla con ANA.", knownCharacterNames = listOf("Leila", "Ana"), maxChars = 2000, priorityCharacterNames = listOf("Leila", "Ana"))
        assertTrue(both.contains("Ficha de Leila"))
        assertTrue(both.contains("Ficha de Ana"))
        assertTrue(both.contains("Secreto de Ana"))
    }


    @Test
    fun directlyAddressedNpcProfilesOutrankLargeUnrelatedWorldBlocks() {
        val murray = StoryMemoryBlock(
            id = "murray", category = "character", owner = "Murray",
            title = "Ficha de Murray", content = "Murray es un general pragmático. " + "M".repeat(900),
            importance = 3
        )
        val belfish = StoryMemoryBlock(
            id = "belfish", category = "character", owner = "Belfish",
            title = "Ficha de Belfish", content = "Belfish es una ogra de dos cabezas. " + "B".repeat(900),
            importance = 3
        )
        val world = StoryMemoryBlock(
            id = "world", category = "world", title = "Historia del reino",
            content = "Historia general del reino. " + "W".repeat(1200),
            importance = 5
        )

        val result = SegmentedStoryMemory(listOf(world, belfish, murray)).selectForScene(
            "Murray y Belfish informadme.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            maxChars = 1800,
            priorityCharacterNames = listOf("Murray", "Belfish")
        )

        assertTrue(result.contains("Ficha de Murray"))
        assertTrue(result.contains("Ficha de Belfish"))
        assertTrue(!result.contains("Historia del reino"))
    }

    @Test
    fun directNpcProfilesWinEvenWhenSharedWorldBlockHasHigherLexicalOverlap() {
        val murray = StoryMemoryBlock(
            id = "murray-priority", category = "character", owner = "Murray",
            title = "Ficha de Murray", content = "Murray es un general pragmático. " + "M".repeat(900)
        )
        val belfish = StoryMemoryBlock(
            id = "belfish-priority", category = "character", owner = "Belfish",
            title = "Ficha de Belfish", content = "Belfish es una ogra de dos cabezas. " + "B".repeat(900)
        )
        val query = "Murray Belfish informadme " + (1..40).joinToString(" ") { "token$it" }
        val world = StoryMemoryBlock(
            id = "world-high-overlap", category = "world", title = "Historia compartida",
            content = query + " " + "W".repeat(1800), importance = 5
        )

        val result = SegmentedStoryMemory(listOf(world, belfish, murray)).selectForScene(
            query,
            knownCharacterNames = listOf("Murray", "Belfish"),
            maxChars = 1600,
            priorityCharacterNames = listOf("Murray", "Belfish")
        )

        assertTrue(result.contains("Ficha de Murray"))
        assertTrue(result.contains("Ficha de Belfish"))
        assertTrue(!result.contains("Historia compartida"))
    }

    @Test
    fun legacyMigrationKeepsUnknownsAndHypothesesUnconfirmedAcrossReloads() {
        val legacy = StoryMemory(
            protagonistBackground = "Creció en una ciudad costera.",
            protagonistBackgroundUnknowns = listOf("No se conoce quién lo encontró."),
            protagonistBackgroundHypotheses = listOf("Podría tener un vínculo con la familia real.")
        )
        val story = Story(title = "Prueba", premise = "Fantasía", characterName = "Ethequiel")

        val migrated = SegmentedStoryMemory().mergeLegacy(legacy, story)
        val reloaded = SegmentedStoryMemory.fromJson(migrated.toJson())!!
            .mergeLegacy(legacy, story)

        val unknown = reloaded.blocks.first { it.title == "Incógnita del pasado 1" }
        val hypothesis = reloaded.blocks.first { it.title == "Hipótesis del pasado 1" }
        val confirmed = reloaded.blocks.first { it.title == "Trasfondo confirmado del protagonista" }

        assertTrue(unknown.confidence == "unknown")
        assertTrue(hypothesis.confidence == "hypothesis")
        assertTrue(confirmed.confidence == "confirmed")
    }

    @Test
    fun relationshipKnowledgeIsLimitedToCharactersInKnownBy() {
        val secret = StoryMemoryBlock(
            id = "secret", category = "secret", owner = "Leila",
            title = "La alianza secreta", content = "Leila pactó con el guardián.",
            knownBy = listOf("Leila"), importance = 5
        )
        val shared = StoryMemoryBlock(
            id = "shared", category = "relationship", owner = "Leila",
            title = "Vínculo conocido", content = "Leila y Ana son hermanas.",
            knownBy = listOf("Ana"), importance = 5
        )
        val leilaScene = SegmentedStoryMemory(listOf(secret, shared))
            .selectForScene("Leila entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Leila"))
        assertTrue(leilaScene.contains("La alianza secreta"))
        assertTrue(!leilaScene.contains("Vínculo conocido"))
        val anaScene = SegmentedStoryMemory(listOf(secret, shared))
            .selectForScene("Ana entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Ana"))
        assertTrue(!anaScene.contains("La alianza secreta"))
        assertTrue(anaScene.contains("Vínculo conocido"))
    }

    @Test
    fun knownBySurvivesJsonRoundTrip() {
        val original = SegmentedStoryMemory(listOf(StoryMemoryBlock(
            id = "secret", category = "secret", owner = "Leila",
            title = "Secreto", content = "Dato privado.", knownBy = listOf("Leila", "Ana")
        )))
        val restored = SegmentedStoryMemory.fromJson(original.toJson())!!
        assertTrue(restored.blocks.single().knownBy == listOf("Leila", "Ana"))
    }

    @Test
    fun probableIdentityIsNeverPresentedAsConfirmedAlias() {
        val memory = NarrativeMemory(listOf(CharacterIdentity(
            name = "Leila", aliases = listOf("mi hermana", "hermana"),
            relationshipToProtagonist = "hermana", confidence = "probable"
        )))
        val prompt = memory.toPromptText()
        assertTrue(prompt.contains("AÚN NO CONFIRMADAS"))
        assertTrue(prompt.contains("No uses estos nombres como alias"))
        assertTrue(!prompt.contains("referencias confirmadas: mi hermana"))
    }

    @Test
    fun personalityDirectivesCannotTargetAnUnconfirmedIdentity() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(
            name = "Leila", aliases = listOf("mi hermana"), confidence = "probable"
        )))
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(Leila tiene una personalidad sarcástica.)", identities
        )
        assertTrue(result.directives.isEmpty())
    }


    @Test
    fun privateKnowledgeIsNotInjectedWhenSceneHasNoIdentifiedCharacter() {
        val secret = StoryMemoryBlock(
            id = "secret", category = "secret", owner = "Leila",
            title = "Alianza oculta", content = "Leila pactó con el guardián.",
            knownBy = listOf("Leila"), importance = 5
        )
        val result = SegmentedStoryMemory(listOf(secret))
            .selectForScene("La figura entra en la sala y mira alrededor.", maxChars = 2000)
        assertTrue(result.isEmpty())
        assertTrue(!result.contains("Alianza oculta"))
    }


    @Test
    fun mentioningAnAbsentCharacterDoesNotAuthorizeTheirPrivateKnowledge() {
        val secret = StoryMemoryBlock(
            id = "azazel-secret", category = "secret", owner = "Azazel",
            title = "Secreto de Azazel", content = "Azazel conoce la ruta del túnel.",
            knownBy = listOf("Azazel"), importance = 5
        )
        val result = SegmentedStoryMemory(listOf(secret)).selectForScene(
            sceneText = "Murray ordena a Belfish que traiga a Azazel.",
            knownCharacterNames = listOf("Murray", "Belfish", "Azazel"),
            priorityCharacterNames = listOf("Murray", "Belfish"),
            maxChars = 2000
        )

        assertTrue(!result.contains("Secreto de Azazel"))
    }

    @Test
    fun knownReaderCanRetrieveRelationshipMemoryWhenSubjectIsOffScene() {
        val relationship = StoryMemoryBlock(
            id = "shared-secret", category = "relationship", owner = "Leila",
            title = "Alianza que conoce Ana", content = "Ana conoce el pacto de Leila con el guardián.",
            knownBy = listOf("Ana"), importance = 5
        )
        val result = SegmentedStoryMemory(listOf(relationship))
            .selectForScene("Ana entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Ana"))
        assertTrue(result.contains("Alianza que conoce Ana"))
    }

    @Test
    fun ownedCharacterProfilesAreNotInjectedWhenSceneDoesNotIdentifyTheirOwner() {
        val leila = StoryMemoryBlock(
            id = "leila", category = "character", owner = "Leila",
            title = "Ficha privada de Leila", content = "Leila oculta una alianza.",
            importance = 5
        )
        val generic = StoryMemoryBlock(
            id = "generic", category = "character",
            title = "Contexto general de personajes", content = "Los viajeros desconfían de la guardia.",
            importance = 3
        )
        val result = SegmentedStoryMemory(listOf(leila, generic))
            .selectForScene(
                "La figura entra en la sala y mira alrededor.",
                knownCharacterNames = listOf("Leila"),
                maxChars = 2000
            )
        assertTrue(!result.contains("Ficha privada de Leila"))
        assertTrue(result.contains("Contexto general de personajes"))
    }

    @Test
    fun explicitlyMentionedCharacterProfileRemainsAvailable() {
        val leila = StoryMemoryBlock(
            id = "leila", category = "character", owner = "Leila",
            title = "Ficha de Leila", content = "Leila oculta una alianza.",
            importance = 5
        )
        val result = SegmentedStoryMemory(listOf(leila))
            .selectForScene("Leila observa la puerta.", knownCharacterNames = listOf("Leila"), maxChars = 2000)
        assertTrue(result.contains("Ficha de Leila"))
    }

    @Test
    fun characterProfilesCanBeScopedToCurrentSpeakersWithoutHidingSharedWorldFacts() {
        val murray = StoryMemoryBlock(
            id = "murray", category = "character", owner = "Murray",
            title = "Ficha de Murray", content = "Murray es un general pragmático.",
            importance = 5
        )
        val liana = StoryMemoryBlock(
            id = "liana", category = "character", owner = "Liana",
            title = "Ficha de Liana", content = "Liana es una consejera reservada.",
            importance = 5
        )
        val world = StoryMemoryBlock(
            id = "agnar", category = "world", title = "Frontera de Agnar",
            content = "La frontera de Agnar está bajo presión.",
            importance = 4
        )

        val result = SegmentedStoryMemory(listOf(murray, liana, world)).selectForScene(
            sceneText = "Murray y Liana informan sobre la frontera de Agnar.",
            knownCharacterNames = listOf("Murray", "Liana"),
            maxChars = 2000,
            priorityCharacterNames = listOf("Murray"),
            characterProfileNames = listOf("Murray")
        )

        assertTrue(result.contains("Ficha de Murray"))
        assertTrue(!result.contains("Ficha de Liana"))
        assertTrue(result.contains("Frontera de Agnar"))
    }

    @Test
    fun personalityEvolutionIsStoredSeparatelyAndRequiresApproval() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val memory = CharacterPersonalityMemory()
            .applyParentheticalText("(Leila es sarcástica.)", identities)
            .proposeEvolution(
                target = "Leila",
                change = "Está más cautelosa tras la traición.",
                evidence = "Leila retrocedió y rechazó confiar en el guardián.",
                identities = identities
            )
        assertTrue(memory.canonicalDirectives.size == 1)
        assertTrue(memory.pendingEvolution.size == 1)
        assertTrue(memory.activeEvolution.isEmpty())
        assertTrue(memory.toPromptText().contains("Ignóralas al narrar"))
        assertTrue(!memory.toPromptText().contains("Está más cautelosa"))
    }

    @Test
    fun approvedEvolutionDoesNotOverwriteCanonicalPersonality() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val memory = CharacterPersonalityMemory()
            .applyParentheticalText("(Leila es sarcástica.)", identities)
            .proposeEvolution(
                "Leila",
                "Se muestra desconfiada por ahora.",
                "Leila evita responder tras una amenaza.",
                identities
            )
        val approved = memory.approveEvolution(memory.pendingEvolution.single().id, identities)
        val prompt = approved.toPromptText()
        assertTrue(approved.canonicalDirectives.size == 1)
        assertTrue(approved.activeEvolution.size == 1)
        assertTrue(prompt.contains("NÚCLEO CANÓNICO"))
        assertTrue(prompt.contains("EVOLUCIÓN NARRATIVA ACTUAL"))
        assertTrue(prompt.contains("No reescribas el núcleo canónico"))
    }

    @Test
    fun evolutionCannotBeProposedOrApprovedForUnconfirmedIdentity() {
        val uncertain = NarrativeMemory(listOf(CharacterIdentity(name = "Leila", confidence = "probable")))
        val empty = CharacterPersonalityMemory().proposeEvolution(
            "Leila", "Se muestra desconfiada.", "Evita responder.", uncertain
        )
        assertTrue(empty.evolution.isEmpty())
        val confirmed = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val proposal = empty.proposeEvolution(
            "Leila", "Se muestra desconfiada.", "Evita responder.", confirmed
        )
        val demoted = NarrativeMemory(listOf(CharacterIdentity(name = "Leila", confidence = "probable")))
        val blocked = proposal.approveEvolution(proposal.pendingEvolution.single().id, demoted)
        assertTrue(blocked.pendingEvolution.size == 1)
        assertTrue(blocked.activeEvolution.isEmpty())
    }

    @Test
    fun personalityEvolutionSurvivesJsonRoundTripAndCanBeRejected() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val memory = CharacterPersonalityMemory().proposeEvolution(
            "Leila", "Está más reservada.", "Leila evita hablar del pasado.", identities
        )
        val restored = CharacterPersonalityMemory.fromJson(memory.toJson())!!
        assertTrue(restored.pendingEvolution.size == 1)
        val rejected = restored.rejectEvolution(restored.pendingEvolution.single().id)
        assertTrue(rejected.pendingEvolution.isEmpty())
        assertTrue(rejected.evolution.single().status == "rejected")
    }

    @Test
    fun legacyPersonalityDirectivesLoadAsCanonicalCore() {
        val legacy = """{"version":1,"directives":[{"target":"Leila","instruction":"Leila es sarcástica."}]}"""
        val restored = CharacterPersonalityMemory.fromJson(legacy)!!
        assertTrue(restored.canonicalDirectives.single().target == "Leila")
        assertTrue(restored.evolution.isEmpty())
    }


    @Test
    fun rejectedEvolutionIsRetainedForAuditButNeverSentToNarrator() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val proposed = CharacterPersonalityMemory().proposeEvolution(
            "Leila", "Se muestra distante.", "Leila se aleja tras la discusión.", identities
        )
        val rejected = proposed.rejectEvolution(proposed.pendingEvolution.single().id)
        assertTrue(rejected.evolution.single().status == "rejected")
        assertTrue(!rejected.hasContent)
        assertTrue(rejected.toPromptText().contains("No hay cambios"))
        assertTrue(!rejected.toPromptText().contains("Se muestra distante"))
    }


    @Test
    fun orchestratorPersonalityProposalsAreReviewableAndIgnoreUnknownTargets() {
        val identities = NarrativeMemory(listOf(
            CharacterIdentity(name = "Leila"),
            CharacterIdentity(name = "Mara", confidence = "probable")
        ))
        val raw = """{"character_developments":[
            {"target":"Leila","change":"Se muestra más cautelosa.","evidence":"Leila rechaza entrar sola."},
            {"target":"Mara","change":"Confía en el grupo.","evidence":"Mara acepta la ayuda."},
            {"target":"Desconocida","change":"Se enfada.","evidence":"Grita."}
        ]}"""
        val memory = CharacterPersonalityMemory().mergeProposalsFromOrchestrator(raw, identities)
        assertTrue(memory.pendingEvolution.size == 1)
        assertTrue(memory.pendingEvolution.single().target == "Leila")
        assertTrue(memory.toPromptText().contains("pendientes de aprobación"))
        assertTrue(!memory.toPromptText().contains("Se muestra más cautelosa"))
    }

    @Test
    fun malformedOrchestratorPersonalityJsonDoesNotChangeMemory() {
        val original = CharacterPersonalityMemory()
        assertTrue(original.mergeProposalsFromOrchestrator("no es json", NarrativeMemory()) == original)
    }


    @Test
    fun rejectedOrActiveEvolutionCannotBeReapprovedOrRejectedAgain() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val proposed = CharacterPersonalityMemory().proposeEvolution(
            "Leila", "Se muestra distante.", "Leila se aleja.", identities
        )
        val id = proposed.pendingEvolution.single().id
        val rejected = proposed.rejectEvolution(id)
        assertTrue(rejected.approveEvolution(id, identities).evolution.single().status == "rejected")
        val active = proposed.approveEvolution(id, identities)
        assertTrue(active.rejectEvolution(id).evolution.single().status == "active")
    }

    @Test
    fun revertingActiveEvolutionPreservesPendingProposals() {
        val identities = NarrativeMemory(listOf(CharacterIdentity(name = "Leila")))
        val memory = CharacterPersonalityMemory()
            .proposeEvolution("Leila", "Se muestra distante.", "Leila se aleja.", identities)
        val active = memory.approveEvolution(memory.pendingEvolution.single().id, identities)
            .proposeEvolution("Leila", "Habla con cautela.", "Leila evita responder.", identities)
        val reverted = active.clearEvolution("Leila")
        assertTrue(reverted.activeEvolution.isEmpty())
        assertTrue(reverted.pendingEvolution.size == 1)
    }

    @Test
    fun legacyRelationshipIsRecoveredOnlyWhenNamedParticipantIsInScene() {
        val legacy = StoryMemory(
            relationships = listOf("Ana conoce el pasado de Leila."),
            characters = listOf("Ana: exploradora", "Leila: guardiana")
        )
        val story = Story(title = "Prueba", premise = "Fantasía", characterName = "Ethequiel")
        val restored = SegmentedStoryMemory.fromJson(
            SegmentedStoryMemory().mergeLegacy(legacy, story).toJson()
        )!!

        val anaScene = restored.selectForScene("Ana entra en la sala.", knownCharacterNames = listOf("Ana", "Leila"), priorityCharacterNames = listOf("Ana"))
        assertTrue(anaScene.contains("Relación 1"))
        assertTrue(anaScene.contains("participantes nombrados explícitamente en esta relación heredada"))
        val unrelatedScene = restored.selectForScene("Mara entra en la sala.", knownCharacterNames = listOf("Ana", "Leila"), priorityCharacterNames = listOf("Mara"))
        assertTrue(!unrelatedScene.contains("Relación 1"))
    }

    @Test
    fun legacyRelationshipRequiresParticipantMentionInsideRelationshipText() {
        val legacy = StoryMemory(
            relationships = listOf("Existe una alianza antigua."),
            characters = listOf("Ana: exploradora")
        )
        val story = Story(title = "Prueba", premise = "Fantasía", characterName = "Ethequiel")
        val migrated = SegmentedStoryMemory().mergeLegacy(legacy, story)
        val result = migrated.selectForScene("Ana entra en la sala.", knownCharacterNames = listOf("Ana"), priorityCharacterNames = listOf("Ana"))
        assertTrue(!result.contains("Relación 1"))
    }

    @Test
    fun newRelationshipWithEmptyKnownByRemainsPrivate() {
        val relationship = StoryMemoryBlock(
            id = "new-private", category = "relationship", owner = "Ana",
            title = "Relación privada", content = "Ana conoce un secreto.",
            knownBy = emptyList()
        )
        val result = SegmentedStoryMemory(listOf(relationship))
            .selectForScene("Ana entra en la sala.", knownCharacterNames = listOf("Ana"))
        assertTrue(!result.contains("Relación privada"))
    }

    @Test
    fun legacyRelationshipMarkerSurvivesJsonRoundTrip() {
        val legacy = StoryMemory(relationships = listOf("Ana conoce el pasado de Leila."))
        val migrated = SegmentedStoryMemory().mergeLegacy(
            legacy, Story(title = "Prueba", premise = "Fantasía", characterName = "Ethequiel")
        )
        val restored = SegmentedStoryMemory.fromJson(migrated.toJson())!!
        assertTrue(restored.blocks.single { it.category == "relationship" }.legacyRelationship)
    }

    @Test
    fun legacyRelationshipCanBeRecoveredThroughProtagonistName() {
        val story = Story(title = "Prueba", premise = "Fantasía", characterName = "Ethequiel")
        val legacy = StoryMemory(
            relationships = listOf("Ethequiel conoce el secreto de la antigua fortaleza.")
        )
        val migrated = SegmentedStoryMemory().mergeLegacy(legacy, story)
        val result = migrated.selectForScene(
            "Ethequiel entra en la fortaleza.",
            knownCharacterNames = listOf(story.characterName),
            priorityCharacterNames = listOf(story.characterName)
        )
        assertTrue(result.contains("Relación 1"))
    }


    @Test
    fun replayingTheSameSegmentedBatchDoesNotDuplicateOrRewriteExistingBlocks() {
        val original = SegmentedStoryMemory(listOf(
            StoryMemoryBlock(
                id = "leila", category = "character", owner = "Leila",
                title = "Ficha de Leila", content = "Leila protege el santuario.",
                tags = listOf("guardiana"), importance = 4, updatedAt = 123L
            )
        ))
        val update = SegmentedStoryMemory(listOf(
            StoryMemoryBlock(
                id = "leila", category = "character", owner = "Leila",
                title = "Ficha de Leila", content = "Leila protege el santuario.",
                tags = listOf("guardiana"), importance = 4, updatedAt = 456L
            ),
            StoryMemoryBlock(
                id = "seal", category = "world", title = "El sello",
                content = "El sello antiguo está roto.", importance = 3
            )
        ))

        val firstPass = original.merge(update)
        val replay = firstPass.merge(update)

        assertEquals(2, firstPass.blocks.size)
        assertEquals(firstPass.blocks, replay.blocks)
        assertEquals(123L, replay.blocks.first { it.id == "leila" }.updatedAt)
    }

    @Test
    fun replayingLegacyProjectionKeepsStableBlockIdentitiesAndCount() {
        val story = Story(title = "Prueba", premise = "Fantasía", characterName = "Leila")
        val memory = StoryMemory(
            characters = listOf("Leila: guardiana"),
            facts = listOf("El sello está roto."),
            openThreads = listOf("Quién rompió el sello sigue sin saberse.")
        )

        val firstPass = SegmentedStoryMemory().mergeLegacy(memory, story)
        val replay = firstPass.mergeLegacy(memory, story)

        assertEquals(firstPass.blocks, replay.blocks)
        assertEquals(firstPass.blocks.map { it.id }.toSet(), replay.blocks.map { it.id }.toSet())
    }

    @Test
    fun ownerlessCharacterBlockCannotBypassExplicitKnownByReaders() {
        val restrictedProfile = StoryMemoryBlock(
            id = "ownerless-restricted-profile", category = "character", owner = "",
            title = "Perfil restringido", content = "Murray conoce una debilidad privada.",
            knownBy = listOf("Murray"), importance = 5
        )
        val result = SegmentedStoryMemory(listOf(restrictedProfile)).selectForScene(
            sceneText = "Murray habla con Belfish.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1000
        )

        assertTrue(!result.contains("Perfil restringido"))
    }

    @Test
    fun sharedCategoryWithKnownByIsRestrictedToItsListedReaders() {
        val restrictedWorld = StoryMemoryBlock(
            id = "restricted-world", category = "world", owner = "",
            title = "Ruta reservada", content = "Murray conoce la ruta reservada del norte.",
            knownBy = listOf("Murray"), importance = 5
        )
        val mentionedOnly = SegmentedStoryMemory(listOf(restrictedWorld)).selectForScene(
            sceneText = "Murray aparece mencionado en el informe, pero solo Belfish está aquí.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            priorityCharacterNames = listOf("Belfish"),
            maxChars = 1000
        )
        val authorizedReader = SegmentedStoryMemory(listOf(restrictedWorld)).selectForScene(
            sceneText = "Belfish le pregunta a Murray por la ruta.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1000
        )

        assertTrue(!mentionedOnly.contains("Ruta reservada"))
        assertTrue(authorizedReader.contains("Ruta reservada"))
    }

    @Test
    fun locationCategoryRemainsSharedAndRetrievable() {
        val location = StoryMemoryBlock(
            id = "location", category = "location", title = "Fortaleza del norte",
            content = "La fortaleza se alza sobre el desfiladero.", importance = 4
        )
        val result = SegmentedStoryMemory(listOf(location))
            .selectForScene("fortaleza desfiladero", maxChars = 1000)

        assertTrue(result.contains("Fortaleza del norte"))
    }

    @Test
    fun unknownMemoryCategoriesFailClosedInsteadOfBecomingSharedKnowledge() {
        val uppercaseSecret = StoryMemoryBlock(
            id = "uppercase-secret", category = "SECRET", owner = "Ana",
            title = "Secreto de Ana", content = "Ana conoce la identidad del espía.",
            knownBy = listOf("Ana"), importance = 5
        )
        val unknownCategory = StoryMemoryBlock(
            id = "unknown-category", category = "mystery_private", owner = "Ana",
            title = "Dato sin clasificar", content = "El espía trabaja para el consejo.",
            knownBy = listOf("Ana"), importance = 5
        )

        val result = SegmentedStoryMemory(listOf(uppercaseSecret, unknownCategory))
            .selectForScene(
                "La sala queda en silencio.",
                knownCharacterNames = listOf("Ana"),
                maxChars = 2000
            )

        assertTrue(!result.contains("Secreto de Ana"))
        assertTrue(!result.contains("Dato sin clasificar"))
    }


    @Test
    fun legacyLocationBlocksAreNotTreatedAsCurrentNpcPositionsWithoutTemporalEvidence() {
        val oldLocation = StoryMemoryBlock(
            id = "old-location", category = "location", title = "Aldea vieja",
            content = "El grupo estuvo anteriormente en la aldea vieja.", importance = 5,
            updatedAt = 100L
        )
        val latestLocation = StoryMemoryBlock(
            id = "latest-location", category = "location", title = "Fortaleza actual",
            content = "El grupo se encuentra en la Fortaleza actual.", importance = 1,
            updatedAt = 200L
        )
        val relevantEvent = StoryMemoryBlock(
            id = "shield-event", category = "event", title = "Escudo de plata",
            content = "Murray examina el escudo de plata.", importance = 5,
            updatedAt = 300L
        )

        val result = SegmentedStoryMemory(listOf(oldLocation, latestLocation, relevantEvent))
            .selectForScene(
                sceneText = "Murray pregunta por el escudo.",
                knownCharacterNames = listOf("Alexander", "Murray"),
                priorityCharacterNames = listOf("Alexander", "Murray"),
                characterProfileNames = emptyList(),
                maxChars = 1000
            )

        assertTrue(result.contains("Escudo de plata"))
        assertTrue(!result.contains("Fortaleza actual"))
        assertTrue(!result.contains("Aldea vieja"))
    }
    @Test
    fun structuredLocationUsesStorySequenceInsteadOfWallClockUpdateTime() {
        val older = StoryMemoryBlock(
            id = "murray-old", category = "location", owner = "Murray",
            title = "Ubicación anterior", content = "Murray estaba en la sala norte.",
            importance = 4, updatedAt = 900L,
            worldEvent = WorldEventRecord(
                sourceSequence = 8L, sourceRole = "narrator", state = "arrived",
                destination = "sala norte", scenePresence = "unknown",
                evidence = "Murray llegó a la sala norte."
            )
        )
        val newer = StoryMemoryBlock(
            id = "murray-new", category = "location", owner = "Murray",
            title = "Ubicación actual", content = "Murray viaja hacia la sala oeste.",
            importance = 3, updatedAt = 100L,
            worldEvent = WorldEventRecord(
                sourceSequence = 12L, sourceRole = "narrator", state = "travelling",
                origin = "sala norte", destination = "sala oeste", scenePresence = "absent",
                evidence = "Murray salió de la sala norte y se dirigió a la sala oeste."
            )
        )

        val result = SegmentedStoryMemory(listOf(older, newer)).selectForScene(
            sceneText = "Murray, informa.",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1200
        )

        assertTrue(result.contains("Ubicación actual"))
        assertTrue(result.contains("EN TRÁNSITO"))
        assertTrue(result.contains("secuencia 12"))
        assertTrue(!result.contains("Ubicación anterior"))
    }

    @Test
    fun latestLocationIsTrackedIndependentlyForEachCharacter() {
        val murray = StoryMemoryBlock(
            id = "murray-location", category = "location", owner = "Murray",
            title = "Murray en tránsito", content = "Murray viaja a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 10L, sourceRole = "narrator", state = "travelling",
                origin = "sala del trono", destination = "sala oeste", scenePresence = "absent",
                evidence = "Murray parte hacia la sala oeste."
            )
        )
        val belfish = StoryMemoryBlock(
            id = "belfish-location", category = "location", owner = "Belfish",
            title = "Belfish en la armería", content = "Belfish ha llegado a la armería.",
            worldEvent = WorldEventRecord(
                sourceSequence = 12L, sourceRole = "narrator", state = "arrived",
                destination = "armería", scenePresence = "unknown",
                evidence = "Belfish llegó a la armería."
            )
        )

        val result = SegmentedStoryMemory(listOf(murray, belfish)).selectForScene(
            sceneText = "Murray y Belfish, informadme.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            priorityCharacterNames = listOf("Murray", "Belfish"),
            maxChars = 1600
        )

        assertTrue(result.contains("Murray en tránsito"))
        assertTrue(result.contains("Belfish en la armería"))
        assertTrue(result.contains("Destino: sala oeste"))
        assertTrue(result.contains("Destino: armería"))
    }

    @Test
    fun orchestratorWorldEventMustCiteExactEvidenceFromThePendingSequence() {
        val evidence = "Murray sale de la sala del trono y se dirige a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Viaje de Murray","content":"Murray viaja hacia la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":5,"event_state":"travelling","origin":"sala del trono","destination":"sala oeste","story_time":"","scene_presence":"absent","evidence":"$evidence"}]}"""
        val sourceText = "Al abrirse la puerta, $evidence"
        val source = RecoveryMessage(
            sequence = 5L,
            role = "assistant",
            text = sourceText,
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))
        val event = merged.blocks.singleOrNull()?.worldEvent

        assertTrue(event != null)
        assertEquals(5L, event?.sourceSequence)
        assertEquals(sourceText.indexOf(evidence), event?.sourceOffset)
        assertEquals("narrator", event?.sourceRole)
        assertEquals("travelling", event?.state)
    }

    @Test
    fun orchestratorWorldEventRejectsFabricatedEvidenceAndOutOfBatchSequence() {
        val evidence = "Murray sale de la sala del trono y se dirige a la sala oeste."
        val source = RecoveryMessage(
            sequence = 5L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        val fabricated = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Viaje","content":"Murray llega a la sala oeste.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":5,"event_state":"arrived","destination":"sala oeste","scene_presence":"unknown","evidence":"Murray llega a la sala oeste."}]}"""
        val wrongSequence = fabricated.replace("\"source_sequence\":5", "\"source_sequence\":6")
            .replace("Murray llega a la sala oeste.", "Murray sale de la sala del trono y se dirige a la sala oeste.")

        val rejectedEvidence = SegmentedStoryMemory.mergeOrchestratorJson(
            fabricated, SegmentedStoryMemory(), listOf(source)
        )
        val rejectedSequence = SegmentedStoryMemory.mergeOrchestratorJson(
            wrongSequence, SegmentedStoryMemory(), listOf(source)
        )

        assertTrue(rejectedEvidence.blocks.isEmpty())
        assertTrue(rejectedSequence.blocks.isEmpty())
    }

    @Test
    fun replayingTheSameWorldEventIsIdempotentAndSurvivesJsonRoundTrip() {
        val evidence = "Murray llegó a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Llegada","content":"Murray ha llegado a la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":9,"event_state":"arrived","destination":"sala oeste","scene_presence":"unknown","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(
            sequence = 9L,
            role = "assistant",
            text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        val first = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))
        val replay = SegmentedStoryMemory.mergeOrchestratorJson(raw, first, listOf(source))
        val reloaded = SegmentedStoryMemory.fromJson(replay.toJson())

        assertEquals(1, replay.blocks.size)
        assertEquals(first.blocks, replay.blocks)
        assertEquals("arrived", reloaded?.blocks?.single()?.worldEvent?.state)
        assertEquals(9L, reloaded?.blocks?.single()?.worldEvent?.sourceSequence)
        assertEquals(0, reloaded?.blocks?.single()?.worldEvent?.sourceOffset)
    }


    @Test
    fun historyMutationDropsWorldEventsWhenSourceEvidenceWasEditedOrDeleted() {
        val evidence = "Murray se marcha hacia la sala oeste."
        val block = StoryMemoryBlock(
            id = "murray-departure",
            category = "location",
            owner = "Murray",
            title = "Salida de Murray",
            content = "Murray viaja hacia la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 5L,
                sourceRole = "narrator",
                state = "travelling",
                destination = "sala oeste",
                scenePresence = "absent",
                evidence = evidence
            )
        )
        val archive = SegmentedStoryMemory(listOf(block))

        val edited = archive.retainWorldEventsBackedBy(
            listOf(ChatMessage(sequence = 5L, role = "assistant", text = "Murray permanece en la sala."))
        )
        val deleted = archive.retainWorldEventsBackedBy(emptyList())

        assertTrue(edited.blocks.isEmpty())
        assertTrue(deleted.blocks.isEmpty())
    }

    @Test
    fun historyMutationKeepsAndRebindsEventsWhenExactSourceEvidenceSurvives() {
        val evidence = "Murray se marcha hacia la sala oeste."
        val block = StoryMemoryBlock(
            id = "murray-departure",
            category = "location",
            owner = "Murray",
            title = "Salida de Murray",
            content = "Murray viaja hacia la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 5L,
                sourceRole = "unknown",
                state = "travelling",
                destination = "sala oeste",
                scenePresence = "absent",
                evidence = evidence
            )
        )
        val sourceText = "La puerta se abre. $evidence"
        val reconciled = SegmentedStoryMemory(listOf(block)).retainWorldEventsBackedBy(
            listOf(
                ChatMessage(
                    sequence = 5L,
                    role = "assistant",
                    text = sourceText,
                    segmentKind = ChatSegmentKind.NARRATION.key
                )
            )
        )
        val event = reconciled.blocks.singleOrNull()?.worldEvent

        assertEquals(1, reconciled.blocks.size)
        assertEquals("narrator", event?.sourceRole)
        assertEquals(sourceText.indexOf(evidence), event?.sourceOffset)
    }


    @Test
    fun explicitChronologyCorrectionReplacesEarlierVersionWithSameOwnerAndTitle() {
        val previous = StoryMemoryBlock(
            id = "rebellion-old",
            category = "chronology",
            owner = "Murray",
            title = "Descubrimiento de la rebelión",
            content = "Murray descubre una rebelión en el norte.",
            confidence = "confirmed",
            worldEvent = WorldEventRecord(
                sourceSequence = 4L,
                sourceRole = "narrator",
                state = "confirmed",
                evidence = "Murray descubre una rebelión en el norte."
            )
        )
        val correctionEvidence = "Murray aclara que no era una rebelión, sino un pacto."
        val raw = """{"memory_blocks":[{"category":"chronology","owner":"Murray","title":"Descubrimiento de la rebelión","content":"Murray aclara que era un pacto y no una rebelión.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":8,"event_state":"corrected","scene_presence":"unknown","evidence":"$correctionEvidence"}]}"""
        val source = RecoveryMessage(
            sequence = 8L,
            role = "assistant",
            text = correctionEvidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(
            raw,
            SegmentedStoryMemory(listOf(previous)),
            listOf(source)
        )

        assertEquals(1, merged.blocks.size)
        assertEquals("corrected", merged.blocks.single().worldEvent?.state)
        assertTrue(merged.blocks.single().content.contains("pacto"))
    }

    @Test
    fun chronologyRetrievalUsesStorySequenceWhenArchiveTimesDisagree() {
        val older = StoryMemoryBlock(
            id = "older-event", category = "chronology", title = "Rebelión inicial",
            content = "Murray descubre la rebelión en el norte.", importance = 3,
            updatedAt = 900L,
            worldEvent = WorldEventRecord(
                sourceSequence = 4L, sourceRole = "narrator", state = "confirmed",
                evidence = "Murray descubre la rebelión en el norte."
            )
        )
        val newer = StoryMemoryBlock(
            id = "newer-event", category = "chronology", title = "Tratado posterior",
            content = "Belfish firma el tratado en la capital.", importance = 3,
            updatedAt = 100L,
            worldEvent = WorldEventRecord(
                sourceSequence = 12L, sourceRole = "narrator", state = "confirmed",
                evidence = "Belfish firma el tratado en la capital."
            )
        )

        val result = SegmentedStoryMemory(listOf(older, newer)).selectForScene(
            sceneText = "Murray y Belfish informan sobre la rebelión y el tratado.",
            knownCharacterNames = listOf("Murray", "Belfish"),
            priorityCharacterNames = listOf("Murray", "Belfish"),
            maxChars = 1200
        )

        assertTrue(result.indexOf("Tratado posterior") < result.indexOf("Rebelión inicial"))
    }


    @Test
    fun npcDialogueLocationClaimIsStoredOnlyAsProvisionalAndNeverBecomesCurrentPosition() {
        val claim = "Estoy en la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Declaración de Murray","content":"Murray afirma que está en la sala oeste.","confidence":"hypothesis","importance":3,"known_by":[],"tags":[],"source_sequence":14,"event_state":"provisional","origin":"","destination":"sala oeste","story_time":"","scene_presence":"unknown","evidence":"$claim"}]}"""
        val source = RecoveryMessage(
            sequence = 14L,
            role = "assistant",
            text = claim,
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Murray"
        )
        val merged = SegmentedStoryMemory.mergeOrchestratorJson(
            raw, SegmentedStoryMemory(), listOf(source)
        )
        val result = merged.selectForScene(
            sceneText = "Murray, ¿dónde estás?",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = emptyList(),
            maxChars = 1000
        )

        assertEquals("npc", merged.blocks.single().worldEvent?.sourceRole)
        assertTrue(result.contains("PROVISIONAL"))
        assertTrue(!result.contains("LLEGADA CONFIRMADA"))
    }


    @Test
    fun aNewMovementOrderDoesNotReplaceTheLastConfirmedLocation() {
        val arrived = StoryMemoryBlock(
            id = "murray-arrived", category = "location", owner = "Murray",
            title = "Última ubicación confirmada", content = "Murray está en la sala norte.",
            worldEvent = WorldEventRecord(
                sourceSequence = 8L, sourceRole = "narrator", state = "arrived",
                destination = "sala norte", scenePresence = "unknown",
                evidence = "Murray llegó a la sala norte."
            )
        )
        val ordered = StoryMemoryBlock(
            id = "murray-ordered", category = "location", owner = "Murray",
            title = "Nueva orden de movimiento", content = "Murray recibe la orden de ir a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 12L, sourceRole = "narrator", state = "ordered",
                origin = "sala norte", destination = "sala oeste", scenePresence = "present",
                evidence = "Alexander ordena a Murray dirigirse a la sala oeste."
            )
        )

        val result = SegmentedStoryMemory(listOf(arrived, ordered)).selectForScene(
            sceneText = "Murray informa de la situación.",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1400
        )

        assertTrue(result.indexOf("Última ubicación confirmada") < result.indexOf("Nueva orden de movimiento"))
        assertTrue(result.contains("ORDENADO"))
        assertTrue(result.contains("Destino: sala norte"))
        assertTrue(result.contains("Destino: sala oeste"))
    }


    @Test
    fun laterMovementOrderInSameMessageRemainsVisibleAfterCurrentLocation() {
        val arrived = StoryMemoryBlock(
            id = "murray-arrived-15",
            category = "location",
            owner = "Murray",
            title = "Última ubicación confirmada",
            content = "Murray llega a la sala del trono.",
            worldEvent = WorldEventRecord(
                sourceSequence = 15L,
                sourceRole = "narrator",
                sourceOffset = 20,
                state = "arrived",
                origin = "sala oeste",
                destination = "sala del trono",
                scenePresence = "present",
                evidence = "Murray llega a la sala del trono."
            )
        )
        val ordered = StoryMemoryBlock(
            id = "murray-ordered-15",
            category = "location",
            owner = "Murray",
            title = "Nueva orden de movimiento",
            content = "Murray recibe la orden de ir a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 15L,
                sourceRole = "narrator",
                sourceOffset = 80,
                state = "ordered",
                origin = "sala del trono",
                destination = "sala oeste",
                scenePresence = "present",
                evidence = "Murray recibe la orden de ir a la sala oeste."
            )
        )

        val result = SegmentedStoryMemory(blocks = listOf(arrived, ordered))
            .selectForScene("Murray informa de la situación", maxChars = 2_000)

        assertTrue(result.contains("Última ubicación confirmada"))
        assertTrue(result.contains("Nueva orden de movimiento"))
        assertTrue(result.contains("Destino: sala del trono"))
        assertTrue(result.contains("Destino: sala oeste"))
        assertTrue(result.contains("ORDENADO"))
    }

    @Test
    fun multipleEventsInOneMessageUseEvidenceOffsetAndDoNotResurfaceEarlierPosition() {
        val earlier = StoryMemoryBlock(
            id = "murray-first", category = "location", owner = "Murray",
            title = "Primer tramo", content = "Murray se dirige a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 15L, sourceRole = "narrator", sourceOffset = 12,
                state = "travelling", origin = "sala norte", destination = "sala oeste",
                scenePresence = "absent", evidence = "Murray sale hacia la sala oeste."
            )
        )
        val later = StoryMemoryBlock(
            id = "murray-second", category = "location", owner = "Murray",
            title = "Llegada posterior", content = "Murray llega a la sala del trono.",
            worldEvent = WorldEventRecord(
                sourceSequence = 15L, sourceRole = "narrator", sourceOffset = 78,
                state = "arrived", origin = "sala oeste", destination = "sala del trono",
                scenePresence = "unknown", evidence = "Murray llega a la sala del trono."
            )
        )

        val result = SegmentedStoryMemory(listOf(earlier, later)).selectForScene(
            sceneText = "Murray, informa de tu llegada.",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1200
        )

        assertTrue(result.contains("Llegada posterior"))
        assertTrue(result.contains("Destino: sala del trono"))
        assertTrue(!result.contains("Primer tramo"))
        assertTrue(!result.contains("Destino: sala oeste"))
    }

}
