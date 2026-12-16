package com.hybridai.storyengine.data

import android.content.ContentResolver
import android.content.res.AssetManager
import android.net.Uri
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.net.HttpURLConnection
import java.net.URL

data class ModelInfo(val fileName: String, val sizeBytes: Long, val sha256: String)

class ModelRepository(private val resolver: ContentResolver, filesDir: File) {
    private val modelsDir = File(filesDir, "models").canonicalFile.apply { mkdirs() }

    fun list(): List<ModelInfo> = modelsDir.listFiles()
        ?.filter { file -> file.isFile && file.extension.equals("gguf", ignoreCase = true) && isValidGguf(file) }
        ?.sortedBy { it.name.lowercase() }
        ?.map { file -> ModelInfo(file.name, file.length(), "validado") }
        ?: emptyList()

    /**
     * Installs the GGUF files embedded in the APK into private app storage.
     * Files are copied atomically and never require a document picker or network access.
     */
    fun installBundledModels(assets: AssetManager): List<ModelInfo> {
        val bundled = assets.list("models").orEmpty()
            .filter { it.endsWith(".gguf", ignoreCase = true) }
        require(bundled.isNotEmpty()) { "Esta instalación no contiene modelos GGUF integrados." }

        bundled.forEach { name ->
            require(name.matches(Regex("[A-Za-z0-9._-]+\\.gguf", RegexOption.IGNORE_CASE))) {
                "Nombre de modelo integrado no válido."
            }
            val assetPath = "models/$name"
            val expectedSize = assets.openFd(assetPath).use { it.length }
            val destination = File(modelsDir, name).canonicalFile
            require(destination.parentFile == modelsDir) { "Ruta de modelo no válida." }
            if (destination.isFile && destination.length() == expectedSize) return@forEach

            val temporary = File(modelsDir, "$name.partial")
            temporary.delete()
            assets.open(assetPath, AssetManager.ACCESS_STREAMING).buffered().use { input ->
                temporary.outputStream().buffered().use { output -> input.copyTo(output, 1024 * 1024) }
            }
            require(temporary.length() == expectedSize) { "La copia de $name quedó incompleta." }
            val magic = temporary.inputStream().use { input -> ByteArray(4).also { input.read(it) } }
            require(magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))) {
                "El modelo integrado $name no tiene una cabecera GGUF válida."
            }
            publishAtomically(temporary, destination)
        }
        return list()
    }


    /** Download a GGUF to private storage; publish it only after validation. */
    fun downloadModel(fileName: String, downloadUrl: String, onProgress: (Float) -> Unit): ModelInfo {
        require(fileName.matches(Regex("[A-Za-z0-9._-]+\\.gguf", RegexOption.IGNORE_CASE))) { "Nombre de modelo no válido." }
        val destination = File(modelsDir, fileName).canonicalFile
        require(destination.parentFile == modelsDir) { "Ruta de modelo no válida." }
        val temporary = File(modelsDir, "$fileName.partial")
        temporary.delete()
        val connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000
            readTimeout = 60000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "HYBRID-AI-Story-Engine/1.5")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "El servidor respondió HTTP ${connection.responseCode}. Inténtalo de nuevo." }
            val total = connection.contentLengthLong
            if (total > 0) require(modelsDir.usableSpace > total + 256L * 1024L * 1024L) {
                "No hay espacio suficiente para descargar este modelo."
            }
            connection.inputStream.buffered().use { input ->
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var copied = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        if (total > 0) onProgress((copied.toDouble() / total).toFloat().coerceIn(0f, 1f))
                    }
                }
            }
            if (total > 0) require(temporary.length() == total) { "La descarga quedó incompleta. Vuelve a intentarlo." }
            require(temporary.length() > 100L * 1024L * 1024L) { "El archivo descargado es demasiado pequeño." }
            val magic = temporary.inputStream().use { input -> ByteArray(4).also { input.read(it) } }
            require(magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))) { "El servidor no ha entregado un GGUF válido." }
            val checksum = sha256(temporary)
            publishAtomically(temporary, destination)
            onProgress(1f)
            return ModelInfo(destination.name, destination.length(), checksum)
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    fun importModel(uri: Uri): ModelInfo {
        val displayName = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: ("model-" + java.util.UUID.randomUUID() + ".gguf")
        val safeName = displayName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        require(safeName.endsWith(".gguf", ignoreCase = true)) { "Selecciona un archivo GGUF." }
        val destination = File(modelsDir, safeName).canonicalFile
        require(destination.parentFile == modelsDir) { "Nombre de archivo no válido." }
        val temporary = File.createTempFile("${safeName}.", ".partial", modelsDir)
        try {
            resolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().buffered().use { output -> input.copyTo(output, 1024 * 1024) }
            } ?: error("No se pudo leer el archivo seleccionado.")
            require(temporary.length() > 100L * 1024L * 1024L) {
                "El archivo GGUF está vacío, incompleto o es demasiado pequeño."
            }
            val magic = temporary.inputStream().use { input -> ByteArray(4).also { input.read(it) } }
            require(magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))) {
                "El archivo seleccionado no tiene una cabecera GGUF válida."
            }
            val checksum = sha256(temporary)
            publishAtomically(temporary, destination)
            return ModelInfo(destination.name, destination.length(), checksum)
        } finally {
            temporary.delete()
        }
    }

    /** Publish only a fully validated file, replacing an older model atomically when supported. */
    private fun publishAtomically(temporary: File, destination: File) {
        try {
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun isValidGguf(file: File): Boolean {
        if (file.length() <= 100L * 1024L * 1024L) return false
        val magic = runCatching { file.inputStream().use { input -> ByteArray(4).also { input.read(it) } } }.getOrNull()
        return magic?.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46)) == true
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
