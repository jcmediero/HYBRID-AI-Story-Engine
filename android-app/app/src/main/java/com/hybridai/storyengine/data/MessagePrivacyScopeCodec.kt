package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Strict codec for durable per-message privacy scopes.
 * Missing/null means legacy and must be reconstructed; an empty array means public.
 */
internal object MessagePrivacyScopeCodec {
    fun decode(message: JSONObject): List<String>? {
        if (!message.has("privateReaders") || message.isNull("privateReaders")) return null
        val readers = message.optJSONArray("privateReaders")
            ?: throw IllegalArgumentException("Invalid stored message privacy scope.")
        val decoded = (0 until readers.length()).map { index ->
            val value = readers.opt(index)
            require(value is String && value.isNotBlank()) {
                "Invalid stored message privacy scope."
            }
            value.trim()
        }
        return decoded.distinct()
    }

    fun encode(readers: List<String>?): Any = readers?.let { values ->
        JSONArray().also { array ->
            values.forEach { reader ->
                require(reader.isNotBlank()) { "Invalid message privacy scope." }
                array.put(reader.trim())
            }
        }
    } ?: JSONObject.NULL
}
