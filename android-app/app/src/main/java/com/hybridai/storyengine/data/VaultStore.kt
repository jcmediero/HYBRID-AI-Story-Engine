package com.hybridai.storyengine.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore

data class Story(
    val title: String,
    val premise: String,
    val id: String = UUID.randomUUID().toString(),
    val characterName: String = "",
    val characterDescription: String = "",
    val characterBackground: String = ""
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isIncomplete: Boolean = false
)

class VaultStore(context: Context) {
    private val preferences = context.getSharedPreferences("hybrid_vault", Context.MODE_PRIVATE)
    private val alias = "hybrid_story_vault_key"

    fun readStories(): List<Story> {
        val encoded = preferences.getString("stories", null) ?: return emptyList()
        return runCatching {
            val json = decrypt(encoded)
            val array = JSONArray(json)
            val migrated = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                Story(
                    title = item.getString("title"),
                    premise = item.optString("premise", ""),
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    characterName = item.optString("characterName", ""),
                    characterDescription = item.optString("characterDescription", ""),
                    characterBackground = item.optString("characterBackground", "")
                )
            }
            if ((0 until array.length()).any { array.getJSONObject(it).optString("id").isBlank() }) {
                writeStories(migrated)
            }
            migrated
        }.getOrElse { emptyList() }
    }

    fun writeStories(stories: List<Story>) {
        val array = JSONArray()
        stories.forEach { story ->
            array.put(JSONObject()
                .put("id", story.id)
                .put("title", story.title)
                .put("premise", story.premise)
                .put("characterName", story.characterName)
                .put("characterDescription", story.characterDescription)
                .put("characterBackground", story.characterBackground))
        }
        preferences.edit().putString("stories", encrypt(array.toString())).apply()
    }

    fun deleteStory(storyId: String) {
        preferences.edit()
            .remove("messages_$storyId")
            .remove("story_memory_$storyId")
            .remove("segmented_memory_$storyId")
            .remove("narrative_memory_$storyId")
            .remove("personality_memory_$storyId")
            .remove("diagnostic_report_$storyId")
            .remove("memory_update_pending_$storyId")
            .remove("opening_suppressed_$storyId")
            .apply()
    }

    /** A pending flag survives process death; original chat messages remain the durable event log. */
    fun readMemoryUpdatePending(storyId: String): Boolean =
        preferences.getBoolean("memory_update_pending_$storyId", false)

    fun writeMemoryUpdatePending(storyId: String, pending: Boolean) {
        preferences.edit().putBoolean("memory_update_pending_$storyId", pending).apply()
    }

    fun readOpeningSuppressed(storyId: String): Boolean =
        preferences.getBoolean("opening_suppressed_$storyId", false)

    fun writeOpeningSuppressed(storyId: String, suppressed: Boolean) {
        preferences.edit().putBoolean("opening_suppressed_$storyId", suppressed).apply()
    }

    fun readMessages(storyId: String): List<ChatMessage> {
        val encoded = preferences.getString("messages_$storyId", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(decrypt(encoded))
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                ChatMessage(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    role = item.optString("role", "assistant"),
                    text = item.optString("text", ""),
                    timestamp = item.optLong("timestamp", System.currentTimeMillis()),
                    isIncomplete = item.optBoolean("isIncomplete", false)
                )
            }
        }.getOrElse { emptyList() }
    }

    fun writeMessages(storyId: String, messages: List<ChatMessage>) {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("text", message.text)
                .put("timestamp", message.timestamp)
                .put("isIncomplete", message.isIncomplete))
        }
        preferences.edit().putString("messages_$storyId", encrypt(array.toString())).apply()
    }

    fun readDiagnosticReport(storyId: String): String {
        val encoded = preferences.getString("diagnostic_report_$storyId", null) ?: return ""
        return runCatching { decrypt(encoded) }.getOrElse { "" }
    }

    fun writeDiagnosticReport(storyId: String, report: String) {
        if (report.isBlank()) {
            preferences.edit().remove("diagnostic_report_$storyId").apply()
        } else {
            preferences.edit().putString("diagnostic_report_$storyId", encrypt(report)).apply()
        }
    }
    fun readStoryMemory(storyId: String): StoryMemory {
        val encoded = preferences.getString("story_memory_$storyId", null) ?: return StoryMemory()
        return runCatching { StoryMemory.fromJson(decrypt(encoded)) ?: StoryMemory() }
            .getOrElse { StoryMemory() }
    }

    fun writeStoryMemory(storyId: String, memory: StoryMemory) {
        preferences.edit().putString("story_memory_$storyId", encrypt(memory.toJson())).apply()
    }

    fun readSegmentedStoryMemory(storyId: String): SegmentedStoryMemory {
        val encoded = preferences.getString("segmented_memory_$storyId", null)
            ?: return SegmentedStoryMemory()
        return runCatching {
            SegmentedStoryMemory.fromJson(decrypt(encoded)) ?: SegmentedStoryMemory()
        }.getOrElse { SegmentedStoryMemory() }
    }

    fun writeSegmentedStoryMemory(storyId: String, memory: SegmentedStoryMemory) {
        preferences.edit()
            .putString("segmented_memory_$storyId", encrypt(memory.toJson()))
            .apply()
    }

    fun readNarrativeMemory(storyId: String): NarrativeMemory {
        val encoded = preferences.getString("narrative_memory_$storyId", null) ?: return NarrativeMemory()
        return runCatching { NarrativeMemory.fromJson(decrypt(encoded)) ?: NarrativeMemory() }
            .getOrElse { NarrativeMemory() }
    }

    fun writeNarrativeMemory(storyId: String, memory: NarrativeMemory) {
        preferences.edit().putString("narrative_memory_$storyId", encrypt(memory.toJson())).apply()
    }

    fun readPersonalityMemory(storyId: String): CharacterPersonalityMemory {
        val encoded = preferences.getString("personality_memory_$storyId", null) ?: return CharacterPersonalityMemory()
        return runCatching { CharacterPersonalityMemory.fromJson(decrypt(encoded)) ?: CharacterPersonalityMemory() }
            .getOrElse { CharacterPersonalityMemory() }
    }

    fun writePersonalityMemory(storyId: String, memory: CharacterPersonalityMemory) {
        preferences.edit().putString("personality_memory_$storyId", encrypt(memory.toJson())).apply()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 12) { "Datos cifrados incompletos." }
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
