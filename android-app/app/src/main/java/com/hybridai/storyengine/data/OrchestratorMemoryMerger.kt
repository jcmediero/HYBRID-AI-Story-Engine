package com.hybridai.storyengine.data

/**
 * Merges incremental Orchestrator output without replacing established canon.
 * Kept pure so recovery after process death and normal turn processing use the
 * exact same merge semantics.
 */
internal object OrchestratorMemoryMerger {
    fun merge(previous: StoryMemory, update: StoryMemory): StoryMemory {
        val background = when {
            update.protagonistBackground.isBlank() -> previous.protagonistBackground
            previous.protagonistBackground.isBlank() -> update.protagonistBackground
            update.protagonistBackground.contains(previous.protagonistBackground, ignoreCase = true) ->
                update.protagonistBackground
            previous.protagonistBackground.contains(update.protagonistBackground, ignoreCase = true) ->
                previous.protagonistBackground
            else -> (previous.protagonistBackground + "\n" + update.protagonistBackground).take(1200)
        }
        return update.copy(
            summary = update.summary.ifBlank { previous.summary },
            characters = (previous.characters + update.characters).distinctBy { it.trim().lowercase() }.takeLast(30),
            relationships = (previous.relationships + update.relationships).distinctBy { it.trim().lowercase() }.takeLast(30),
            facts = (previous.facts + update.facts).distinctBy { it.trim().lowercase() }.takeLast(30),
            locations = (previous.locations + update.locations).distinctBy { it.trim().lowercase() }.takeLast(30),
            openThreads = (previous.openThreads + update.openThreads).distinctBy { it.trim().lowercase() }.takeLast(30),
            protagonistBackground = background,
            protagonistBackgroundUnknowns = (previous.protagonistBackgroundUnknowns + update.protagonistBackgroundUnknowns)
                .distinctBy { it.trim().lowercase() }.takeLast(30),
            protagonistBackgroundHypotheses = (previous.protagonistBackgroundHypotheses + update.protagonistBackgroundHypotheses)
                .distinctBy { it.trim().lowercase() }.takeLast(30),
            updatedAt = System.currentTimeMillis()
        )
    }
}
