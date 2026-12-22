package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        assertTrue(result.contains("Apoyo"))
        assertFalse(result.contains("Pasado"))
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
            .selectForScene("mi origen cambió aquella noche.", maxChars = 1000)

        assertTrue(result.contains("Historia personal"))
        assertFalse(result.contains("Vida del reino"))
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

        assertTrue(result.contains("Archivo antiguo"))
        assertFalse(result.contains("Registro menor"))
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
    fun unrelatedPublicWorldAndProtagonistBlocksAreNotRecoveredForAnotherScene() {
        val memory = SegmentedStoryMemory(
            listOf(
                StoryMemoryBlock(
                    id = "war", category = "world", title = "Guerra de los siglos",
                    content = "Liana afirma que el rey mantiene una alianza en el norte.", importance = 5
                ),
                StoryMemoryBlock(
                    id = "origin", category = "protagonist", title = "Origen de Alexander",
                    content = "Alexander gobierna el continente oriental.", owner = "Alexander", importance = 5
                )
            )
        )

        val result = memory.selectForScene(
            sceneText = "que insinuas liana?",
            knownCharacterNames = listOf("Alexander", "Liana"),
            priorityCharacterNames = listOf("Alexander", "Liana"),
            characterProfileNames = emptyList(),
            maxChars = 2000
        )

        assertTrue(result.isEmpty())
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

        val result = memory.selectForScene("Ethequiel puerta sótano origen hermanos", knownCharacterNames = listOf("Ethequiel"), maxChars = 5000, priorityCharacterNames = listOf("Ethequiel"), privateKnowledgeReaderNames = listOf("Ethequiel"))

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
            .selectForScene(
                "LEILA habla con ANA.",
                knownCharacterNames = listOf("Leila", "Ana"),
                maxChars = 2000,
                priorityCharacterNames = listOf("Leila", "Ana"),
                privateKnowledgeReaderNames = listOf("Leila", "Ana")
            )
        assertTrue(both.contains("Ficha de Leila"))
        assertTrue(both.contains("Ficha de Ana"))
        // Ana's private fact is available to Ana even while Leila is also addressed,
        // but the prompt explicitly labels the exclusive knowledge boundary.
        assertTrue(both.contains("Secreto de Ana"))
        assertTrue(both.contains("CONOCIMIENTO PRIVADO EXCLUSIVO DE: Ana"))

        val anaDirect = SegmentedStoryMemory(listOf(ana, relationship, leila))
            .selectForScene(
                "Ana, ¿qué sabes? Leila está presente.",
                knownCharacterNames = listOf("Leila", "Ana"),
                maxChars = 2000,
                priorityCharacterNames = listOf("Leila", "Ana"),
                privateKnowledgeReaderNames = listOf("Ana")
            )
        assertTrue(anaDirect.contains("Secreto de Ana"))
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
            .selectForScene("Leila entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Leila"), privateKnowledgeReaderNames = listOf("Leila"))
        assertTrue(leilaScene.contains("La alianza secreta"))
        assertTrue(!leilaScene.contains("Vínculo conocido"))
        val anaScene = SegmentedStoryMemory(listOf(secret, shared))
            .selectForScene("Ana entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Ana"), privateKnowledgeReaderNames = listOf("Ana"))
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
            .selectForScene("Ana entra en la sala.", maxChars = 2000, priorityCharacterNames = listOf("Ana"), privateKnowledgeReaderNames = listOf("Ana"))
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

        val anaScene = restored.selectForScene(
            "Ana entra en la sala.",
            knownCharacterNames = listOf("Ana", "Leila"),
            priorityCharacterNames = listOf("Ana"),
            privateKnowledgeReaderNames = listOf("Ana")
        )
        assertTrue(anaScene.contains("Relación 1"))
        assertTrue(anaScene.contains("CONOCIMIENTO PRIVADO EXCLUSIVO DE: Ana."))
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
            .selectForScene(
                "Ana entra en la sala.",
                knownCharacterNames = listOf("Ana"),
                priorityCharacterNames = listOf("Ana")
            )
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
            priorityCharacterNames = listOf(story.characterName),
            privateKnowledgeReaderNames = listOf(story.characterName)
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
            privateKnowledgeReaderNames = listOf("Murray"),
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
    fun privateKnowledgeIsLimitedToTheDirectlyAddressedNpcNotEveryPresentCharacter() {
        val murraySecret = StoryMemoryBlock(
            id = "murray-secret", category = "secret", owner = "Murray",
            title = "Pacto de Murray", content = "Murray conoce el pacto secreto del puerto.",
            knownBy = listOf("Murray"), importance = 5
        )
        val lianaSecret = StoryMemoryBlock(
            id = "liana-secret", category = "secret", owner = "Liana",
            title = "Secreto de Liana", content = "Liana conoce la identidad del espía.",
            knownBy = listOf("Liana"), importance = 5
        )

        val result = SegmentedStoryMemory(listOf(murraySecret, lianaSecret)).selectForScene(
            sceneText = "Murray, ¿qué sabes del pacto?",
            knownCharacterNames = listOf("Alexander", "Murray", "Liana"),
            priorityCharacterNames = listOf("Alexander", "Murray", "Liana"),
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = listOf("Murray"),
            maxChars = 4000
        )

        assertTrue(result.contains("Pacto de Murray"))
        assertTrue(!result.contains("Secreto de Liana"))
        assertTrue(!result.contains("identidad del espía"))
    }

    @Test
    fun multiNpcPrivateContextSeparatesEachNpcPrivateKnowledge() {
        val shared = StoryMemoryBlock(
            id = "shared-secret", category = "secret", owner = "Murray",
            title = "Secreto compartido", content = "Murray y Liana conocen el pacto del puerto.",
            knownBy = listOf("Murray", "Liana"), importance = 5
        )
        val murrayOnly = StoryMemoryBlock(
            id = "murray-only", category = "secret", owner = "Murray",
            title = "Secreto exclusivo de Murray", content = "Murray conoce la ruta del túnel.",
            knownBy = listOf("Murray"), importance = 5
        )
        val lianaOnly = StoryMemoryBlock(
            id = "liana-only", category = "secret", owner = "Liana",
            title = "Secreto exclusivo de Liana", content = "Liana conoce al traidor.",
            knownBy = listOf("Liana"), importance = 5
        )

        val result = SegmentedStoryMemory(listOf(shared, murrayOnly, lianaOnly)).selectForScene(
            sceneText = "Murray y Liana, informadme.",
            knownCharacterNames = listOf("Murray", "Liana"),
            priorityCharacterNames = listOf("Murray", "Liana"),
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = listOf("Murray", "Liana"),
            maxChars = 4000
        )

        assertTrue(result.contains("Secreto compartido"))
        assertTrue(result.contains("Secreto exclusivo de Murray"))
        assertTrue(result.contains("Secreto exclusivo de Liana"))
        assertTrue(result.contains("CONOCIMIENTO PRIVADO EXCLUSIVO DE: Murray."))
        assertTrue(result.contains("CONOCIMIENTO PRIVADO EXCLUSIVO DE: Liana."))
    }

    @Test
    fun scenePresenceAloneDoesNotAuthorizeAnyPrivateKnowledge() {
        val secret = StoryMemoryBlock(
            id = "secret", category = "secret", owner = "Liana",
            title = "Secreto de Liana", content = "Liana conoce la contraseña de la cripta.",
            knownBy = listOf("Liana"), importance = 5
        )

        val result = SegmentedStoryMemory(listOf(secret)).selectForScene(
            sceneText = "Alexander, Murray y Liana están presentes.",
            knownCharacterNames = listOf("Alexander", "Murray", "Liana"),
            priorityCharacterNames = listOf("Alexander", "Murray", "Liana"),
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = emptyList(),
            maxChars = 4000
        )

        assertTrue(result.isEmpty())
    }


    @Test
    fun readerRestrictedWorldFactsAreNotExposedByScenePresenceAlone() {
        val lianaKnowledge = StoryMemoryBlock(
            id = "liana-route", category = "world", owner = "Liana",
            title = "Ruta reservada", content = "La ruta secreta atraviesa el paso oriental.",
            knownBy = listOf("Liana"), importance = 5
        )
        val sharedKnowledge = StoryMemoryBlock(
            id = "shared-route", category = "world", owner = "Liana",
            title = "Ruta compartida", content = "La ruta pública atraviesa el paso occidental.",
            knownBy = listOf("Murray", "Liana"), importance = 5
        )

        val murrayOnly = SegmentedStoryMemory(listOf(lianaKnowledge, sharedKnowledge)).selectForScene(
            sceneText = "Murray pregunta por la ruta.",
            knownCharacterNames = listOf("Alexander", "Murray", "Liana"),
            priorityCharacterNames = listOf("Alexander", "Murray", "Liana"),
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = listOf("Murray"),
            maxChars = 4000
        )
        assertTrue(murrayOnly.contains("Ruta compartida"))
        assertTrue(!murrayOnly.contains("Ruta reservada"))
        assertTrue(!murrayOnly.contains("paso oriental"))

        val both = SegmentedStoryMemory(listOf(lianaKnowledge, sharedKnowledge)).selectForScene(
            sceneText = "Murray y Liana, informadme de la ruta.",
            knownCharacterNames = listOf("Murray", "Liana"),
            priorityCharacterNames = listOf("Murray", "Liana"),
            characterProfileNames = emptyList(),
            privateKnowledgeReaderNames = listOf("Murray", "Liana"),
            maxChars = 4000
        )
        assertTrue(both.contains("Ruta compartida"))
        assertTrue(both.contains("Ruta reservada"))
        assertTrue(both.contains("CONOCIMIENTO PRIVADO EXCLUSIVO DE: Liana."))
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
        assertTrue(result.contains("posición de evidencia 0"))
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
            sequence = 5L, role = "assistant", text = sourceText,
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
            sequence = 5L, role = "assistant", text = evidence,
            segmentKind = ChatSegmentKind.NARRATION.key
        )
        val fabricated = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Viaje","content":"Murray llega a la sala oeste.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":5,"event_state":"arrived","destination":"sala oeste","scene_presence":"unknown","evidence":"Murray llega a la sala oeste."}]}"""
        val wrongSequence = fabricated
            .replace("\"source_sequence\":5", "\"source_sequence\":6")
            .replace("Murray llega a la sala oeste.", evidence)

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
            sequence = 9L, role = "assistant", text = evidence,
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
            id = "murray-departure", category = "location", owner = "Murray",
            title = "Salida de Murray", content = "Murray viaja hacia la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 5L, sourceRole = "narrator", state = "travelling",
                destination = "sala oeste", scenePresence = "absent", evidence = evidence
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
    fun confirmedWorldHistorySurvivesSourceMessageEditOrDeletion() {
        val evidence = "La ciudad de Zamulay ha sido destruida."
        val event = WorldEventRecord(
            sourceSequence = 42L,
            sourceRole = "narrator",
            state = "confirmed",
            scenePresence = "unknown",
            evidence = evidence
        )
        val block = StoryMemoryBlock(
            id = "zamulay-destroyed",
            category = "event",
            owner = "world",
            title = "Destrucción de Zamulay",
            content = evidence,
            confidence = "confirmed",
            worldEvent = event
        )
        val memory = SegmentedStoryMemory(listOf(block))

        val afterEdit = memory.retainWorldEventsBackedBy(
            listOf(ChatMessage(sequence = 42L, role = "assistant", text = "Zamulay sigue en pie."))
        )
        val afterDeletion = memory.retainWorldEventsBackedBy(emptyList())

        assertEquals(1, afterEdit.blocks.size)
        assertEquals(event, afterEdit.blocks.single().worldEvent)
        assertEquals(1, afterDeletion.blocks.size)
        assertEquals(event, afterDeletion.blocks.single().worldEvent)
    }

    @Test
    fun historyMutationKeepsAndRebindsEventsWhenExactSourceEvidenceSurvives() {
        val evidence = "Murray se marcha hacia la sala oeste."
        val block = StoryMemoryBlock(
            id = "murray-departure", category = "location", owner = "Murray",
            title = "Salida de Murray", content = "Murray viaja hacia la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 5L, sourceRole = "unknown", state = "travelling",
                destination = "sala oeste", scenePresence = "absent", evidence = evidence
            )
        )
        val sourceText = "La puerta se abre. $evidence"
        val reconciled = SegmentedStoryMemory(listOf(block)).retainWorldEventsBackedBy(
            listOf(
                ChatMessage(
                    sequence = 5L, role = "assistant", text = sourceText,
                    segmentKind = ChatSegmentKind.NARRATION.key
                )
            )
        )
        val event = reconciled.blocks.single().worldEvent

        assertEquals(sourceText.indexOf(evidence), event?.sourceOffset)
        assertEquals("narrator", event?.sourceRole)
    }


    @Test
    fun latestMovementOrderRemainsPendingUntilASeparateExecutionEvent() {
        val previousArrival = StoryMemoryBlock(
            id = "murray-arrived", category = "location", owner = "Murray",
            title = "Llegada anterior", content = "Murray estaba en la sala norte.",
            worldEvent = WorldEventRecord(
                sourceSequence = 10L, sourceRole = "narrator", state = "arrived",
                destination = "sala norte", scenePresence = "present",
                evidence = "Murray llega a la sala norte."
            )
        )
        val pendingOrder = StoryMemoryBlock(
            id = "murray-order", category = "location", owner = "Murray",
            title = "Orden pendiente de Murray", content = "Murray recibe la orden de ir a la sala oeste.",
            worldEvent = WorldEventRecord(
                sourceSequence = 12L, sourceRole = "player", state = "ordered",
                origin = "sala norte", destination = "sala oeste", scenePresence = "present",
                evidence = "Murray, ve a la sala oeste."
            )
        )

        val result = SegmentedStoryMemory(listOf(previousArrival, pendingOrder)).selectForScene(
            sceneText = "Murray, ¿qué opinas?",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1200
        )

        assertTrue(result.contains("Orden pendiente de Murray"))
        assertTrue(result.contains("ORDENADO"))
        assertFalse(result.contains("Llegada anterior"))
    }


    @Test
    fun recentConfirmedEventForActiveNpcIsIncludedWithoutKeywordOverlap() {
        val recent = StoryMemoryBlock(
            id = "murray-ambush", category = "event", owner = "Murray",
            title = "Emboscada en el paso", content = "Murray descubre una emboscada preparada por exploradores humanos.",
            worldEvent = WorldEventRecord(
                sourceSequence = 20L, sourceRole = "narrator", state = "confirmed",
                storyTime = "esa mañana", scenePresence = "unknown",
                evidence = "Murray descubre una emboscada en el paso norte."
            )
        )
        val unrelated = StoryMemoryBlock(
            id = "agnar-feast", category = "event", owner = "Agnar",
            title = "Banquete de Agnar", content = "Los nobles celebran un banquete.",
            worldEvent = WorldEventRecord(
                sourceSequence = 21L, sourceRole = "narrator", state = "confirmed",
                scenePresence = "unknown", evidence = "Los nobles de Agnar celebran un banquete."
            )
        )

        val result = SegmentedStoryMemory(listOf(recent, unrelated)).selectForScene(
            sceneText = "Murray, informa.",
            knownCharacterNames = listOf("Murray", "Agnar"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1200
        )

        assertTrue(result.contains("Emboscada en el paso"))
        assertTrue(result.contains("secuencia 20"))
        assertFalse(result.contains("Banquete de Agnar"))
    }

    @Test
    fun privateRecentEventIsNotPrioritizedForUnauthorizedReaders() {
        val privateEvent = StoryMemoryBlock(
            id = "murray-secret-event", category = "event", owner = "Murray",
            title = "Reunión secreta", content = "Murray se reunió en secreto con un emisario.",
            knownBy = listOf("Liana"),
            worldEvent = WorldEventRecord(
                sourceSequence = 22L, sourceRole = "narrator", state = "confirmed",
                scenePresence = "unknown", evidence = "Murray se reunió en secreto con un emisario."
            )
        )

        val result = SegmentedStoryMemory(listOf(privateEvent)).selectForScene(
            sceneText = "Murray, informa.",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            privateKnowledgeReaderNames = emptyList(),
            maxChars = 1200
        )

        assertFalse(result.contains("Reunión secreta"))
        assertFalse(result.contains("emisario"))
    }

    @Test
    fun provisionalRecentEventIsNotInjectedAsCanonicalBackgroundWithoutQueryMatch() {
        val provisional = StoryMemoryBlock(
            id = "murray-rumour", category = "event", owner = "Murray",
            title = "Rumor de traición", content = "Quizá Murray haya recibido una oferta.",
            confidence = "hypothesis",
            worldEvent = WorldEventRecord(
                sourceSequence = 23L, sourceRole = "narrator", state = "provisional",
                scenePresence = "unknown", evidence = "Quizá Murray haya recibido una oferta."
            )
        )

        val result = SegmentedStoryMemory(listOf(provisional)).selectForScene(
            sceneText = "Murray, informa.",
            knownCharacterNames = listOf("Murray"),
            priorityCharacterNames = listOf("Murray"),
            maxChars = 1200
        )

        assertFalse(result.contains("Rumor de traición"))
        assertFalse(result.contains("oferta"))
    }


    @Test
    fun persistedWorldEventsRejectCoercedSequenceAndMalformedEvidenceTypes() {
        val stringSequence = """{"version":3,"blocks":[{"id":"bad-sequence","category":"location","owner":"Murray","title":"Llegada","content":"Murray llega.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"world_event":{"source_sequence":"7","source_role":"narrator","source_offset":0,"event_state":"arrived","origin":"","destination":"sala oeste","story_time":"","scene_presence":"unknown","evidence":"Murray llega a la sala oeste."}}]}"""
        val nonStringEvidence = """{"version":3,"blocks":[{"id":"bad-evidence","category":"location","owner":"Murray","title":"Llegada","content":"Murray llega.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"world_event":{"source_sequence":7,"source_role":"narrator","source_offset":0,"event_state":"arrived","origin":"","destination":"sala oeste","story_time":"","scene_presence":"unknown","evidence":42}}]}"""

        assertTrue(SegmentedStoryMemory.fromJson(stringSequence)?.blocks?.isEmpty() == true)
        assertTrue(SegmentedStoryMemory.fromJson(nonStringEvidence)?.blocks?.isEmpty() == true)
    }


    @Test
    fun orchestratorWorldEventsRejectCoercedEvidenceAndMissingPresenceField() {
        val malformedEvidence = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Llegada","content":"Murray llega.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":7,"event_state":"arrived","scene_presence":"unknown","evidence":42}]}"""
        val missingPresence = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Llegada","content":"Murray llega.","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":7,"event_state":"arrived","evidence":"Murray llega a la sala oeste."}]}"""

        assertTrue(SegmentedStoryMemory.mergeOrchestratorJson(malformedEvidence, SegmentedStoryMemory()).blocks.isEmpty())
        assertTrue(SegmentedStoryMemory.mergeOrchestratorJson(missingPresence, SegmentedStoryMemory()).blocks.isEmpty())
    }


    @Test
    fun correctionTargetsExactSourceSequenceAndPreservesIndependentSameTitleEvent() {
        fun eventJson(sequence: Int, title: String, evidence: String) =
            """{"memory_blocks":[{"category":"event","owner":"Murray","title":"$title","content":"$evidence","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":$sequence,"event_state":"confirmed","scene_presence":"unknown","evidence":"$evidence"}]}"""

        val firstEvidence = "Murray se reunió con el espía en la sala norte."
        val secondEvidence = "Murray se reunió con el emisario en la sala oeste."
        val correctionEvidence = "Murray aclara que la reunión con el emisario fue en la sala este."
        val firstSource = RecoveryMessage(5L, "assistant", firstEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val secondSource = RecoveryMessage(8L, "assistant", secondEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val correctionSource = RecoveryMessage(12L, "assistant", correctionEvidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val first = SegmentedStoryMemory.mergeOrchestratorJson(
            eventJson(5, "Reunión de Murray", firstEvidence), SegmentedStoryMemory(), listOf(firstSource)
        )
        val withSecond = SegmentedStoryMemory.mergeOrchestratorJson(
            eventJson(8, "Reunión de Murray", secondEvidence), first, listOf(secondSource)
        )
        val correction = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Rectificación de la segunda reunión","content":"$correctionEvidence","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":12,"event_state":"corrected","scene_presence":"unknown","supersedes_source_sequence":8,"supersedes_source_offset":0,"evidence":"$correctionEvidence"}]}"""

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(correction, withSecond, listOf(correctionSource))
        val remainingSequences = merged.blocks.mapNotNull { it.worldEvent?.sourceSequence }.toSet()

        assertEquals(setOf(5L, 12L), remainingSequences)
        assertTrue(merged.blocks.any { it.worldEvent?.sourceSequence == 5L && it.title == "Reunión de Murray" })
        assertTrue(merged.blocks.any {
            it.worldEvent?.sourceSequence == 12L &&
                it.worldEvent?.supersedesSourceSequence == 8L &&
                it.worldEvent?.supersedesSourceOffset == 0 &&
                it.title == "Rectificación de la segunda reunión"
        })
    }

    @Test
    fun correctionWithoutExactTargetDoesNotDeleteEarlierEvent() {
        val oldEvidence = "Murray se reunió con el espía en la sala norte."
        val correctionEvidence = "Murray rectifica la ubicación de una reunión anterior."
        val oldSource = RecoveryMessage(4L, "assistant", oldEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val correctionSource = RecoveryMessage(9L, "assistant", correctionEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val oldJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Reunión","content":"$oldEvidence","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":4,"event_state":"confirmed","scene_presence":"unknown","evidence":"$oldEvidence"}]}"""
        val correctionJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Reunión","content":"$correctionEvidence","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":9,"event_state":"corrected","scene_presence":"unknown","evidence":"$correctionEvidence"}]}"""

        val old = SegmentedStoryMemory.mergeOrchestratorJson(oldJson, SegmentedStoryMemory(), listOf(oldSource))
        val merged = SegmentedStoryMemory.mergeOrchestratorJson(correctionJson, old, listOf(correctionSource))

        assertTrue(merged.blocks.any { it.worldEvent?.sourceSequence == 4L })
        assertFalse(merged.blocks.any { it.worldEvent?.sourceSequence == 9L })
    }

    @Test
    fun correctionWithWrongEvidenceOffsetCannotDeleteEarlierEvent() {
        val oldEvidence = "Murray se reunió con el espía en la sala norte."
        val correctionEvidence = "Murray rectifica la ubicación de esa reunión."
        val oldSource = RecoveryMessage(14L, "assistant", oldEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val correctionSource = RecoveryMessage(19L, "assistant", correctionEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val oldJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Reunión","content":"$oldEvidence","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":14,"event_state":"confirmed","scene_presence":"unknown","evidence":"$oldEvidence"}]}"""
        val correctionJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Corrección","content":"$correctionEvidence","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":19,"event_state":"corrected","scene_presence":"unknown","supersedes_source_sequence":14,"supersedes_source_offset":1,"evidence":"$correctionEvidence"}]}"""
        val old = SegmentedStoryMemory.mergeOrchestratorJson(oldJson, SegmentedStoryMemory(), listOf(oldSource))
        val merged = SegmentedStoryMemory.mergeOrchestratorJson(correctionJson, old, listOf(correctionSource))

        assertTrue(merged.blocks.any { it.worldEvent?.sourceSequence == 14L })
        assertFalse(merged.blocks.any { it.worldEvent?.sourceSequence == 19L })
    }

    @Test
    fun acceptedCorrectionSurvivesDeletionOfItsOwnSourceMessage() {
        val oldEvidence = "Murray se reunió con el espía en la sala norte."
        val correctionEvidence = "Murray rectifica: la reunión fue en la sala sur."
        val oldSource = RecoveryMessage(14L, "assistant", oldEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val correctionSource = RecoveryMessage(19L, "assistant", correctionEvidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val oldJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Reunión","content":"$oldEvidence","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":14,"event_state":"confirmed","scene_presence":"unknown","evidence":"$oldEvidence"}]}"""
        val correctionJson = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Rectificación","content":"$correctionEvidence","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":19,"event_state":"corrected","scene_presence":"unknown","supersedes_source_sequence":14,"supersedes_source_offset":0,"evidence":"$correctionEvidence"}]}"""

        val original = SegmentedStoryMemory.mergeOrchestratorJson(oldJson, SegmentedStoryMemory(), listOf(oldSource))
        val corrected = SegmentedStoryMemory.mergeOrchestratorJson(correctionJson, original, listOf(correctionSource))
        val afterSourceDeletion = corrected.retainWorldEventsBackedBy(
            listOf(ChatMessage(sequence = 14L, role = "assistant", text = "Mensaje antiguo editado."))
        )

        val surviving = afterSourceDeletion.blocks.singleOrNull()?.worldEvent
        assertEquals(19L, surviving?.sourceSequence)
        assertEquals("corrected", surviving?.state)
        assertEquals(14L, surviving?.supersedesSourceSequence)
        assertEquals(0, surviving?.supersedesSourceOffset)
    }

    @Test
    fun correctionCannotPointToSameOrFutureSourceSequence() {
        val evidence = "Murray rectifica el informe anterior."
        val source = RecoveryMessage(9L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)
        val sameSequence = """{"memory_blocks":[{"category":"event","owner":"Murray","title":"Corrección","content":"$evidence","confidence":"confirmed","importance":3,"known_by":[],"tags":[],"source_sequence":9,"event_state":"corrected","scene_presence":"unknown","supersedes_source_sequence":9,"supersedes_source_offset":0,"evidence":"$evidence"}]}"""
        val futureSequence = sameSequence.replace("\"supersedes_source_sequence\":9", "\"supersedes_source_sequence\":10")

        assertTrue(SegmentedStoryMemory.mergeOrchestratorJson(sameSequence, SegmentedStoryMemory(), listOf(source)).blocks.isEmpty())
        assertTrue(SegmentedStoryMemory.mergeOrchestratorJson(futureSequence, SegmentedStoryMemory(), listOf(source)).blocks.isEmpty())
    }


    @Test
    fun locationArrivalRejectsEvidenceThatOnlyDescribesMovementTowardDestination() {
        val evidence = "Murray se dirige a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Llegada","content":"Murray ha llegado a la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":30,"event_state":"arrived","destination":"sala oeste","scene_presence":"present","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(30L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertTrue(merged.blocks.isEmpty())
    }

    @Test
    fun locationTravellingRejectsEvidenceThatAlreadyConfirmsArrival() {
        val evidence = "Murray ha llegado a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Viaje","content":"Murray viaja a la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":31,"event_state":"travelling","destination":"sala oeste","scene_presence":"absent","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(31L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertTrue(merged.blocks.isEmpty())
    }

    @Test
    fun orderedLocationRequiresAnExplicitPlayerMovementOrder() {
        val evidence = "Murray se dirige a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Orden","content":"Murray recibe la orden de ir a la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":32,"event_state":"ordered","destination":"sala oeste","scene_presence":"present","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(32L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertTrue(merged.blocks.isEmpty())
    }

    @Test
    fun cancelledLocationRequiresExplicitCancellationEvidence() {
        val evidence = "Murray se dirige a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Cancelación","content":"El viaje de Murray se cancela.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":33,"event_state":"cancelled","destination":"sala oeste","scene_presence":"unknown","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(33L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertTrue(merged.blocks.isEmpty())
    }


    @Test
    fun negatedArrivalDoesNotInvalidateAnOngoingJourney() {
        val evidence = "Murray todavía no ha llegado a la sala oeste."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Viaje","content":"Murray sigue en camino a la sala oeste.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":34,"event_state":"travelling","destination":"sala oeste","scene_presence":"absent","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(34L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertEquals("travelling", merged.blocks.singleOrNull()?.worldEvent?.state)
    }

    @Test
    fun negatedCancellationDoesNotCreateCancelledMovementState() {
        val evidence = "El viaje de Murray no se cancela."
        val raw = """{"memory_blocks":[{"category":"location","owner":"Murray","title":"Cancelación","content":"El viaje de Murray se cancela.","confidence":"confirmed","importance":4,"known_by":[],"tags":[],"source_sequence":35,"event_state":"cancelled","destination":"sala oeste","scene_presence":"unknown","evidence":"$evidence"}]}"""
        val source = RecoveryMessage(35L, "assistant", evidence, segmentKind = ChatSegmentKind.NARRATION.key)

        val merged = SegmentedStoryMemory.mergeOrchestratorJson(raw, SegmentedStoryMemory(), listOf(source))

        assertTrue(merged.blocks.isEmpty())
    }

    @Test
    fun durableEventOrderingDoesNotShuffleSupportingMemory() {
        fun event(id: String, sequence: Long) : StoryMemoryBlock {
            val evidence = "El acontecimiento $sequence cambió el reino."
            return StoryMemoryBlock(
                id = id,
                category = "event",
                title = "Acontecimiento $sequence",
                content = evidence,
                confidence = "confirmed",
                worldEvent = WorldEventRecord(
                    sourceSequence = sequence,
                    sourceRole = "narrator",
                    sourceOffset = 0,
                    state = "confirmed",
                    scenePresence = "unknown",
                    evidence = evidence
                )
            )
        }
        val supporting = (0..500).map { index ->
            StoryMemoryBlock(
                id = "support-$index",
                category = "plot",
                title = "Apunte $index",
                content = "Detalle auxiliar $index"
            )
        }
        val mixed = listOf(
            supporting[0], event("event-3", 3L),
            supporting[1], event("event-1", 1L),
            supporting[2], event("event-2", 2L)
        ) + supporting.drop(3)

        val memory = SegmentedStoryMemory(blocks = mixed).upsert(event("event-4", 4L))

        val events = memory.blocks.filter { it.category == "event" }
        val retainedSupport = memory.blocks.filter { it.category == "plot" && it.id.startsWith("support-") }
        assertEquals(listOf(1L, 2L, 3L, 4L), events.mapNotNull { it.worldEvent?.sourceSequence })
        assertEquals((1..500).map { "support-$it" }, retainedSupport.map { it.id })
        assertEquals("event-1", memory.blocks[0].id)
        assertEquals("support-1", memory.blocks[1].id)
        assertEquals("event-2", memory.blocks[2].id)
        assertEquals("support-2", memory.blocks[3].id)
        assertEquals("event-3", memory.blocks[4].id)
    }

    @Test
    fun confirmedWorldEventsSurviveAuxiliaryMemoryLimitAndReload() {
        val supporting = (1..500).map { index ->
            StoryMemoryBlock(
                id = "support-$index",
                category = "plot",
                title = "Apunte $index",
                content = "Detalle auxiliar $index"
            )
        }
        var memory = SegmentedStoryMemory(blocks = supporting)
        repeat(520) { index ->
            val sequence = index + 1L
            val evidence = "El acontecimiento confirmado número $sequence cambió el reino."
            val event = WorldEventRecord(
                sourceSequence = sequence,
                sourceRole = "narrator",
                sourceOffset = 0,
                state = "confirmed",
                scenePresence = "unknown",
                evidence = evidence
            )
            memory = memory.upsert(
                StoryMemoryBlock(
                    id = "event-$sequence",
                    category = "event",
                    title = "Acontecimiento $sequence",
                    content = evidence,
                    confidence = "confirmed",
                    worldEvent = event
                )
            )
        }

        assertEquals(520, memory.blocks.count { it.category == "event" })
        assertEquals(500, memory.blocks.count { it.category == "plot" })

        val restored = SegmentedStoryMemory.fromJson(memory.toJson())

        assertEquals(520, restored?.blocks?.count { it.category == "event" })
        assertEquals(500, restored?.blocks?.count { it.category == "plot" })
        assertEquals(1L, restored?.blocks?.filter { it.category == "event" }
            ?.minOfOrNull { it.worldEvent?.sourceSequence ?: Long.MAX_VALUE })
        assertEquals(520L, restored?.blocks?.filter { it.category == "event" }
            ?.maxOfOrNull { it.worldEvent?.sourceSequence ?: 0L })
    }

}
