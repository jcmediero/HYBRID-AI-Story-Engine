package com.hybridai.storyengine.data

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
                    id = "hypothesis", category = "relationship", title = "Posible parentesco",
                    content = "Podrían ser hermanos, pero no hay pruebas.", confidence = "hypothesis", importance = 5
                )
            )
        )

        val result = memory.selectForScene("puerta sótano origen hermanos", maxChars = 5000)

        assertTrue(result.contains("HECHO CONFIRMADO"))
        assertTrue(result.contains("DATO DESCONOCIDO"))
        assertTrue(result.contains("HIPÓTESIS NO CONFIRMADA"))
        assertTrue(result.contains("nunca se convierten en hechos"))
        assertTrue(result.contains("No deduzcas parentescos, identidades"))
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
            title = "Secreto de Ana", content = "Ana oculta una alianza.", importance = 5
        )

        val leilaOnly = SegmentedStoryMemory(listOf(ana, relationship, leila))
            .selectForScene("LEILA entra en la sala.", knownCharacterNames = listOf("Leila", "Ana"), maxChars = 2000)
        assertTrue(leilaOnly.contains("Ficha de Leila"))
        assertTrue(!leilaOnly.contains("Ficha de Ana"))
        assertTrue(!leilaOnly.contains("Secreto de Ana"))

        val both = SegmentedStoryMemory(listOf(ana, relationship, leila))
            .selectForScene("LEILA habla con ANA.", knownCharacterNames = listOf("Leila", "Ana"), maxChars = 2000)
        assertTrue(both.contains("Ficha de Leila"))
        assertTrue(both.contains("Ficha de Ana"))
        assertTrue(both.contains("Secreto de Ana"))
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
}
