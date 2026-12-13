package com.hybridai.storyengine.data

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.security.MessageDigest

data class ModelInfo(val fileName: String, val sizeBytes: Long, val sha256: String)

class ModelRepository(private val resolver: ContentResolver, filesDir: File) {
    private val modelsDir = File(filesDir, "models").canonicalFile.apply { mkdirs() }

    fun list(): List<ModelInfo> = modelsDir.listFiles()
        ?.filter { it.isFile && it.extension.equals("gguf", ignoreCase = true) }
        ?.sortedBy { it.name.lowercase() }
        ?.map { file -> ModelInfo(file.name, file.length(), sha256(file)) }
        ?: emptyList()

    fun importModel(uri: Uri): ModelInfo {
        val displayName = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: "model-${java.util.UUID.randomUUID()}.gguf"
        val safeName = displayName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        require(safeName.endsWith(".gguf", ignoreCase = true)) { "Selecciona un archivo GGUF." }
        val destination = File(modelsDir, safeName).canonicalFile
        require(destination.parentFile == modelsDir) { "Nombre de archivo no válido." }
        resolver.openInputStream(uri)?.use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        } ?: error("No se pudo leer el archivo seleccionado.")
        require(destination.length() > 0) { "El archivo GGUF está vacío." }
        return ModelInfo(destination.name, destination.length(), sha256(destination))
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
