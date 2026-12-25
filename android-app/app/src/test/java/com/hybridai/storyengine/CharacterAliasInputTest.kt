package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterAliasInputTest {
    @Test
    fun aliasContainingCommaRemainsOneAlias() {
        assertEquals(
            listOf("Juan, el Viejo", "El Caminante"),
            CharacterAliasInput.parse("Juan, el Viejo\nEl Caminante")
        )
    }

    @Test
    fun parserTrimsAliasesAndIgnoresBlankLines() {
        assertEquals(
            listOf("La Sombra", "El Norte"),
            CharacterAliasInput.parse("\n  La Sombra  \n\n El Norte \n")
        )
    }

    @Test
    fun parserRemovesDuplicatesUsingCatalogNormalization() {
        assertEquals(
            listOf("El Guardián"),
            CharacterAliasInput.parse("El Guardián\n  EL GUARDIÁN  ")
        )
    }

    @Test
    fun formatAndParsePreserveCommaAndUnicodeAliases() {
        val aliases = listOf("Juan, el Viejo", "La Dama del Río")
        assertEquals(aliases, CharacterAliasInput.parse(CharacterAliasInput.format(aliases)))
    }
}
