package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MessagePrivacyScopeCodecTest {
    @Test
    fun missingAndNullScopesRemainLegacyUnclassified() {
        assertNull(MessagePrivacyScopeCodec.decode(JSONObject()))
        assertNull(MessagePrivacyScopeCodec.decode(JSONObject().put("privateReaders", JSONObject.NULL)))
    }

    @Test
    fun emptyArrayIsExplicitlyPublic() {
        assertEquals(emptyList<String>(), MessagePrivacyScopeCodec.decode(
            JSONObject().put("privateReaders", JSONArray())
        ))
    }

    @Test
    fun decodesCanonicalReadersAndRemovesDuplicates() {
        assertEquals(
            listOf("Azazel", "Liana"),
            MessagePrivacyScopeCodec.decode(
                JSONObject().put("privateReaders", JSONArray(listOf(" Azazel ", "Liana", "Azazel")))
            )
        )
    }

    @Test
    fun rejectsWrongTypesAndBlankReaderNamesInsteadOfTreatingThemAsPublic() {
        assertThrows(IllegalArgumentException::class.java) {
            MessagePrivacyScopeCodec.decode(JSONObject().put("privateReaders", "Azazel"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MessagePrivacyScopeCodec.decode(JSONObject().put("privateReaders", JSONArray(listOf("   "))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MessagePrivacyScopeCodec.decode(JSONObject().put("privateReaders", JSONArray(listOf(42))))
        }
    }

    @Test
    fun encoderDistinguishesLegacyNullFromExplicitPublicScope() {
        assertEquals(JSONObject.NULL, MessagePrivacyScopeCodec.encode(null))
        assertEquals("[]", MessagePrivacyScopeCodec.encode(emptyList<String>()).toString())
        assertEquals("[\"Azazel\"]", MessagePrivacyScopeCodec.encode(listOf(" Azazel ")).toString())
    }

    @Test
    fun encoderRejectsBlankReaderNames() {
        assertThrows(IllegalArgumentException::class.java) {
            MessagePrivacyScopeCodec.encode(listOf(" "))
        }
    }
}
