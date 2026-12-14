package com.hybridai.storyengine.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class RemoteNarratorSettings(
    val gatewayUrl: String,
    val accessToken: String,
    val providerId: String,
    val modelId: String
) {
    val isConfigured: Boolean
        get() = gatewayUrl.startsWith("https://", ignoreCase = true) &&
            accessToken.length >= 32 && providerId.isNotBlank() && modelId.isNotBlank()
}

/** Encrypts remote gateway settings with an Android Keystore AES-GCM key. */
class RemoteNarratorSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "remote_narrator_settings",
        Context.MODE_PRIVATE
    )

    fun read(): RemoteNarratorSettings? = runCatching {
        val packed = preferences.getString(KEY_SETTINGS, null) ?: return null
        val bytes = Base64.decode(packed, Base64.NO_WRAP)
        require(bytes.size > 12) { "Configuración remota cifrada no válida." }
        val iv = bytes.copyOfRange(0, 12)
        val encrypted = bytes.copyOfRange(12, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val json = JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))
        RemoteNarratorSettings(
            gatewayUrl = json.getString("gateway_url"),
            accessToken = json.getString("access_token"),
            providerId = json.getString("provider_id"),
            modelId = json.getString("model_id")
        )
    }.getOrNull()

    fun write(settings: RemoteNarratorSettings) {
        require(settings.isConfigured) { "Completa una URL HTTPS, token válido, proveedor y modelo." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(
            JSONObject()
                .put("gateway_url", settings.gatewayUrl.trim().trimEnd('/'))
                .put("access_token", settings.accessToken)
                .put("provider_id", settings.providerId)
                .put("model_id", settings.modelId)
                .toString().toByteArray(Charsets.UTF_8)
        )
        val packed = cipher.iv + encrypted
        check(preferences.edit().putString(KEY_SETTINGS, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "No se pudo guardar la configuración remota."
        }
    }

    fun clear() {
        preferences.edit().remove(KEY_SETTINGS).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "hybrid_ai_remote_narrator_settings_v1"
        const val KEY_SETTINGS = "encrypted_settings"
    }
}
