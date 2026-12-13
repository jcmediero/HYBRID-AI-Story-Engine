package com.hybridai.storyengine

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.hybridai.storyengine.data.ModelRepository
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.VaultStore
import com.hybridai.storyengine.engine.EngineRole
import com.hybridai.storyengine.engine.NativeLlamaEngine

class MainActivity : FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private lateinit var vault: VaultStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = VaultStore(applicationContext)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (unlocked) StoryHome(vault) else LockedScreen { authenticate() }
                }
            }
        }
    }

    private fun authenticate() {
        val manager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) return
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquear HYBRID AI")
            .setSubtitle("Tus historias permanecen almacenadas en este dispositivo")
            .setAllowedAuthenticators(authenticators).build()
        prompt.authenticate(info)
    }
}

@Composable private fun LockedScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text("HYBRID AI", style = MaterialTheme.typography.headlineLarge)
        Text("Story Engine · Beta 1.0", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Text("Bóveda local cifrada. Sin permiso de Internet.")
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) { Text("Desbloquear con biometría o PIN") }
    }
}

@Composable private fun StoryHome(vault: VaultStore) {
    val context = LocalContext.current
    val repository = remember(context) { ModelRepository(context.contentResolver, context.filesDir) }
    val engine = remember(context) { NativeLlamaEngine(context) }
    val scope = rememberCoroutineScope()
    DisposableEffect(engine) { onDispose { engine.close() } }

    var stories by remember { mutableStateOf(vault.readStories()) }
    var models by remember { mutableStateOf(repository.list()) }
    var title by remember { mutableStateOf("") }
    var premise by remember { mutableStateOf("") }
    var orchestratorModel by remember { mutableStateOf("") }
    var narratorModel by remember { mutableStateOf("") }
    var orchestratorLoaded by remember { mutableStateOf(false) }
    var narratorLoaded by remember { mutableStateOf(false) }
    var testPrompt by remember { mutableStateOf("Escribe el comienzo de una historia de fantasía oscura en dos párrafos.") }
    var generatedText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("Importa un GGUF y cárgalo. La generación requiere que llama.cpp upstream esté integrado en esta compilación.") }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                runCatching { withContext(Dispatchers.IO) { repository.importModel(uri) } }
                    .onSuccess { model ->
                        models = withContext(Dispatchers.IO) { repository.list() }
                        if (orchestratorModel.isBlank()) orchestratorModel = model.fileName
                        if (narratorModel.isBlank()) narratorModel = model.fileName
                        notice = "Modelo importado al almacenamiento privado: ${model.fileName}"
                    }
                    .onFailure { error -> notice = error.message ?: "No se pudo importar el modelo." }
                busy = false
            }
        }
    }

    fun load(role: EngineRole, fileName: String) {
        if (fileName.isBlank() || busy) return
        scope.launch {
            busy = true
            notice = "Cargando ${if (role == EngineRole.ORCHESTRATOR) "orquestador" else "narrador"}…"
            val result = engine.loadModel(role, fileName)
            result.onSuccess {
                if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = true else narratorLoaded = true
                notice = "Modelo cargado correctamente en memoria."
            }.onFailure { error ->
                if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = false else narratorLoaded = false
                notice = error.message ?: "No se pudo cargar el modelo."
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("HYBRID AI", style = MaterialTheme.typography.headlineMedium)
        Text("Beta 1.0 · Android local-first")
        Spacer(Modifier.height(10.dp))
        Text("Biblioteca GGUF", style = MaterialTheme.typography.titleLarge)
        Text("Los modelos se guardan en el almacenamiento privado de la aplicación.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy, onClick = { modelPicker.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Importar modelo GGUF")
        }
        if (models.isEmpty()) Text("Todavía no hay modelos importados.", style = MaterialTheme.typography.bodySmall)
        else Column(Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState())) {
            models.forEach { model ->
                ListItem(
                    headlineContent = { Text(model.fileName) },
                    supportingContent = { Text("${formatBytes(model.sizeBytes)} · SHA-256 ${model.sha256.take(12)}…") }
                )
                HorizontalDivider()
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Motores locales", style = MaterialTheme.typography.titleLarge)
        Text("Puedes asignar un GGUF distinto a cada función. Mantener dos modelos cargados consume bastante RAM; la generación se ejecuta de una en una.", style = MaterialTheme.typography.bodySmall)
        Text("Orquestador", style = MaterialTheme.typography.titleSmall)
        ModelChoice(models.map { it.fileName }, orchestratorModel, { orchestratorModel = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && orchestratorModel.isNotBlank(), onClick = { load(EngineRole.ORCHESTRATOR, orchestratorModel) }, modifier = Modifier.weight(1f)) { Text(if (orchestratorLoaded) "Recargar" else "Cargar") }
            OutlinedButton(enabled = !busy && orchestratorLoaded, onClick = {
                scope.launch { engine.unloadModel(EngineRole.ORCHESTRATOR); orchestratorLoaded = false; notice = "Orquestador descargado de memoria." }
            }) { Text("Descargar") }
        }
        Text("Narrador", style = MaterialTheme.typography.titleSmall)
        ModelChoice(models.map { it.fileName }, narratorModel, { narratorModel = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && narratorModel.isNotBlank(), onClick = { load(EngineRole.NARRATOR, narratorModel) }, modifier = Modifier.weight(1f)) { Text(if (narratorLoaded) "Recargar" else "Cargar") }
            OutlinedButton(enabled = !busy && narratorLoaded, onClick = {
                scope.launch { engine.unloadModel(EngineRole.NARRATOR); narratorLoaded = false; notice = "Narrador descargado de memoria." }
            }) { Text("Descargar") }
        }

        Spacer(Modifier.height(8.dp))
        Text("Prueba de generación", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(testPrompt, { testPrompt = it }, label = { Text("Prompt de prueba") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(enabled = !busy && narratorLoaded && testPrompt.isNotBlank(), onClick = {
            scope.launch {
                busy = true
                generatedText = ""
                notice = "Generando localmente…"
                runCatching { engine.generate(testPrompt, EngineRole.NARRATOR) }
                    .onSuccess { generatedText = it; notice = "Generación finalizada." }
                    .onFailure { error -> notice = error.message ?: "Error durante la generación." }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Procesando…" else "Generar texto con el narrador") }
        if (generatedText.isNotBlank()) {
            Surface(Modifier.fillMaxWidth(), tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium) {
                Text(generatedText, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Nueva historia", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(title, { title = it }, label = { Text("Título de la historia") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(premise, { premise = it }, label = { Text("Premisa (opcional)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (title.isNotBlank()) {
                stories = stories + Story(title = title.trim(), premise = premise.trim())
                vault.writeStories(stories); title = ""; premise = ""; notice = "Historia guardada en la bóveda cifrada."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Crear historia") }
        Text("Tus historias", style = MaterialTheme.typography.titleLarge)
        Column {
            stories.forEach { story ->
                ListItem(headlineContent = { Text(story.title) }, supportingContent = { Text(story.premise.ifBlank { "Sin premisa" }) })
                HorizontalDivider()
            }
        }
        Text(notice, style = MaterialTheme.typography.bodySmall)
        Text("Modo sin red · No se realizan conexiones externas", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ModelChoice(options: List<String>, selected: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = options.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(selected.ifBlank { "Seleccionar modelo GGUF" })
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelected(option); expanded = false })
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "$bytes bytes"
}
