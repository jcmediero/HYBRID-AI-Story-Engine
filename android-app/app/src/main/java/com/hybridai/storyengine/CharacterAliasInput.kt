package com.hybridai.storyengine

import com.hybridai.storyengine.data.StoryCharacterCatalog

/**
 * Character Studio's multiline alias editor format.
 *
 * One line represents one alias, so punctuation such as commas remains part of the alias.
 */
internal object CharacterAliasInput {
    fun format(aliases: List<String>): String = aliases.joinToString("\n")

    fun parse(input: String): List<String> =
        input.lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(StoryCharacterCatalog::normalizeName)
            .toList()
}
