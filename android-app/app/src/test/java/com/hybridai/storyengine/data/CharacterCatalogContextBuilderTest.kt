package com.hybridai.storyengine.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterCatalogContextBuilderTest {
    @Test
    fun includesFullFichaForCharacterMentionedInCurrentScene() {
        val story = storyWithCharacters()
        val context = CharacterCatalogContextBuilder.build(
            story,
            "Alexander pide a Murray que informe de la situación."
        )
        assertTrue(context.contains("Murray"))
        assertTrue(context.contains("Descripción: Capitán de la guardia"))
        assertTrue(context.contains("Trasfondo: Sirvió en la frontera"))
    }

    @Test
    fun resolvesAliasesAndAccentedNames() {
        val character = StoryCharacterCatalog.create(
            "story-1", "Lía", "Exploradora", "Viajó al norte"
        )!!.copy(aliases = listOf("La exploradora"))
        val story = Story(title = "Test", premise = "", characters = listOf(character))
        val context = CharacterCatalogContextBuilder.build(story, "Alexander habla con la EXPLORADORA.")
        assertTrue(context.contains("Descripción: Exploradora"))
    }

    @Test
    fun unrelatedSceneGetsRosterButNotEveryCharacterBiography() {
        val context = CharacterCatalogContextBuilder.build(
            storyWithCharacters(),
            "La lluvia golpea los ventanales."
        )
        assertTrue(context.contains("Murray"))
        assertFalse(context.contains("Sirvió en la frontera"))
    }

    @Test
    fun emptyCatalogProducesNoAdditionalPromptContext() {
        val story = Story(title = "Test", premise = "")
        assertTrue(CharacterCatalogContextBuilder.build(story, "Escena").isEmpty())
    }

    @Test
    fun contextHonorsItsCharacterBudget() {
        val context = CharacterCatalogContextBuilder.build(
            storyWithCharacters(),
            "Murray",
            maxChars = 120
        )
        assertTrue(context.length <= 120)
    }

    private fun storyWithCharacters(): Story {
        val murray = StoryCharacterCatalog.create(
            "story-1",
            "Murray",
            "Capitán de la guardia",
            "Sirvió en la frontera durante veinte años"
        )!!
        val liana = StoryCharacterCatalog.create(
            "story-1",
            "Liana",
            "Consejera real",
            "Conoce los secretos de la corte"
        )!!
        return Story(title = "Test", premise = "", characters = listOf(murray, liana))
    }
}
