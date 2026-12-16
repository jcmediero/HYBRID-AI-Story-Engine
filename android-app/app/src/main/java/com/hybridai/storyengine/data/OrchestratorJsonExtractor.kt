package com.hybridai.storyengine.data

/**
 * Extracts one complete top-level JSON object from model output that may contain
 * harmless prose before or after it. Braces inside quoted JSON strings are ignored.
 *
 * A second object or stray brace outside the first object is rejected so a
 * concatenated or ambiguous response cannot be mistaken for one valid update.
 */
internal object OrchestratorJsonExtractor {
    fun extractSingleObject(raw: String): String? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        // Any brace before the candidate means the output contains an earlier
        // object fragment. Do not silently skip it and accept a later object.
        if (raw.substring(0, start).any { it == '{' || it == '}' }) return null

        var depth = 0
        var inString = false
        var escaped = false

        for (index in start until raw.length) {
            val char = raw[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }

            when (char) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth < 0) return null
                    if (depth == 0) {
                        val trailing = raw.substring(index + 1)
                        if (trailing.any { it == '{' || it == '}' }) return null
                        return raw.substring(start, index + 1)
                    }
                }
            }
        }
        return null
    }
}
