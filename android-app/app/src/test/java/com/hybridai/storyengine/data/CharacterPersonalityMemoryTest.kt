package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterPersonalityMemoryTest {

    private val identities = NarrativeMemory(
        characters = listOf(
            CharacterIdentity(
                name = "Hermans",
                aliases = listOf("mi hermano", "hermano")
            ),
            CharacterIdentity(
                name = "Elena",
                aliases = listOf("mi hermana", "hermana")
            )
        )
    )

    @Test
    fun capturesDirectiveForExplicitCharacterName() {
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico y bromista, pero conserva su lealtad.)",
            identities
        )

        assertEquals(1, result.directives.size)
        assertEquals("Hermans", result.directives.single().target)
        assertTrue(result.directives.single().instruction.contains("sarcástico"))
    }

    @Test
    fun resolvesRelationshipAliasToKnownCharacter() {
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(A partir de ahora, mi hermana es más desconfiada con los desconocidos.)",
            identities
        )

        assertEquals(1, result.directives.size)
        assertEquals("Elena", result.directives.single().target)
    }

    @Test
    fun accumulatesSeparatePersonalityDirections() {
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico.) " +
                "(Quiero que Hermans sea más protector y cariñoso.)",
            identities
        )

        assertEquals(2, result.directives.size)
        assertTrue(result.toPromptText().contains("sarcástico"))
        assertTrue(result.toPromptText().contains("protector"))
    }

    @Test
    fun ignoresParentheticalTextThatIsNotPersonalityDirection() {
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans abra la puerta y encienda la antorcha.)",
            identities
        )

        assertTrue(result.directives.isEmpty())
    }

    @Test
    fun resetRemovesOnlyTheNamedCharacterDirections() {
        val initial = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico.) " +
                "(Haz que Elena sea más reservada.)",
            identities
        )

        val result = initial.applyParentheticalText(
            "(Recupera la personalidad original de Hermans.)",
            identities
        )

        assertEquals(1, result.directives.size)
        assertEquals("Elena", result.directives.single().target)
    }

    @Test
    fun resetWithoutTargetDoesNotGuessWhenSeveralCharactersExist() {
        val initial = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico.) " +
                "(Haz que Elena sea más reservada.)",
            identities
        )

        val result = initial.applyParentheticalText(
            "(Recupera la personalidad original.)",
            identities
        )

        assertEquals(2, result.directives.size)
    }

    @Test
    fun resetWithoutTargetUsesTheOnlyKnownModifiedCharacter() {
        val initial = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico.)",
            identities
        )

        val result = initial.applyParentheticalText(
            "(Recupera la personalidad original.)",
            identities
        )

        assertTrue(result.directives.isEmpty())
    }

    @Test
    fun supportsNaturalLanguagePersonalityDirections() {
        val result = CharacterPersonalityMemory().applyParentheticalText(
            "(Desde ahora, Hermans habla de forma más cotidiana y es menos solemne.)",
            identities
        )

        assertEquals(1, result.directives.size)
        assertEquals("Hermans", result.directives.single().target)
    }

    @Test
    fun removesACharacterChangeWhenExplicitlyRequested() {
        val initial = CharacterPersonalityMemory().applyParentheticalText(
            "(Haz que Hermans sea más sarcástico.)",
            identities
        )

        val result = initial.applyParentheticalText(
            "(Elimina el cambio de Hermans.)",
            identities
        )

        assertTrue(result.directives.isEmpty())
    }
}
