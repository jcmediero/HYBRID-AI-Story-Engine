package com.hybridai.storyengine.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterIdentityContextBuilderTest {
    @Test
    fun keepsCharacterProfilesAndApprovedEvolutionScopedToTheirOwner() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "Capitán pragmático", "Veterano de frontera."
        )!!
        val belfish = StoryCharacterCatalog.create(
            "story-1", "Belfish", "Comandante ogra", "Habla con ironía áspera."
        )!!
        val archive = SegmentedStoryMemory(blocks = listOf(
            StoryMemoryBlock(
                id = "murray-profile", category = "character", owner = "Murray",
                title = "Experiencia", content = "Conoce las rutas de la frontera.", importance = 5
            ),
            StoryMemoryBlock(
                id = "belfish-profile", category = "character", owner = "Belfish",
                title = "Carácter", content = "Desconfía de los nobles.", importance = 5
            ),
            StoryMemoryBlock(
                id = "murray-misclassified-private", category = "character", owner = "Murray",
                title = "Dato que solo sabe Belfish", content = "Belfish conoce una debilidad secreta de Murray.",
                knownBy = listOf("Belfish"), importance = 5
            ),
            StoryMemoryBlock(
                id = "private-secret", category = "secret", owner = "Murray",
                title = "Secreto", content = "Belfish desconoce esta información."
            )
        ))
        val personality = CharacterPersonalityMemory(
            directives = listOf(
                CharacterPersonalityDirective(target = "Murray", instruction = "Habla con frases secas.")
            ),
            evolution = listOf(
                CharacterPersonalityEvolution(
                    target = "Belfish", change = "Ha empezado a confiar en Murray.",
                    evidence = "Aceptó compartir el mando.", status = "active"
                )
            )
        )

        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray, belfish),
            archive = archive,
            personality = personality,
            identities = NarrativeMemory(characters = listOf(
                CharacterIdentity(name = "Murray", relationshipToProtagonist = "amigo", confidence = "confirmed")
            )),
            activeCharacterNames = listOf("Murray", "Belfish"),
            privateIdentityReaderNames = listOf("Murray")
        )

        assertTrue(context.contains("VOCES: cada NPC debe sonar reconocible"))
        assertTrue(context.contains("no copies giros de otros"))
        assertTrue(context.contains("sin inventar acentos ni muletillas"))
        assertTrue(context.contains("Habla con frases secas."))
        assertTrue(context.contains("Relación confirmada con el protagonista: amigo"))
        assertTrue(context.contains("Conoce las rutas de la frontera."))
        assertTrue(context.contains("Ha empezado a confiar en Murray."))
        assertTrue(context.contains("Desconfía de los nobles."))
        assertFalse(context.contains("Secreto"))
        assertFalse(context.contains("Belfish desconoce esta información."))
        assertFalse(context.contains("Dato que solo sabe Belfish"))
        assertFalse(context.contains("Belfish conoce una debilidad secreta de Murray."))
    }

    @Test
    fun explicitVoiceProfileIsInjectedOnlyIntoItsOwnCharacterCard() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General pragmático", "Veterano de frontera",
            "Frases breves, vocabulario militar y respuestas prácticas; humor seco."
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera", "Elfa diplomática",
            "Frases fluidas, ironía sutil y preguntas incisivas."
        )!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray, liana),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray", "Liana")
        )

        val murrayCard = context.substringAfter("PERSONAJE · Murray").substringBefore("PERSONAJE · Liana")
        val lianaCard = context.substringAfter("PERSONAJE · Liana")
        assertTrue(murrayCard.contains("vocabulario militar"))
        assertFalse(murrayCard.contains("ironía sutil"))
        assertTrue(lianaCard.contains("ironía sutil"))
        assertFalse(lianaCard.contains("vocabulario militar"))
    }

    @Test
    fun resolvesActiveAliasesAndDoesNotInjectInactiveCharacters() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Lía", "Exploradora", "Viajó al norte."
        )!!.copy(aliases = listOf("La exploradora"))
        val inactive = StoryCharacterCatalog.create(
            "story-1", "Murray", "Capitán", "Veterano."
        )!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(character, inactive),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("LA EXPLORADORA")
        )

        assertTrue(context.contains("PERSONAJE · Lía"))
        assertTrue(context.contains("\n"))
        assertFalse(context.contains("\\n"))
        assertFalse(context.contains("PERSONAJE · Murray"))
    }

    @Test
    fun respectsIdentityContextBudget() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Murray", "Capitán", "x".repeat(2000)
        )!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(character),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray"),
            maxChars = 300
        )
        assertTrue(context.length <= 300)
    }

    @Test
    fun preservesRequestedNpcProfilesBeforeEarlierCatalogEntries() {
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera", "Historia extensa. " + "x".repeat(1800)
        )!!
        val belfish = StoryCharacterCatalog.create(
            "story-1", "Belfish", "Comandante ogra", "Voz áspera y directa."
        )!!
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General pragmático", "Habla con frases secas."
        )!!

        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(liana, belfish, murray),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray", "Belfish", "Liana"),
            maxChars = 900
        )

        assertTrue(context.contains("PERSONAJE · Murray"))
        assertTrue(context.contains("PERSONAJE · Belfish"))
        assertTrue(context.length <= 900)
    }

    @Test
    fun directSpeakerKeepsCompleteIdentityBeforeCrowdedSceneProfilesUseTheBudget() {
        val description = "IDENTIDAD_COMPLETA_MURRAY_" + "D".repeat(300)
        val biography = "BIOGRAFIA_PRIVADA_COMPLETA_MURRAY_" + "B".repeat(300)
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", description, biography
        )!!
        val otherCharacters = (1..5).map { index ->
            StoryCharacterCatalog.create(
                "story-1", "NPC $index", "Descripción breve $index", "Trasfondo breve $index"
            )!!
        }
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray) + otherCharacters,
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray") + otherCharacters.map { it.name },
            maxChars = 1800,
            privateIdentityReaderNames = listOf("Murray")
        )

        assertTrue(context.contains("Identidad estable: $description"))
        assertTrue(context.contains("Biografía privada confirmada de este interlocutor: $biography"))
        assertTrue(context.length <= 1800)
    }

    @Test
    fun directInterlocutorsArePrioritizedAheadOfOtherPresentCharacters() {
        val ordered = CharacterIdentityContextBuilder.prioritizeDirectRecipients(
            sceneCharacterNames = listOf("Azazel", "Gudran", "Murray", "Belfish", "Liana"),
            directlyAddressedCharacterNames = listOf("Murray")
        )
        assertTrue(ordered.first() == "Murray")
        assertTrue(ordered == listOf("Murray", "Azazel", "Gudran", "Belfish", "Liana"))
    }

    @Test
    fun identityBudgetNeverCutsBiographyOrDescriptionInTheMiddleOfALine() {
        val description = "GENERAL_IDENTIDAD_COMPLETA_" + "D".repeat(300)
        val biography = "BIOGRAFIA_COMPLETA_" + "B".repeat(300)
        val character = StoryCharacterCatalog.create(
            "story-1", "Murray", description, biography
        )!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(character),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray"),
            maxChars = 1000
        )
        val descriptionLine = context.lines().firstOrNull { it.startsWith("Identidad estable:") }
        val biographyLine = context.lines().firstOrNull { it.startsWith("Biografía privada confirmada de este interlocutor:") }
        assertTrue(descriptionLine == "Identidad estable: $description")
        assertTrue(biographyLine == null || biographyLine == "Biografía privada confirmada de este interlocutor: $biography")
    }


    @Test
    fun onlyTheDirectNpcReceivesPrivateBiographyAndRestrictedIdentityMemory() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General lagarto", "BIOGRAFIA_PRIVADA_MURRAY"
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera elfa", "BIOGRAFIA_PRIVADA_LIANA"
        )!!
        val archive = SegmentedStoryMemory(listOf(
            StoryMemoryBlock(
                id = "murray-private", category = "character", owner = "Murray",
                title = "Expediente de Murray", content = "DATO_PRIVADO_MURRAY",
                knownBy = listOf("Murray"), importance = 5
            ),
            StoryMemoryBlock(
                id = "liana-private", category = "character", owner = "Liana",
                title = "Expediente de Liana", content = "DATO_PRIVADO_LIANA",
                knownBy = listOf("Liana"), importance = 5
            ),
            StoryMemoryBlock(
                id = "liana-public", category = "character", owner = "Liana",
                title = "Dato público de Liana", content = "DATO_PUBLICO_LIANA",
                knownBy = emptyList(), importance = 4
            )
        ))

        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray, liana),
            archive = archive,
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray", "Liana"),
            privateIdentityReaderNames = listOf("Murray")
        )

        assertTrue(context.contains("BIOGRAFIA_PRIVADA_MURRAY"))
        assertTrue(context.contains("DATO_PRIVADO_MURRAY"))
        assertFalse(context.contains("BIOGRAFIA_PRIVADA_LIANA"))
        assertFalse(context.contains("DATO_PRIVADO_LIANA"))
        assertTrue(context.contains("DATO_PUBLICO_LIANA"))
        assertTrue(context.contains("Identidad estable: Consejera elfa"))
    }

    @Test
    fun multiplePresentCharactersDoNotAutomaticallyReceiveEachOthersPrivateBiographies() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General lagarto", "BIOGRAFIA_PRIVADA_MURRAY"
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera elfa", "BIOGRAFIA_PRIVADA_LIANA"
        )!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray, liana),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray", "Liana")
        )

        assertFalse(context.contains("BIOGRAFIA_PRIVADA_MURRAY"))
        assertFalse(context.contains("BIOGRAFIA_PRIVADA_LIANA"))
    }

    @Test
    fun multipleDirectNpcReadersReceiveOnlySharedRestrictedIdentityFacts() {
        val murray = StoryCharacterCatalog.create(
            "story-1", "Murray", "General lagarto", "BIOGRAFIA_PRIVADA_MURRAY"
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1", "Liana", "Consejera elfa", "BIOGRAFIA_PRIVADA_LIANA"
        )!!
        val archive = SegmentedStoryMemory(listOf(
            StoryMemoryBlock(
                id = "murray-private", category = "character", owner = "Murray",
                title = "Expediente de Murray", content = "DATO_PRIVADO_MURRAY",
                knownBy = listOf("Murray"), importance = 5
            ),
            StoryMemoryBlock(
                id = "liana-private", category = "character", owner = "Liana",
                title = "Expediente de Liana", content = "DATO_PRIVADO_LIANA",
                knownBy = listOf("Liana"), importance = 5
            ),
            StoryMemoryBlock(
                id = "shared", category = "character", owner = "Murray",
                title = "Informe compartido", content = "DATO_COMPARTIDO",
                knownBy = listOf("Murray", "Liana"), importance = 5
            )
        ))

        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray, liana),
            archive = archive,
            personality = CharacterPersonalityMemory(),
            activeCharacterNames = listOf("Murray", "Liana"),
            privateIdentityReaderNames = listOf("Murray", "Liana")
        )

        // Both direct interlocutors receive their own biography and private file,
        // without the old all-readers-must-match rule suppressing both.
        assertTrue(context.contains("BIOGRAFIA_PRIVADA_MURRAY"))
        assertTrue(context.contains("BIOGRAFIA_PRIVADA_LIANA"))
        assertTrue(context.contains("DATO_PRIVADO_MURRAY"))
        assertTrue(context.contains("DATO_PRIVADO_LIANA"))
        assertTrue(context.contains("DATO_COMPARTIDO"))
        val murrayStart = context.indexOf("PERSONAJE · Murray")
        val lianaStart = context.indexOf("PERSONAJE · Liana")
        assertTrue(murrayStart >= 0 && lianaStart > murrayStart)
        assertTrue(context.substring(murrayStart, lianaStart).contains("BIOGRAFIA_PRIVADA_MURRAY"))
        assertTrue(context.substring(lianaStart).contains("BIOGRAFIA_PRIVADA_LIANA"))
    }

    @Test
    fun explicitPlayerCorrectionKeepsTwoCharactersDistinctAcrossPersistenceAndPrompting() {
        val learned = NarrativeMemory().learnFromPlayerText("(Durry es el goblin, nones Murray)")

        assertTrue(learned.identityCorrections.contains("Durry es el goblin; no es Murray."))
        val restored = NarrativeMemory.fromJson(learned.toJson())!!
        assertTrue(restored.identityCorrections.contains("Durry es el goblin; no es Murray."))

        val murray = StoryCharacterCatalog.create("story-1", "Murray", "General", "Veterano.")!!
        val context = CharacterIdentityContextBuilder.build(
            characters = listOf(murray),
            archive = SegmentedStoryMemory(),
            personality = CharacterPersonalityMemory(),
            identities = restored,
            activeCharacterNames = listOf("Murray")
        )

        assertTrue(context.contains("Durry es el goblin; no es Murray."))
        assertTrue(context.contains("No fusiones ni intercambies estas identidades."))
    }
}
