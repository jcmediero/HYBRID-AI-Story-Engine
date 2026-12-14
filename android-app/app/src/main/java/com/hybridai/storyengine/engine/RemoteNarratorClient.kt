package com.hybridai.storyengine.engine

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Experimental streaming client for the remote Narrator gateway.
 *
 * The provider API key must remain on the gateway. The app only stores an
 * application access token supplied at runtime by a future secure settings flow.
 * The Android UI owns this client during remote generation and can cancel its active request.
 */
data class RemoteGenerationMetrics(
    val firstTokenMs: Long?,
    val totalMs: Long
)

data class RemoteProviderOption(
    val id: String,
    val name: String,
    val narratorModels: List<String>,
    val orchestratorModels: List<String>
)

class RemoteNarratorClient(
    private val gatewayBaseUrl: String,
    private val appAccessToken: String,
    private val providerId: String = "default",
    private val modelId: String? = null,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 180_000
) {
    @Volatile
    var lastMetrics: RemoteGenerationMetrics? = null
        private set

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    /** Interrupts the current network request, if any. */
    fun cancel() {
        activeConnection?.disconnect()
    }

    /** Fetches the gateway's public provider/model allowlist without exposing provider API keys. */
    suspend fun fetchProviders(): List<RemoteProviderOption> = withContext(Dispatchers.IO) {
        require(appAccessToken.length >= 32) { "El token de acceso remoto no está configurado correctamente." }
        val base = gatewayBaseUrl.trim().trimEnd('/')
        val parsed = URL(base)
        require(parsed.protocol.equals("https", ignoreCase = true) && parsed.host.isNotBlank() && parsed.userInfo == null) {
            "El gateway remoto debe utilizar una dirección HTTPS válida."
        }

        val connection = (URL("$base/api/providers").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = connectTimeoutMs
            readTimeout = connectTimeoutMs
            setRequestProperty("Authorization", "Bearer $appAccessToken")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
        }

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException(
                    when (status) {
                        401, 403 -> "El gateway remoto ha rechazado la autenticación."
                        429 -> "Se ha alcanzado el límite de consultas al gateway."
                        in 500..599 -> "El catálogo remoto no está disponible (HTTP $status)."
                        else -> "No se ha podido consultar el catálogo remoto (HTTP $status)."
                    }
                )
            }

            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val providersJson = JSONObject(response).optJSONArray("providers") ?: return@withContext emptyList()
            buildList {
                for (index in 0 until providersJson.length()) {
                    val item = providersJson.optJSONObject(index) ?: continue
                    val narrator = item.optJSONArray("narrator_models") ?: org.json.JSONArray()
                    val orchestrator = item.optJSONArray("orchestrator_models") ?: org.json.JSONArray()
                    add(
                        RemoteProviderOption(
                            id = item.optString("id"),
                            name = item.optString("name", item.optString("id")),
                            narratorModels = List(narrator.length()) { narrator.optString(it) }.filter { it.isNotBlank() },
                            orchestratorModels = List(orchestrator.length()) { orchestrator.optString(it) }.filter { it.isNotBlank() }
                        )
                    )
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun generate(
        system: String,
        prompt: String,
        temperature: Float = 0.85f,
        maxTokens: Int = 576,
        onToken: ((String) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        require(system.isNotBlank()) { "Las instrucciones del Narrador están vacías." }
        require(prompt.isNotBlank()) { "El prompt del Narrador está vacío." }
        require(appAccessToken.length >= 32) { "El token de acceso remoto no está configurado correctamente." }

        val base = gatewayBaseUrl.trim().trimEnd('/')
        val parsed = URL(base)
        require(parsed.protocol.equals("https", ignoreCase = true)) {
            "El gateway remoto debe utilizar HTTPS."
        }
        require(parsed.host.isNotBlank() && parsed.userInfo == null) {
            "La dirección del gateway no es válida."
        }

        lastMetrics = null
        val started = SystemClock.elapsedRealtime()
        var firstTokenMs: Long? = null
        val output = StringBuilder()
        val connection = (URL("$base/api/generate/stream").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer $appAccessToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Cache-Control", "no-cache")
        }

        activeConnection = connection
        try {
            val body = JSONObject()
                .put("role", "narrator")
                .put("provider_id", providerId)
                .putOpt("model_id", modelId)
                .put("system", system)
                .put("prompt", prompt)
                .put("temperature", temperature.coerceIn(0f, 2f).toDouble())
                .put("max_tokens", maxTokens.coerceIn(1, 4096))
                .toString()

            connection.outputStream.use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
                stream.flush()
            }

            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException(
                    when (status) {
                        401, 403 -> "El gateway remoto ha rechazado la autenticación."
                        429 -> "El proveedor remoto ha alcanzado su límite de solicitudes."
                        in 500..599 -> "El servicio remoto no está disponible (HTTP $status)."
                        else -> "El gateway remoto ha rechazado la petición (HTTP $status)."
                    }
                )
            }

            var eventName = ""
            var dataLine = StringBuilder()
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> eventName = line.substringAfter(':').trim()
                        line.startsWith("data:") -> {
                            if (dataLine.isNotEmpty()) dataLine.append('\n')
                            dataLine.append(line.substringAfter(':').trimStart())
                        }
                        line.isEmpty() -> {
                            val payload = dataLine.toString()
                            when (eventName) {
                                "token" -> {
                                    val fragment = JSONObject(payload).optString("text")
                                    if (fragment.isNotEmpty()) {
                                        if (firstTokenMs == null) {
                                            firstTokenMs = SystemClock.elapsedRealtime() - started
                                        }
                                        output.append(fragment)
                                        onToken?.invoke(fragment)
                                    }
                                }
                                "done" -> {
                                    val metrics = JSONObject(payload)
                                    val measuredFirst = if (metrics.isNull("first_token_ms")) {
                                        firstTokenMs
                                    } else {
                                        metrics.optDouble("first_token_ms").toLong()
                                    }
                                    lastMetrics = RemoteGenerationMetrics(
                                        firstTokenMs = measuredFirst,
                                        totalMs = metrics.optDouble(
                                            "total_ms",
                                            (SystemClock.elapsedRealtime() - started).toDouble()
                                        ).toLong()
                                    )
                                }
                                "error" -> {
                                    val message = runCatching {
                                        JSONObject(payload).optString("message")
                                    }.getOrDefault("")
                                    throw IllegalStateException(
                                        message.ifBlank { "Error durante la generación remota." }
                                    )
                                }
                            }
                            eventName = ""
                            dataLine = StringBuilder()
                        }
                    }
                }
            }

            if (output.isEmpty()) {
                throw IllegalStateException("El Narrador remoto no ha devuelto ningún texto.")
            }
            if (lastMetrics == null) {
                lastMetrics = RemoteGenerationMetrics(
                    firstTokenMs,
                    SystemClock.elapsedRealtime() - started
                )
            }
            output.toString()
        } finally {
            if (activeConnection === connection) activeConnection = null
            connection.disconnect()
        }
    }
}
