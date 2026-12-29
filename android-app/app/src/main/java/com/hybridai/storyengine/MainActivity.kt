package com.hybridai.storyengine

import android.os.Bundle
import android.os.Build
import android.os.PowerManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import java.time.Instant
import com.hybridai.storyengine.data.ModelRepository
import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryDeletionProjection
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.VaultStore
import com.hybridai.storyengine.data.StoryIndexVaultInspection
import com.hybridai.storyengine.data.StoryIndexStartupRoute
import com.hybridai.storyengine.data.StoryIndexStartupRouter
import com.hybridai.storyengine.data.StoryIndexRecoveryExportCodec
import com.hybridai.storyengine.data.StoryIndexRecoveryDocumentWriter
import com.hybridai.storyengine.data.DiagnosticReportRead
import com.hybridai.storyengine.data.ReadOnlySchema2MessageArchiveReader
import com.hybridai.storyengine.data.PerStoryPersistenceQueue
import com.hybridai.storyengine.data.MessageArchiveLayout
import com.hybridai.storyengine.data.ActivityLogEntry
import com.hybridai.storyengine.data.MemoryUpdateWriteResult
import com.hybridai.storyengine.data.shouldContinueAfterMemoryCommit
import com.hybridai.storyengine.data.StoryMemory
import com.hybridai.storyengine.data.NarrativeMemory
import com.hybridai.storyengine.data.CharacterPersonalityMemory
import com.hybridai.storyengine.data.SegmentedStoryMemory
import com.hybridai.storyengine.data.OrchestratorRecoveryPlanner
import com.hybridai.storyengine.data.OrchestratorPromptBudgeter
import com.hybridai.storyengine.data.OrchestratorMemoryMerger
import com.hybridai.storyengine.data.OrchestratorPromptInstructions
import com.hybridai.storyengine.data.NarratorKnowledgeContextBuilder
import com.hybridai.storyengine.data.CharacterCatalogContextBuilder
import com.hybridai.storyengine.data.CharacterIdentityContextBuilder
import com.hybridai.storyengine.data.StorylinePromptBuilder
import com.hybridai.storyengine.data.OrchestratorRecoveryEligibility
import com.hybridai.storyengine.data.RecoveryMessage
import com.hybridai.storyengine.data.toOrchestratorTranscript
import com.hybridai.storyengine.data.SceneMemoryContextBuilder
import com.hybridai.storyengine.data.NarrativeDiscoveryPhase
import com.hybridai.storyengine.engine.EngineGenerationException
import com.hybridai.storyengine.engine.EngineRole
import com.hybridai.storyengine.engine.EngineRuntime
import com.hybridai.storyengine.engine.ThermalProtectionException
import com.hybridai.storyengine.engine.BackgroundWorkDeferredException
import com.hybridai.storyengine.engine.GenerationCancelledException
import com.hybridai.storyengine.engine.GenerationLimitException
import com.hybridai.storyengine.engine.PromptBudgetExceededException
import com.hybridai.storyengine.engine.shouldResumeDeferredBackgroundWork

private val processIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private data class HistoryMemorySnapshot(
    val story: StoryMemory,
    val segmented: SegmentedStoryMemory,
    val narrative: NarrativeMemory,
    val personality: CharacterPersonalityMemory
)

/**
 * Projects canonical chat history into privacy-scoped Orchestrator input.
 * Legacy scopes are inferred in memory only; this function never rewrites the archive.
 * An explicit whisper whose recipient cannot be resolved is rejected, never made public.
 */
internal fun projectOrchestratorRecoveryMessages(
    messages: List<ChatMessage>,
    story: Story
): List<RecoveryMessage> {
    var activePrivateReaders: List<String> = emptyList()
    return messages.mapIndexed { index, message ->
        val persistedScope = message.privateReaders
        val explicitPrivateIntent =
            message.role == "user" && NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(message.text)

        val resolvedScope: List<String> = when {
            message.role == "user" && explicitPrivateIntent -> {
                val storedRecipients = persistedScope.orEmpty()
                val recipients = if (storedRecipients.isNotEmpty()) storedRecipients else {
                    NarratorTurnControlContextBuilder.explicitPrivateInteractionTargetNames(
                        characters = story.characters,
                        currentAction = message.text
                    )
                }
                require(recipients.isNotEmpty()) {
                    "No se puede recuperar un mensaje privado sin un destinatario verificable."
                }
                recipients
            }
            persistedScope != null -> persistedScope
            message.role == "user" -> NarratorTurnControlContextBuilder.privateInteractionTargetNames(
                characters = story.characters,
                history = messages.take(index + 1),
                currentAction = message.text,
                rawCurrentInput = message.text
            )
            else -> activePrivateReaders
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

        if (message.role == "user") activePrivateReaders = resolvedScope
        val authorizedReaders = if (resolvedScope.isEmpty()) {
            emptyList()
        } else {
            (listOf(story.characterName) + resolvedScope)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
        }

        RecoveryMessage(
            sequence = message.sequence,
            role = message.role,
            text = message.text,
            isIncomplete = message.isIncomplete,
            segmentKind = message.segmentKind,
            speakerName = message.speakerName,
            privateReaders = authorizedReaders
        )
    }
}

class MainActivity : FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private lateinit var vault: VaultStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = VaultStore(applicationContext)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    val context = LocalContext.current
                    var inspection by remember { mutableStateOf<StoryIndexVaultInspection?>(null) }
                    var inspectionAttempt by remember { mutableIntStateOf(0) }
                    var recoveryGateResolved by remember { mutableStateOf(false) }
                    var exportConsentOpen by remember { mutableStateOf(false) }
                    var migrationConsentOpen by remember { mutableStateOf(false) }
                    var exportInProgress by remember { mutableStateOf(false) }
                    var launchExportPicker by remember { mutableStateOf(false) }
                    val documentWriter = remember(context.applicationContext) {
                        StoryIndexRecoveryDocumentWriter.forContext(context.applicationContext)
                    }
                    val createDocumentLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.CreateDocument("application/json")
                    ) { uri ->
                        if (uri == null) {
                            exportInProgress = false
                            inspectionAttempt += 1
                            Toast.makeText(context, "Exportación cancelada. La bóveda no se ha modificado.", Toast.LENGTH_SHORT).show()
                        } else {
                            // Do not keep plaintext story metadata while the external picker is open.
                            // Re-authenticate and inspect the current encrypted index only after a URI is returned.
                            authenticate(
                                onAuthenticated = {
                                    processIoScope.launch {
                                        val exportResult = runCatching {
                                            val report = (vault.inspectStoryIndexForRecovery()
                                                as? StoryIndexVaultInspection.Scanned)?.report
                                                ?: throw IllegalStateException("El índice ya no está disponible para exportación.")
                                            val payload = StoryIndexRecoveryExportCodec.encode(report, Instant.now().toString())
                                            documentWriter.write(uri, payload)
                                        }
                                        withContext(Dispatchers.Main.immediate) {
                                            exportInProgress = false
                                            inspectionAttempt += 1
                                            exportResult.onSuccess { result ->
                                                when (result) {
                                                    StoryIndexRecoveryDocumentWriter.Result.Verified ->
                                                        Toast.makeText(
                                                            context.applicationContext,
                                                            "Inspección escrita y verificada al reabrir el documento. No incluye conversaciones ni memorias; no es una copia completa.",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    StoryIndexRecoveryDocumentWriter.Result.AcceptedUnverified ->
                                                        Toast.makeText(
                                                            context.applicationContext,
                                                            "El proveedor aceptó la escritura, pero no permitió verificar el documento al reabrirlo. No incluye conversaciones ni memorias; no es una copia completa.",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    StoryIndexRecoveryDocumentWriter.Result.Failed ->
                                                        Toast.makeText(
                                                            context.applicationContext,
                                                            "No se completó o verificó la exportación. El proveedor podría haber creado un archivo vacío o parcial; revísalo o elimínalo manualmente. La bóveda original no se modificó.",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                }
                                            }.onFailure {
                                                Toast.makeText(
                                                    context.applicationContext,
                                                    "No se pudo preparar la exportación tras volver a inspeccionar la bóveda. El documento elegido podría estar vacío; revísalo o elimínalo manualmente. La bóveda original no se modificó.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                },
                                onAuthenticationError = {
                                    exportInProgress = false
                                    inspectionAttempt += 1
                                    Toast.makeText(
                                        context,
                                        "No se confirmó la exportación. El selector podría haber creado un documento vacío; revísalo o elimínalo manualmente. La bóveda original no se modificó.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    }

                    LaunchedEffect(unlocked, inspectionAttempt) {
                        if (unlocked) {
                            inspection = null
                            recoveryGateResolved = false
                            inspection = withContext(Dispatchers.IO) {
                                runCatching { vault.inspectStoryIndexForRecovery() }
                                    .getOrElse {
                                        StoryIndexVaultInspection.Unreadable(
                                            StoryIndexVaultInspection.UnreadableReason.RECORD_SCAN
                                        )
                                    }
                            }
                        } else {
                            inspection = null
                            recoveryGateResolved = false
                            exportConsentOpen = false
                            migrationConsentOpen = false
                            exportInProgress = false
                        }
                    }

                    LaunchedEffect(launchExportPicker) {
                        if (launchExportPicker) {
                            launchExportPicker = false
                            runCatching {
                                createDocumentLauncher.launch("hybrid-ai-story-index-recovery.json")
                            }.onFailure {
                                exportInProgress = false
                                inspectionAttempt += 1
                                Toast.makeText(
                                    context,
                                    "No se pudo abrir el selector de documentos. La bóveda no se modificó.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }

                    if (!unlocked) {
                        LockedScreen { authenticate() }
                    } else {
                        val currentInspection = inspection
                        when (StoryIndexStartupRouter.decide(currentInspection, recoveryGateResolved)) {
                            StoryIndexStartupRoute.INSPECTING -> {
                                Column(
                                    Modifier.fillMaxSize().padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.height(12.dp))
                                    Text("Comprobando el índice cifrado sin modificarlo…")
                                }
                            }
                            StoryIndexStartupRoute.STORY_HOME -> StoryHome(vault, lifecycleScope)
                            StoryIndexStartupRoute.RECOVERY_GATE -> {
                                if (currentInspection != null) {
                                    RecoveryGateScreen(
                                        inspection = currentInspection,
                                        exportInProgress = exportInProgress,
                                        onExport = { exportConsentOpen = true },
                                        onContinue = {
                                            val migrationCount =
                                                (currentInspection as? StoryIndexVaultInspection.Scanned)
                                                    ?.report?.needsIdMigrationCount ?: 0
                                            if (migrationCount > 0) migrationConsentOpen = true
                                            else recoveryGateResolved = true
                                        },
                                        onRetry = { inspectionAttempt += 1 },
                                        onLock = { unlocked = false }
                                    )
                                }
                            }
                        }
                    }

                    if (migrationConsentOpen) {
                        AlertDialog(
                            onDismissRequest = { migrationConsentOpen = false },
                            title = { Text("Confirmar migración de identificadores") },
                            text = {
                                Text(
                                    "El lector normal podrá crear IDs nuevos para registros antiguos sin identificador y guardar el índice actualizado. Esto modificará la bóveda. Si también hay registros inválidos o duplicados, la lectura puede fallar sin completar la migración. La inspección no ha cambiado nada. ¿Quieres continuar?"
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        migrationConsentOpen = false
                                        recoveryGateResolved = true
                                    }
                                ) { Text("Migrar y continuar") }
                            },
                            dismissButton = {
                                TextButton(onClick = { migrationConsentOpen = false }) { Text("Cancelar") }
                            }
                        )
                    }

                    if (exportConsentOpen) {
                        AlertDialog(
                            onDismissRequest = { exportConsentOpen = false },
                            title = { Text("Exportar inspección de la bóveda") },
                            text = {
                                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                                    Text("El archivo contendrá datos legibles de las historias y sus personajes.")
                                    Spacer(Modifier.height(8.dp))
                                    Text("No incluye conversaciones, fragmentos de mensajes ni memorias narrativas. No es una copia de seguridad completa.")
                                    Spacer(Modifier.height(8.dp))
                                    Text("El archivo se guardará en el destino que elijas. Si seleccionas un proveedor como Drive, ese proveedor podría sincronizarlo fuera del dispositivo.")
                                    Spacer(Modifier.height(8.dp))
                                    Text("El selector puede crear el documento antes de que empiece la escritura. Si la aplicación se interrumpe, revisa y elimina manualmente cualquier archivo vacío o incompleto.")
                                    Spacer(Modifier.height(8.dp))
                                    Text("No desinstales la aplicación ni borres sus datos confiando en este archivo para conservar tus conversaciones.")
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        exportConsentOpen = false
                                        exportInProgress = true
                                        // The inspection report contains parsed plaintext story metadata.
                                        // Clear it and let Compose apply the empty state before launching the picker.
                                        inspection = null
                                        launchExportPicker = true
                                    },
                                    enabled = !exportInProgress
                                ) { Text("Elegir destino y autenticar") }
                            },
                            dismissButton = {
                                TextButton(onClick = { exportConsentOpen = false }) { Text("Cancelar") }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun authenticate(
        onAuthenticated: (() -> Unit)? = null,
        onAuthenticationError: (() -> Unit)? = null
    ) {
        val manager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            if (onAuthenticated != null) {
                Toast.makeText(this, "No se puede confirmar la autenticación en este momento.", Toast.LENGTH_LONG).show()
                onAuthenticationError?.invoke()
            }
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                    onAuthenticated?.invoke()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (onAuthenticated != null) onAuthenticationError?.invoke()
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(
                if (onAuthenticated != null) "Confirmar exportación de inspección"
                else "Desbloquear HYBRID AI"
            )
            .setSubtitle(
                if (onAuthenticated != null) "Confirma para guardar metadatos legibles de tus historias"
                else "Tus historias permanecen almacenadas en este dispositivo"
            )
            .setAllowedAuthenticators(authenticators).build()
        prompt.authenticate(info)
    }
}

@Composable private fun LockedScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text("HYBRID AI", style = MaterialTheme.typography.headlineLarge)
        Text("Story Engine · ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Text("Bóveda local cifrada. Sin permiso de Internet.")
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) { Text("Desbloquear con biometría o PIN") }
    }
}

@Composable private fun StoryHome(vault: VaultStore, generationScope: CoroutineScope) {
    val context = LocalContext.current
    val repository = remember(context) { ModelRepository(context.contentResolver, context.filesDir) }
    val engine = remember(context.applicationContext) { EngineRuntime.get(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val messagePersistenceQueue = remember(vault) { PerStoryPersistenceQueue() }

    val initialStoryRead = remember(vault) { runCatching { vault.readStories() } }
    var stories by remember { mutableStateOf(initialStoryRead.getOrDefault(emptyList())) }
    var storyListReadError by remember {
        mutableStateOf(initialStoryRead.exceptionOrNull()?.let { error ->
            error.message ?: "No se pudo descifrar la lista de historias."
        })
    }
    val messageCounts = remember { mutableStateMapOf<String, Int>() }
    var models by remember { mutableStateOf(repository.list()) }
    var title by remember { mutableStateOf("") }
    var premise by remember { mutableStateOf("") }
    var storyline by remember { mutableStateOf("") }
    var narratorStyleProfile by remember { mutableStateOf(NarratorStyleProfile.BALANCED.key) }
    var narratorStyleMenuExpanded by remember { mutableStateOf(false) }
    var narratorTone by remember { mutableStateOf(NarratorTone.NEUTRAL.key) }
    var narratorToneMenuExpanded by remember { mutableStateOf(false) }
    var narratorIntensityLevel by remember { mutableIntStateOf(NarratorIntensity.BALANCED.level) }
    var narratorPresenceMode by remember { mutableStateOf(NarratorPresenceMode.INVISIBLE.key) }
    var narratorPresencePersona by remember { mutableStateOf(NarratorPresencePersona.NEUTRAL.key) }
    var narratorFourthWall by remember { mutableStateOf(NarratorFourthWall.NEVER.key) }
    var narratorCharacterName by remember { mutableStateOf("") }
    var narratorCharacterDescription by remember { mutableStateOf("") }
    var narratorPresenceMenuExpanded by remember { mutableStateOf(false) }
    var narratorPresencePersonaMenuExpanded by remember { mutableStateOf(false) }
    var narratorFourthWallMenuExpanded by remember { mutableStateOf(false) }
    var protagonistName by remember { mutableStateOf("") }
    var protagonistDescription by remember { mutableStateOf("") }
    var protagonistBackground by remember { mutableStateOf("") }
    var orchestratorModel by remember { mutableStateOf("") }
    var narratorModel by remember { mutableStateOf("") }
    var orchestratorLoaded by remember { mutableStateOf(false) }
    var narratorLoaded by remember { mutableStateOf(false) }
    var activeStory by remember { mutableStateOf<Story?>(null) }
    var openingStoryId by remember { mutableStateOf<String?>(null) }
    var storyToDelete by remember { mutableStateOf<Story?>(null) }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var hasOlderMessages by remember { mutableStateOf(false) }
    var undoMessages by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var undoStoryMemory by remember { mutableStateOf<StoryMemory?>(null) }
    var segmentedMemory by remember { mutableStateOf(SegmentedStoryMemory()) }
    var undoSegmentedMemory by remember { mutableStateOf<SegmentedStoryMemory?>(null) }
    var undoNarrativeMemory by remember { mutableStateOf<NarrativeMemory?>(null) }
    var suppressAutoOpening by remember { mutableStateOf(false) }
    var storyMemory by remember { mutableStateOf(StoryMemory()) }
    var narrativeMemory by remember { mutableStateOf(NarrativeMemory()) }
    var personalityMemory by remember { mutableStateOf(CharacterPersonalityMemory()) }
    var undoPersonalityMemory by remember { mutableStateOf<CharacterPersonalityMemory?>(null) }
    var testPrompt by remember { mutableStateOf("Escribe el comienzo de una historia de fantasía oscura en dos párrafos.") }
    var generatedText by remember { mutableStateOf("") }
    var streamingText by remember { mutableStateOf("") }
    var streamingStatus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingRole by remember { mutableStateOf<EngineRole?>(null) }
    var orchestratorActive by remember { mutableStateOf(false) }
    var recoveryInFlightStoryId by remember { mutableStateOf("") }
    var recoveryRunToken by remember { mutableStateOf(0L) }
    var historyMutationInProgress by remember { mutableStateOf(false) }
    val turnGate = remember { TurnSequenceGate() }
    var downloadingModel by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf(0f) }
    var notice by remember { mutableStateOf("Preparando los modelos integrados. Las conversaciones se guardan cifradas en este dispositivo.") }
    var diagnosticReport by remember { mutableStateOf("") }
    var diagnosticPromptSnapshot by remember { mutableStateOf("") }
    var activityLog by remember { mutableStateOf(emptyList<ActivityLogEntry>()) }

    fun recordActivity(storyId: String, event: String, details: String = "") {
        val entry = ActivityLogEntry(event = event, details = details.take(2500))
        processIoScope.launch {
            try {
                val updated = vault.appendActivityEvent(storyId, entry)
                withContext(Dispatchers.Main.immediate) {
                    if (activeStory?.id == storyId) activityLog = updated
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                withContext(Dispatchers.Main.immediate) {
                    if (activeStory?.id == storyId) {
                        notice = "No se pudo guardar el evento de actividad. ${error.message ?: "Comprueba el almacenamiento disponible."}"
                    }
                }
            }
        }
    }

    fun disconnectEngine(role: EngineRole) {
        if (busy || (role == EngineRole.ORCHESTRATOR && orchestratorActive)) return
        scope.launch {
            runCatching { engine.unloadModel(role) }
                .onSuccess {
                    if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = false else narratorLoaded = false
                    val label = if (role == EngineRole.ORCHESTRATOR) "Orquestador" else "Narrador"
                    activeStory?.let { recordActivity(it.id, "$label desconectado", "Modelo liberado de memoria. Los registros de la historia se conservan.") }
                    notice = "$label desconectado. Los registros e historias se conservan."
                }
                .onFailure { error -> notice = error.message ?: "No se pudo desconectar el motor." }
        }
    }

    fun retryStoryListRead() {
        runCatching { vault.readStories() }
            .onSuccess { loaded ->
                stories = loaded
                storyListReadError = null
                notice = "Lista de historias leída correctamente."
            }
            .onFailure { error ->
                storyListReadError = error.message ?: "No se pudo descifrar la lista de historias."
            }
    }

    fun copyArchiveDiagnostic(story: Story) {
        scope.launch {
            val report = runCatching {
                withContext(Dispatchers.IO) {
                    vault.inspectMessageArchiveForDiagnostics(story.id).toSafeReport(story.id)
                }
            }
            report.onSuccess { content ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico de archivo de mensajes", content))
                Toast.makeText(context, "Diagnóstico del historial copiado. No incluye mensajes ni modifica la bóveda.", Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                notice = error.message ?: "No se pudo inspeccionar el archivo de mensajes."
            }
        }
    }

    fun copySchema2RecoveryCheck(story: Story) {
        scope.launch {
            val report = runCatching {
                withContext(Dispatchers.IO) {
                    when (val result = vault.readSchema2MessageArchiveForRecovery(story.id)) {
                        is ReadOnlySchema2MessageArchiveReader.ReadResult.Available -> {
                            val messages = result.messages
                            val fileChunks = result.chunkSources.count {
                                it == ReadOnlySchema2MessageArchiveReader.ChunkSource.PRIVATE_FILE
                            }
                            val preferenceChunks = result.chunkSources.count {
                                it == ReadOnlySchema2MessageArchiveReader.ChunkSource.SHARED_PREFERENCES
                            }
                            val identicalChunks = result.chunkSources.count {
                                it == ReadOnlySchema2MessageArchiveReader.ChunkSource.BOTH_IDENTICAL
                            }
                            val unclassified = messages.count { it.privateReaders == null }
                            val public = messages.count { it.privateReaders?.isEmpty() == true }
                            val privateScoped = messages.count { !it.privateReaders.isNullOrEmpty() }
                            buildString {
                                appendLine("HYBRID AI · Comprobación de recuperación schema 2 (solo lectura)")
                                appendLine("ID de historia (prefijo): ${story.id.take(8)}")
                                appendLine("Resultado: ARCHIVO COMPLETO VALIDADO")
                                appendLine("Mensajes validados: ${messages.size}")
                                appendLine("Bloques validados: ${result.chunkSources.size}")
                                appendLine("Bloques en archivos privados: $fileChunks")
                                appendLine("Bloques en SharedPreferences: $preferenceChunks")
                                appendLine("Bloques duplicados idénticos: $identicalChunks")
                                appendLine("Mensajes públicos explícitos: $public")
                                appendLine("Mensajes privados con audiencia: $privateScoped")
                                appendLine("Mensajes con ámbito legado/no clasificado: $unclassified")
                                appendLine("No incluye texto, nombres de audiencia ni identificadores de bloque.")
                                append("No modifica la bóveda ni migra el archivo.")
                            }
                        }
                        is ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable -> {
                            val reason = when (result.reason) {
                                ReadOnlySchema2MessageArchiveReader.Reason.UNSUPPORTED_SCHEMA -> "Esquema no compatible"
                                ReadOnlySchema2MessageArchiveReader.Reason.INVALID_MANIFEST -> "Manifiesto ilegible o inválido"
                                ReadOnlySchema2MessageArchiveReader.Reason.PENDING_FILE_TRANSACTION -> "Hay una transacción de archivo pendiente"
                                ReadOnlySchema2MessageArchiveReader.Reason.FILE_DIRECTORY_UNREADABLE -> "Directorio de bloques inaccesible"
                                ReadOnlySchema2MessageArchiveReader.Reason.INVALID_FILE_ENTRY -> "Entrada de bloque inválida"
                                ReadOnlySchema2MessageArchiveReader.Reason.CONFLICTING_DUPLICATE_CHUNK -> "Copias de un bloque en conflicto"
                                ReadOnlySchema2MessageArchiveReader.Reason.MISSING_CHUNK -> "Falta al menos un bloque referenciado"
                                ReadOnlySchema2MessageArchiveReader.Reason.PREFERENCE_VALUE_UNREADABLE -> "Valor de bloque ilegible en preferencias"
                                ReadOnlySchema2MessageArchiveReader.Reason.CHUNK_DECRYPTION_FAILED -> "No se pudo descifrar un bloque"
                                ReadOnlySchema2MessageArchiveReader.Reason.INVALID_CHUNK_JSON -> "Contenido estructural de bloque inválido"
                                ReadOnlySchema2MessageArchiveReader.Reason.INVALID_MESSAGE -> "Registro de mensaje inválido"
                                ReadOnlySchema2MessageArchiveReader.Reason.ARCHIVE_INTEGRITY_FAILURE -> "Falló la validación de integridad del archivo"
                                ReadOnlySchema2MessageArchiveReader.Reason.MANIFEST_MISSING -> "No existe manifiesto"
                                ReadOnlySchema2MessageArchiveReader.Reason.MANIFEST_VALUE_UNREADABLE -> "Valor de manifiesto ilegible"
                                ReadOnlySchema2MessageArchiveReader.Reason.KEY_UNAVAILABLE -> "Clave de cifrado existente no disponible"
                                ReadOnlySchema2MessageArchiveReader.Reason.STORY_DELETED -> "La historia está eliminada"
                                ReadOnlySchema2MessageArchiveReader.Reason.STORY_STATE_UNREADABLE -> "No se pudo verificar el estado de la historia"
                            }
                            buildString {
                                appendLine("HYBRID AI · Comprobación de recuperación schema 2 (solo lectura)")
                                appendLine("ID de historia (prefijo): ${story.id.take(8)}")
                                appendLine("Resultado: NO VALIDADO")
                                appendLine("Motivo: $reason")
                                append("No se han devuelto mensajes ni modificado la bóveda.")
                            }
                        }
                    }
                }
            }
            report.onSuccess { content ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Comprobación de recuperación schema 2", content))
                Toast.makeText(
                    context,
                    "Comprobación schema 2 copiada. No incluye mensajes ni modifica la bóveda.",
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { error ->
                notice = error.message ?: "No se pudo comprobar el archivo histórico."
            }
        }
    }

    fun copyHomeReport(story: Story) {
        when (val result = vault.readDiagnosticReport(story.id)) {
            DiagnosticReportRead.Missing -> {
                Toast.makeText(context, "Esta historia todavía no tiene un informe diagnóstico.", Toast.LENGTH_SHORT).show()
                return
            }
            is DiagnosticReportRead.Available -> {
                if (result.report.isBlank()) {
                    Toast.makeText(context, "Esta historia todavía no tiene un informe diagnóstico.", Toast.LENGTH_SHORT).show()
                    return
                }
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Informe técnico · ${story.title}", result.report))
                Toast.makeText(context, "Informe diagnóstico copiado.", Toast.LENGTH_SHORT).show()
            }
            DiagnosticReportRead.Unreadable -> {
                Toast.makeText(context, "El informe diagnóstico no se puede descifrar. Se conserva sin modificar.", Toast.LENGTH_LONG).show()
                return
            }
        }
    }

    LaunchedEffect(stories) {
        val countsBeforeLoad = messageCounts.toMap()
        val countResults = withContext(Dispatchers.IO) {
            stories.map { story ->
                story.id to runCatching { vault.readMessageCount(story.id) }
            }
        }
        // Preserve counts changed by persist() or deletion while I/O was running.
        // A corrupt legacy manifest must not crash the story list or masquerade as zero.
        countResults.forEach { (storyId, result) ->
            result.onSuccess { count ->
                if (messageCounts[storyId] == countsBeforeLoad[storyId]) {
                    messageCounts[storyId] = count
                }
            }.onFailure { error ->
                notice = error.message ?: "No se pudo leer el contador de mensajes de una historia. Sus datos se conservan."
            }
        }
    }

    LaunchedEffect(Unit) {
        models = withContext(Dispatchers.IO) { repository.list() }
        narratorModel = models.firstOrNull { it.fileName.contains("4B", ignoreCase = true) }?.fileName.orEmpty()
        orchestratorModel = models.firstOrNull { it.fileName == "Qwen3-1.7B-Q4_K_M.gguf" }
            ?.fileName
            ?: models.firstOrNull { it.fileName == "Qwen_Qwen3-1.7B-Q4_0.gguf" }?.fileName.orEmpty()
        narratorLoaded = engine.isModelLoaded(EngineRole.NARRATOR)
        orchestratorLoaded = engine.isModelLoaded(EngineRole.ORCHESTRATOR)
        notice = if (models.isEmpty()) "Aún no hay modelos instalados. Descarga el Narrador para empezar."
            else "Modelos detectados en el almacenamiento privado de la aplicación."
    }

    fun downloadModel(fileName: String, url: String) {
        if (downloadingModel.isNotBlank()) return
        scope.launch {
            downloadingModel = fileName
            downloadProgress = 0f
            notice = "Descargando $fileName…"
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.downloadModel(fileName, url) { progress ->
                        scope.launch(Dispatchers.Main) { downloadProgress = progress }
                    }
                }
            }.onSuccess { info ->
                models = repository.list()
                if (fileName.contains("4B", ignoreCase = true)) narratorModel = fileName
                if (fileName.contains("1.7B", ignoreCase = true)) orchestratorModel = fileName
                notice = "$fileName descargado, validado e instalado. SHA-256: ${info.sha256.take(16)}…"
            }.onFailure { error ->
                notice = error.message ?: "No se pudo descargar $fileName."
            }
            downloadingModel = ""
        }
    }

    /**
     * Resume one bounded Orchestrator batch after a story is reopened or its model
     * is loaded. The persisted cursor and history, not the old Activity coroutine,
     * determine what still needs to be archived.
     */
    fun resumePendingMemoryRecovery(story: Story) {
        // A recovery is valid only for the story currently visible in the chat.
        if (activeStory?.id != story.id) return
        if (!OrchestratorRecoveryEligibility.shouldResume(
                pending = true,
                orchestratorLoaded = orchestratorLoaded,
                narratorBusy = busy,
                orchestratorBusy = orchestratorActive,
                historyMutationInProgress = historyMutationInProgress,
                alreadyRecovering = recoveryInFlightStoryId == story.id
            )
        ) return

        recoveryInFlightStoryId = story.id
        val recoveryTurnId = turnGate.beginTurn()
        recoveryRunToken = recoveryTurnId
        generationScope.launch {
            var ownsOrchestratorSlot = false
            var continueRecoveryAfterRun = false
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    vault.readOrchestratorRecoverySnapshot(story.id)
                }
                if (!mayStartOrchestratorWork(
                        turnIsCurrent = turnGate.isCurrent(recoveryTurnId),
                        storyIsActive = activeStory?.id == story.id,
                        narratorBusy = busy,
                        historyMutationInProgress = historyMutationInProgress,
                        orchestratorBusy = orchestratorActive
                    )
                ) return@launch

                val recoveryMessages = projectOrchestratorRecoveryMessages(snapshot.messages, story)
                if (!OrchestratorRecoveryPlanner.hasPendingRecovery(
                        recoveryMessages, snapshot.recoveryCursor, snapshot.pendingFlag
                    )
                ) return@launch

                val plan = OrchestratorRecoveryPlanner.plan(
                    messages = recoveryMessages,
                    lastProcessedSequence = snapshot.recoveryCursor,
                    maxBatchSize = 2,
                    maxBatchChars = 1600,
                    recentContextSize = 6
                )
                val ticket = withContext(Dispatchers.IO) {
                    vault.beginMemoryUpdate(story.id)
                }
                if (plan.pendingMessages.isEmpty()) {
                    withContext(Dispatchers.IO) { vault.completeMemoryUpdate(ticket) }
                    if (activeStory?.id == story.id) {
                        notice = "La memoria de esta historia está sincronizada."
                    }
                    return@launch
                }

                if (!turnGate.isCurrent(recoveryTurnId)) return@launch

                val knowledge = withContext(Dispatchers.IO) {
                    vault.readStoryKnowledgeSnapshot(story)
                }
                if (!turnGate.isCurrent(recoveryTurnId)) return@launch
                val previousMemory = knowledge.storyMemory
                val previousArchive = knowledge.segmentedMemory
                val previousNarrative = knowledge.narrativeMemory
                val previousPersonality = knowledge.personalityMemory

                val pendingSequences = plan.pendingMessages.map { it.sequence }.toSet()
                val pendingHistory = plan.pendingMessages.joinToString("\n") { message ->
                    message.toOrchestratorTranscript()
                }
                val recentHistory = plan.recentContext
                    .filterNot { it.sequence in pendingSequences }
                    .joinToString("\n") { message ->
                        message.toOrchestratorTranscript()
                    }.takeLast(600)
                val sceneText = (pendingHistory + "\n" + recentHistory).takeLast(5000)
                val catalogAwareSceneText = StoryCharacterCatalog.includeCanonicalNamesForMentionedAliases(story, sceneText)
                val relevantBlocks = previousArchive.selectForScene(
                    catalogAwareSceneText,
                    (
                        listOf(story.characterName) +
                            previousMemory.characters.map { it.substringBefore(":").trim() } +
                            story.characters.flatMap { listOf(it.name) + it.aliases }
                        ).filter { it.isNotBlank() }.distinct(),
                    maxChars = 500
                )
                val instructions = OrchestratorPromptInstructions.toPromptText()
                val orchestratorContextWindow = engine.contextWindow(EngineRole.ORCHESTRATOR)
                val orchestratorOutputReserve = engine.maxGenerationTokens(EngineRole.ORCHESTRATOR)
                val orchestratorPromptLimit = (
                    orchestratorContextWindow - orchestratorOutputReserve - NarratorPromptBudgeter.CONTEXT_SAFETY_MARGIN
                ).coerceAtLeast(1)
                val orchestratorBudget = withContext(Dispatchers.IO) {
                    OrchestratorPromptBudgeter.fitToTokenBudget(
                        instructions = instructions,
                        pendingEvents = pendingHistory,
                        optionalSections = listOf(
                            OrchestratorPromptBudgeter.OptionalSection("PREMISA", story.premise, 200),
                            OrchestratorPromptBudgeter.OptionalSection("TRASFONDO INICIAL", story.characterBackground, 200),
                            OrchestratorPromptBudgeter.OptionalSection("ESTADO PREVIO", if (plan.pendingMessages.firstOrNull()?.privateReaders?.isNotEmpty() == true) "" else previousMemory.toPromptText(), 450),
                            OrchestratorPromptBudgeter.OptionalSection("BLOQUES RELEVANTES", relevantBlocks, 450),
                            OrchestratorPromptBudgeter.OptionalSection("CONTEXTO RECIENTE", recentHistory.ifBlank { "Ninguno." }, 300),
                            OrchestratorPromptBudgeter.OptionalSection("STORYLINE (guía flexible)", story.storyline, 350)
                        ),
                        maxPromptTokens = orchestratorPromptLimit,
                        countTokens = { prompt -> engine.countPromptTokens(prompt, EngineRole.ORCHESTRATOR) }
                    )
                }
                if (!orchestratorBudget.fits) {
                    throw PromptBudgetExceededException(
                        promptTokens = orchestratorBudget.promptTokens,
                        maximumPromptTokens = orchestratorPromptLimit,
                        contextTokens = orchestratorContextWindow,
                        reservedOutputTokens = orchestratorOutputReserve
                    )
                }
                val memoryPrompt = orchestratorBudget.prompt

                if (!mayStartOrchestratorWork(
                        turnIsCurrent = turnGate.isCurrent(recoveryTurnId),
                        storyIsActive = activeStory?.id == story.id,
                        narratorBusy = busy,
                        historyMutationInProgress = historyMutationInProgress,
                        orchestratorBusy = orchestratorActive
                    )
                ) return@launch

                orchestratorActive = true
                ownsOrchestratorSlot = true
                recordActivity(
                    story.id,
                    "Orquestador reanudado",
                    "Recuperando memoria pendiente. Prompt=${orchestratorBudget.initialPromptTokens}→${orchestratorBudget.promptTokens}/${orchestratorPromptLimit} tokens; opcional retirado=${orchestratorBudget.removedOptionalCharacters} caracteres."
                )
                if (activeStory?.id == story.id) {
                    notice = "Recuperando la continuidad pendiente de esta historia…"
                }
                val result = withContext(Dispatchers.Default) {
                    engine.generateWithMetrics(
                        memoryPrompt,
                        EngineRole.ORCHESTRATOR,
                        shouldContinue = { turnGate.isCurrent(recoveryTurnId) }
                    )
                }
                if (!turnGate.isCurrent(recoveryTurnId)) return@launch

                val updatedMemory = StoryMemory.fromOrchestratorJson(result.text, plan.pendingMessages)
                if (updatedMemory == null) {
                    recordActivity(story.id, "Recuperación pendiente", "La respuesta del Orquestador no superó la validación JSON; el cursor no avanzó.")
                    if (activeStory?.id == story.id) {
                        notice = "La recuperación sigue pendiente. No se ha descartado ningún mensaje."
                    }
                    return@launch
                }

                val mergedMemory = OrchestratorMemoryMerger.merge(previousMemory, updatedMemory)
                val mergedArchive = SegmentedStoryMemory.mergeOrchestratorJson(result.text, previousArchive, plan.pendingMessages)
                    .mergeLegacy(mergedMemory, story)
                val mergedPersonality = previousPersonality.mergeProposalsFromOrchestrator(
                    result.text, previousNarrative
                )
                val committed = withContext(Dispatchers.IO) {
                    vault.commitMemoryUpdate(
                        ticket = ticket,
                        storyMemory = mergedMemory,
                        segmentedMemory = mergedArchive,
                        personalityMemory = mergedPersonality.takeIf { it != previousPersonality },
                        shouldCommit = { turnGate.isCurrent(recoveryTurnId) },
                        recoveryCursor = plan.nextCursor,
                        pendingAfterCommit = plan.hasMorePending
                    )
                }
                when (committed) {
                    MemoryUpdateWriteResult.COMMITTED -> {
                        continueRecoveryAfterRun = shouldContinueAfterMemoryCommit(committed, plan.hasMorePending)
                        if (activeStory?.id == story.id) {
                            storyMemory = mergedMemory
                            segmentedMemory = mergedArchive
                            personalityMemory = mergedPersonality
                        }
                        recordActivity(
                            story.id,
                            "Recuperación del Orquestador completada",
                            "Cursor ${snapshot.recoveryCursor} → ${plan.nextCursor}; quedan pendientes: ${plan.hasMorePending}. ${result.diagnostics}"
                        )
                        if (activeStory?.id == story.id) {
                            notice = if (plan.hasMorePending) {
                                "Memoria recuperada parcialmente. Quedan mensajes pendientes para el siguiente ciclo."
                            } else {
                                "Memoria de la historia recuperada y guardada correctamente."
                            }
                        }
                    }
                    MemoryUpdateWriteResult.PENDING_RETRY -> {
                        // Keep the session view useful, but never report this as durable or drain another batch.
                        if (activeStory?.id == story.id) {
                            storyMemory = mergedMemory
                            segmentedMemory = mergedArchive
                            personalityMemory = mergedPersonality
                            notice = "La memoria se ha actualizado en esta sesión, pero el guardado en disco no se ha confirmado. No se ha avanzado el cursor y la recuperación sigue pendiente."
                        }
                        recordActivity(
                            story.id,
                            "Recuperación del Orquestador pendiente de persistencia",
                            "El commit no se confirmó. El cursor permanece en ${snapshot.recoveryCursor}; no se programa otra inferencia. ${result.diagnostics}"
                        )
                    }
                    MemoryUpdateWriteResult.STALE -> {
                        if (activeStory?.id == story.id) {
                            notice = "La recuperación se ha dejado pendiente porque apareció una actualización más reciente."
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: BackgroundWorkDeferredException) {
                recordActivity(story.id, "Recuperación aplazada por política térmica", error.diagnostics)
                if (activeStory?.id == story.id) notice = "La recuperación queda pendiente por la política preventiva de carga térmica."
            } catch (error: ThermalProtectionException) {
                recordActivity(story.id, "Recuperación interrumpida por temperatura", error.diagnostics)
                if (activeStory?.id == story.id) notice = "La recuperación queda pendiente por protección térmica."
            } catch (error: GenerationCancelledException) {
                recordActivity(story.id, "Recuperación cancelada", error.diagnostics)
                if (activeStory?.id == story.id) notice = "La recuperación se ha pausado. No se ha avanzado el cursor."
            } catch (error: GenerationLimitException) {
                recordActivity(story.id, "Recuperación limitada", error.diagnostics)
                if (activeStory?.id == story.id) notice = "La recuperación sigue pendiente; se alcanzó el límite de generación."
            } catch (error: PromptBudgetExceededException) {
                recordActivity(
                    story.id,
                    "Recuperación pendiente por presupuesto de contexto",
                    "Tokens=${error.promptTokens}; máximo=${error.maximumPromptTokens}; contexto=${error.contextTokens}; reserva salida=${error.reservedOutputTokens}"
                )
                if (activeStory?.id == story.id) notice = "La recuperación sigue pendiente: el lote obligatorio no cabe en el contexto seguro. No se ha avanzado el cursor."
            } catch (error: EngineGenerationException) {
                recordActivity(story.id, "Error al recuperar memoria", error.diagnostics)
                if (activeStory?.id == story.id) notice = "No se pudo completar la recuperación. Los mensajes siguen pendientes."
            } catch (error: Exception) {
                recordActivity(story.id, "Error al recuperar memoria", error.message.orEmpty())
                if (activeStory?.id == story.id) notice = error.message ?: "No se pudo recuperar la memoria pendiente."
            } finally {
                // A recovery that never acquired the engine slot must not clear a newer run.
                if (ownsOrchestratorSlot) orchestratorActive = false
                // Only the recovery invocation that still owns this token may release its marker.
                if (mayReleaseRecoveryRun(recoveryRunToken, recoveryTurnId)) {
                    recoveryInFlightStoryId = ""
                    recoveryRunToken = 0L
                }
            }
            // Drain durable backlog in small, spaced batches only while this story remains open.
            if (continueRecoveryAfterRun) {
                generationScope.launch {
                    delay(5_000)
                    if (activeStory?.id == story.id && !busy && !historyMutationInProgress && !orchestratorActive) {
                        resumePendingMemoryRecovery(story)
                    }
                }
            }
        }
    }

    fun load(role: EngineRole, fileName: String) {
        if (fileName.isBlank() || busy || loadingRole != null) return
        // Reserve the shared engine slot synchronously, before launching the job.
        // This prevents double taps from racing two native model loads.
        busy = true
        loadingRole = role
        generationScope.launch {
            var loadedSuccessfully = false
            try {
                val label = if (role == EngineRole.ORCHESTRATOR) "orquestador" else "narrador"
                notice = "Cargando $label…"
                val result = engine.loadModel(role, fileName)
                result.fold(
                    onSuccess = {
                        loadedSuccessfully = true
                        if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = true else narratorLoaded = true
                        activeStory?.let { story ->
                            val activityLabel = if (role == EngineRole.ORCHESTRATOR) "Orquestador" else "Narrador"
                            recordActivity(story.id, "$activityLabel conectado", engine.modelInfo(role))
                        }
                        notice = "Modelo cargado correctamente en memoria. ${engine.modelInfo(role)}"
                    },
                    onFailure = { error ->
                        if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = false else narratorLoaded = false
                        notice = error.message ?: "No se pudo cargar el modelo."
                    }
                )
            } catch (cancelled: CancellationException) {
                notice = "La carga del modelo se ha cancelado."
                throw cancelled
            } catch (error: Exception) {
                if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = false else narratorLoaded = false
                notice = error.message ?: "Error inesperado al cargar el modelo."
            } finally {
                // A failed JNI call or coroutine cancellation must never leave
                // both model buttons permanently disabled.
                loadingRole = null
                busy = false
            }
            if (role == EngineRole.ORCHESTRATOR && loadedSuccessfully) {
                activeStory?.let { resumePendingMemoryRecovery(it) }
            }
        }
    }

    DisposableEffect(context, activeStory?.id, orchestratorLoaded) {
        val storyAtRegistration = activeStory
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            powerManager != null &&
            storyAtRegistration != null &&
            orchestratorLoaded
        ) {
            var previousThermalStatus = runCatching { powerManager.currentThermalStatus }.getOrDefault(-1)
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                val shouldResume = shouldResumeDeferredBackgroundWork(previousThermalStatus, status)
                previousThermalStatus = status
                if (shouldResume) {
                    activeStory?.takeIf { it.id == storyAtRegistration.id }?.let { story ->
                        if (orchestratorLoaded) resumePendingMemoryRecovery(story)
                    }
                }
            }
            powerManager.addThermalStatusListener(context.mainExecutor, listener)
            onDispose { powerManager.removeThermalStatusListener(listener) }
        } else {
            onDispose { }
        }
    }

    suspend fun persist(
        updated: List<ChatMessage>,
        story: Story? = activeStory,
        invalidateMemoryUpdate: Boolean = false
    ): List<ChatMessage> {
        val saved = story?.let {
            val (persisted, page) = messagePersistenceQueue.execute(it.id) {
                val fullHistory = vault.writeArchivedMessages(
                    storyId = it.id,
                    messages = updated,
                    invalidateMemoryUpdate = invalidateMemoryUpdate
                )
                fullHistory to vault.readLatestMessagePage(it.id)
            }
            messageCounts[it.id] = page.totalCount
            messages = page.messages
            hasOlderMessages = page.hasOlder
            persisted
        } ?: updated.also {
            messages = it.takeLast(MessageArchiveLayout.DEFAULT_PAGE_SIZE)
            hasOlderMessages = it.size > messages.size
        }
        return saved
    }

    suspend fun persistPartialOrReport(
        updated: List<ChatMessage>,
        story: Story,
        operationLabel: String
    ): Boolean {
        return try {
            persist(updated, story)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            recordActivity(story.id, "Error al guardar respuesta parcial", "$operationLabel: ${error.message.orEmpty()}")
            streamingText = ""
            streamingStatus = ""
            notice = "La generación se interrumpió, pero no se pudo confirmar el guardado del texto parcial. El historial anterior se conserva. Comprueba el espacio disponible y vuelve a intentarlo."
            false
        }
    }

    suspend fun persistDurably(updated: List<ChatMessage>, story: Story): List<ChatMessage> =
        persist(updated, story)

    fun deleteMessage(messageId: String, includeFollowing: Boolean) {
        val story = activeStory ?: return
        if (historyMutationInProgress || busy || orchestratorActive) {
            notice = "Espera a que termine la generación antes de modificar el historial."
            return
        }
        val previousStoryMemory = storyMemory
        val previousSegmentedMemory = segmentedMemory
        val previousNarrativeMemory = narrativeMemory
        val previousPersonalityMemory = personalityMemory
        historyMutationInProgress = true
        notice = "Reconstruyendo memoria y guardando el historial de forma segura…"
        scope.launch {
            try {
                val previousMessages = withContext(Dispatchers.IO) { vault.readMessages(story.id) }
                val index = previousMessages.indexOfFirst { it.id == messageId }
                if (index < 0) {
                    notice = "El mensaje ya no está disponible en el historial."
                    return@launch
                }
                val (updated, rebuilt) = withContext(Dispatchers.Default) {
                    // Keep list filtering and all memory reconstruction off the UI thread.
                    val updated = when {
                        includeFollowing -> previousMessages.take(index)
                        previousMessages[index].role == "user" &&
                            NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(previousMessages[index].text) ->
                            NarratorHistoryPrivacyFilter.removeRepliesForDeletedUserMessage(
                                messages = previousMessages,
                                deletedMessageIndex = index,
                                story = story
                            )
                        else -> previousMessages.filterIndexed { messageIndex, _ -> messageIndex != index }
                    }
                    val resetStory = StoryMemory(protagonistBackground = story.characterBackground.take(1200))
                    val resetSegmented = SegmentedStoryMemory().mergeLegacy(resetStory, story)
                    var resetNarrative = NarrativeMemory()
                    updated.forEachIndexed { messageIndex, message ->
                        if (message.role == "user") {
                            val context = updated.subList((messageIndex - 8).coerceAtLeast(0), messageIndex).joinToString("\n") { it.text }
                            resetNarrative = resetNarrative.learnFromPlayerText(message.text, context)
                        }
                    }
                    var resetPersonality = CharacterPersonalityMemory()
                    updated.filter { it.role == "user" }.forEach { playerMessage ->
                        resetPersonality = resetPersonality.applyParentheticalText(playerMessage.text, resetNarrative)
                    }
                    updated to HistoryMemorySnapshot(resetStory, resetSegmented, resetNarrative, resetPersonality)
                }
                val (mutation, latestPage) = messagePersistenceQueue.execute(story.id) {
                    val result = vault.commitHistoryMutation(
                        storyId = story.id,
                        messages = updated,
                        storyMemory = rebuilt.story,
                        segmentedMemory = rebuilt.segmented,
                        narrativeMemory = rebuilt.narrative,
                        personalityMemory = rebuilt.personality
                    )
                    check(result.persisted) {
                        "No se pudo confirmar el cambio del historial en disco; se conserva el estado anterior."
                    }
                    result to vault.readLatestMessagePage(story.id)
                }
                val saved = mutation.messages
                val savedSegmentedMemory = rebuilt.segmented.retainWorldEventsBackedBy(saved)
                suppressAutoOpening = true
                storyMemory = rebuilt.story
                segmentedMemory = savedSegmentedMemory
                narrativeMemory = rebuilt.narrative
                personalityMemory = rebuilt.personality
                messages = latestPage.messages
                hasOlderMessages = latestPage.hasOlder
                messageCounts[story.id] = latestPage.totalCount
                undoMessages = previousMessages
                undoStoryMemory = previousStoryMemory
                undoSegmentedMemory = previousSegmentedMemory
                undoNarrativeMemory = previousNarrativeMemory
                undoPersonalityMemory = previousPersonalityMemory
                notice = if (includeFollowing) {
                    "Mensaje y mensajes posteriores eliminados. La memoria narrativa se ha reconstruido."
                } else {
                    "Mensaje eliminado. La memoria narrativa se ha reconstruido."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notice = error.message ?: "No se pudo modificar el historial. No se han aplicado los cambios en pantalla."
            } finally {
                historyMutationInProgress = false
            }
        }
    }

    fun undoDelete() {
        val story = activeStory ?: return
        if (historyMutationInProgress || busy || orchestratorActive) return
        val previousMessages = undoMessages ?: return
        val restored = HistoryMemorySnapshot(
            undoStoryMemory ?: storyMemory,
            undoSegmentedMemory ?: segmentedMemory,
            undoNarrativeMemory ?: narrativeMemory,
            undoPersonalityMemory ?: personalityMemory
        )
        historyMutationInProgress = true
        notice = "Restaurando historial y memorias…"
        scope.launch {
            try {
                val (mutation, latestPage) = messagePersistenceQueue.execute(story.id) {
                    val result = vault.commitHistoryMutation(
                        storyId = story.id,
                        messages = previousMessages,
                        storyMemory = restored.story,
                        segmentedMemory = restored.segmented,
                        narrativeMemory = restored.narrative,
                        personalityMemory = restored.personality
                    )
                    check(result.persisted) {
                        "No se pudo confirmar el cambio del historial en disco; se conserva el estado anterior."
                    }
                    result to vault.readLatestMessagePage(story.id)
                }
                val saved = mutation.messages
                val restoredSegmentedMemory = restored.segmented.retainWorldEventsBackedBy(saved)
                storyMemory = restored.story
                segmentedMemory = restoredSegmentedMemory
                narrativeMemory = restored.narrative
                personalityMemory = restored.personality
                messages = latestPage.messages
                hasOlderMessages = latestPage.hasOlder
                messageCounts[story.id] = latestPage.totalCount
                undoMessages = null
                undoStoryMemory = null
                undoSegmentedMemory = null
                undoNarrativeMemory = null
                undoPersonalityMemory = null
                notice = "Último borrado deshecho."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notice = error.message ?: "No se pudo deshacer el borrado. El estado anterior se conserva."
            } finally {
                historyMutationInProgress = false
            }
        }
    }

    fun generateReply(
        story: Story,
        sourceMessages: List<ChatMessage>,
        promptText: String,
        addUserMessage: Boolean,
        isOpening: Boolean = false,
        isContinuation: Boolean = false
    ) {
        // Never send a native cancellation while the Narrator is active.
        // Invalidate the previous turn before cancelling background inference,
        // so the Orchestrator cannot commit stale memory during the handoff.
        if (historyMutationInProgress) {
            notice = "Espera a que termine la actualización del historial."
            return
        }
        if (busy) {
            notice = "El Narrador todavía está escribiendo."
            return
        }
        val thisTurnId = turnGate.beginTurn()
        if (shouldCancelBackgroundForPlayerTurn(busy, orchestratorActive)) {
            engine.cancelGeneration()
        }
        // A new turn makes the previous deletion snapshot obsolete; undo must never erase newer writing.
        undoMessages = null
        undoStoryMemory = null
        undoSegmentedMemory = null
        undoNarrativeMemory = null
        undoPersonalityMemory = null
        var updated = sourceMessages
        // Reserve the turn synchronously, then perform every blocking persistence
        // operation on the per-story queue before the Narrator can start.
        busy = true
        generationScope.launch {
            diagnosticReport = ""
            diagnosticPromptSnapshot = ""
            streamingText = ""
            streamingStatus = "Guardando conversación…"
            var narratorPhase = false
            var continueRecoveryAfterTurn = false
            var turnPrivateReaders: List<String>? = emptyList()
            try {
                // The UI holds only the latest page. Every new turn reconstructs its
                // canonical full history from the encrypted archive before mutation.
                val fullHistory = withContext(Dispatchers.IO) { vault.readMessages(story.id) }
                updated = if (addUserMessage) fullHistory + ChatMessage(role = "user", text = promptText) else fullHistory
                // Persist even when the local Narrator has not been loaded yet.
                // A failed commit aborts this turn and never reports a false save.
                persist(updated, story)
                if (addUserMessage && promptText.isNotBlank()) {
                    val updatedNarrative = narrativeMemory.learnFromPlayerText(
                        promptText,
                        fullHistory.takeLast(8).joinToString("\n") { it.text }
                    )
                    val updatedPersonality = personalityMemory.applyParentheticalText(promptText, updatedNarrative)
                    messagePersistenceQueue.execute(story.id) {
                        vault.writeNarrativeMemory(story.id, updatedNarrative)
                        vault.writePersonalityMemory(story.id, updatedPersonality)
                    }
                    narrativeMemory = updatedNarrative
                    personalityMemory = updatedPersonality
                }
                if (!narratorLoaded) {
                    notice = "Mensaje guardado. Carga el Narrador integrado para recibir respuestas. El Orquestador puede cargarse después."
                    return@launch
                }
                recordActivity(story.id, "Narrador iniciado", if (isOpening) "Apertura de historia" else if (isContinuation) "Continuación" else "Nueva intervención")
                val continuityTrigger = shouldUpdateContinuity(promptText, storyMemory)
                val backgroundClueTrigger = !isOpening && !isContinuation &&
                    Regex("""(?iu)\b(recuerdo|recordé|recordaba|pasado|antes|infancia|niñez|familia|madre|padre|hermana|hermano|nací|crecí|vivía|trabajaba|origen|cuando era|de pequeño|de pequeña)\b""")
                        .containsMatchIn(promptText)
                val pendingMemoryUpdate = withContext(Dispatchers.IO) { vault.readMemoryUpdatePending(story.id) }
                val playerTurnCount = updated.count { it.role == "user" }
                val scheduledMemoryReviewDue = !isOpening && !isContinuation && promptText.isNotBlank() &&
                    NarrativeDiscoveryPhase.shouldReviewMemory(playerTurnCount)
                if (scheduledMemoryReviewDue && !orchestratorLoaded) {
                    // Preserve early discovery events for a later Orchestrator connection.
                    processIoScope.launch {
                        try {
                            messagePersistenceQueue.execute(story.id) {
                                vault.beginMemoryUpdate(story.id)
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            if (activeStory?.id == story.id) {
                                notice = error.message ?: "No se pudo programar la actualización de memoria."
                            }
                        }
                    }
                }
                val shouldRunOrchestrator = shouldRunOrchestratorForTurn(
                    orchestratorLoaded = orchestratorLoaded,
                    isOpening = isOpening,
                    isContinuation = isContinuation,
                    pendingMemoryUpdate = pendingMemoryUpdate,
                    continuityTrigger = continuityTrigger,
                    backgroundClueTrigger = backgroundClueTrigger,
                    scheduledMemoryReviewDue = scheduledMemoryReviewDue
                )
                val orchestratorSkipReason = when {
                    !orchestratorLoaded -> "modelo no cargado"
                    isOpening -> "apertura inicial"
                    isContinuation && !pendingMemoryUpdate -> "continuación manual sin recuperación pendiente"
                    !pendingMemoryUpdate && (isContinuation || (!continuityTrigger && !backgroundClueTrigger && !scheduledMemoryReviewDue)) -> "el turno no requiere actualizar la continuidad"
                    else -> ""
                }
                notice = if (shouldRunOrchestrator) "El Orquestador está revisando un cambio importante…" else "El Narrador está preparando la escena…"
                streamingStatus = "Iniciando motor nativo…"
                val recentMessages = updated.takeLast(10)
                val duplicateRecentMessages = recentMessages
                    .groupBy { "${it.role}:${it.text.trim().replace(Regex("""\s+"""), " ")}" }
                    .values.sumOf { (it.size - 1).coerceAtLeast(0) }
                // Send the current player action once, separately from prior history.
                // Regeneration replays the existing last player message. Remove it
                // from history and append it once as the current action, just like a new turn.
                val replayExistingUserTurn = isExistingPlayerTurnReplay(
                    addUserMessage = addUserMessage,
                    isOpening = isOpening,
                    isContinuation = isContinuation,
                    promptText = promptText
                )
                val historyBeforeCurrentTurn = if ((addUserMessage || replayExistingUserTurn) && updated.isNotEmpty()) {
                    updated.dropLast(1)
                } else {
                    updated
                }
                val latestPlayerAction = if (addUserMessage || replayExistingUserTurn) {
                    Regex("""\([^()]*\)""").replace(promptText, " ")
                        .replace(Regex("""\s+"""), " ").trim().let { excerptPlayerActionForPrompt(it) }
                } else {
                    ""
                }
                val rawCurrentTurnInput = if (addUserMessage || replayExistingUserTurn) promptText else ""
                val directlyAddressedNpcNames = NarratorTurnControlContextBuilder.directlyAddressedCharacterNames(
                    characters = story.characters,
                    currentAction = rawCurrentTurnInput.ifBlank { latestPlayerAction }
                )
                // Preserve user-supplied protagonist background as confirmed canon even when the Orchestrator is not loaded.
                if (story.characterBackground.isNotBlank() && storyMemory.protagonistBackground.isBlank()) {
                    storyMemory = storyMemory.copy(protagonistBackground = story.characterBackground.take(1200))
                    vault.writeStoryMemory(story.id, storyMemory)
                }
                val memoryBeforeTurn = storyMemory
                val memoryArchiveForTurn = segmentedMemory.mergeLegacy(memoryBeforeTurn, story)
                if (memoryArchiveForTurn != segmentedMemory) {
                    segmentedMemory = memoryArchiveForTurn
                    withContext(Dispatchers.IO) {
                        vault.writeSegmentedStoryMemory(story.id, memoryArchiveForTurn)
                    }
                }
                val sceneControlInput = rawCurrentTurnInput.ifBlank {
                    if (isContinuation) updated.lastOrNull { it.role == "user" }?.text.orEmpty() else ""
                }
                // A manual Continue on a private scene remains inside that same recipient
                // scope, but only if the recipient is still present in the canonical scene.
                val historyReaderNames = if (isContinuation) {
                    NarratorTurnControlContextBuilder.privateInteractionTargetNames(
                        characters = story.characters,
                        history = updated,
                        currentAction = latestPlayerAction,
                        rawCurrentInput = sceneControlInput,
                        worldEventBlocks = memoryArchiveForTurn.blocks
                    ).ifEmpty { directlyAddressedNpcNames }
                } else {
                    directlyAddressedNpcNames
                }
                // Filter private dialogue once, before both history injection and follow-up
                // anchoring. This prevents a second context path from bypassing the filter.
                val privacyFilteredHistory = if (isOpening) emptyList() else NarratorHistoryPrivacyFilter.filter(
                    messages = historyBeforeCurrentTurn,
                    story = story,
                    currentDirectlyAddressedCharacterNames = historyReaderNames
                )
                val removedPrivateHistoryMessages = historyBeforeCurrentTurn.size - privacyFilteredHistory.size
                val promptHistoryMessages = privacyFilteredHistory.takeLast(NarratorHistoryContextBuilder.DEFAULT_MAX_MESSAGES)

                // Follow-up references use the same privacy-filtered projection as the
                // ordinary history. Never let a quoted antecedent bypass access control.
                val previousTurnNpcReplies =
                    NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                        messages = privacyFilteredHistory,
                        currentPlayerAction = latestPlayerAction,
                        story = story
                    )
                val sceneLookupAction = promptText.ifBlank {
                    if (isContinuation) updated.lastOrNull { it.role == "user" }?.text.orEmpty() else ""
                }
                val sceneLookupText = SceneMemoryContextBuilder.build(sceneLookupAction)
                val priorityCharacterNames = CharacterCatalogContextBuilder.mentionedCanonicalNames(
                    story,
                    if (addUserMessage || replayExistingUserTurn) promptText else latestPlayerAction
                )
                val sceneCharacterNames = NarratorTurnControlContextBuilder.sceneCharacterNames(
                    characters = story.characters,
                    history = updated,
                    currentAction = latestPlayerAction,
                    rawCurrentInput = sceneControlInput,
                )
                val privateInteractionTargets = NarratorTurnControlContextBuilder.privateInteractionTargetNames(
                    characters = story.characters,
                    history = updated,
                    currentAction = latestPlayerAction,
                    rawCurrentInput = sceneControlInput,
                    worldEventBlocks = memoryArchiveForTurn.blocks
                )
                // Persist the exact audience boundary with the player turn. Manual
                // continuation reuses the stored boundary when available.
                val storedPlayerScope = updated.lastOrNull { it.role == "user" }?.privateReaders
                val unresolvedPrivateIntent =
                    NarratorTurnControlContextBuilder.hasExplicitPrivateIntent(sceneControlInput) &&
                        privateInteractionTargets.isEmpty()
                val privateScopeForTurn: List<String>? = if (addUserMessage || replayExistingUserTurn) {
                    if (unresolvedPrivateIntent) null else privateInteractionTargets
                } else {
                    storedPlayerScope ?: if (unresolvedPrivateIntent) null else privateInteractionTargets
                }
                turnPrivateReaders = privateScopeForTurn
                if ((addUserMessage || replayExistingUserTurn) && updated.lastOrNull()?.role == "user") {
                    updated = updated.dropLast(1) + updated.last().copy(privateReaders = privateScopeForTurn)
                    updated = persist(updated, story)
                }
                // A whisper gets only the recipient's private knowledge and identity.
                // Other scene participants remain present but are not given access to
                // the private target's conversation context.
                val knowledgeReaderNames = if (privateInteractionTargets.isNotEmpty()) {
                    (listOf(story.characterName) + privateInteractionTargets).distinct()
                } else {
                    (listOf(story.characterName) + sceneCharacterNames).distinct()
                }
                val privateKnowledgeReaderNames = if (privateInteractionTargets.isNotEmpty()) {
                    privateInteractionTargets
                } else {
                    directlyAddressedNpcNames.filter { it in sceneCharacterNames }
                }
                val activeIdentityNames = if (privateInteractionTargets.isNotEmpty()) {
                    privateInteractionTargets
                } else {
                    CharacterIdentityContextBuilder.prioritizeDirectRecipients(
                        sceneCharacterNames,
                        directlyAddressedNpcNames
                    )
                }
                // Only player-established or currently addressed characters may influence
                // catalog selection; prior Narrator dialogue is not presence evidence.
                val characterSceneText = CharacterCatalogContextBuilder.sceneTextForCharacterSelection(
                    currentPlayerAction = if (privateInteractionTargets.isNotEmpty()) {
                        privateInteractionTargets.joinToString(" ")
                    } else {
                        promptText
                    },
                    previousSpeakerNames = if (privateInteractionTargets.isNotEmpty()) {
                        privateInteractionTargets
                    } else {
                        sceneCharacterNames
                    }
                )
                val narratorKnowledge = NarratorKnowledgeContextBuilder.build(
                    story,
                    memoryBeforeTurn,
                    memoryArchiveForTurn,
                    sceneLookupText,
                    maxChars = NarratorKnowledgeContextBuilder.DEFAULT_MAX_CHARS,
                    // Scene presence does not grant access to another NPC's secrets.
                    // Only the directly addressed, present interlocutors authorize private memory.
                    priorityCharacterNames = knowledgeReaderNames,
                    characterProfileNames = emptyList(),
                    privateKnowledgeReaderNames = privateKnowledgeReaderNames
                )
                val selectedMemoryBlocks = narratorKnowledge.selectedMemoryBlocks
                val playerInstructions = extractParentheticalInstructions(promptText)
                val narratorInstructions = playerInstructions.filterNot(::isPersonalityOnlyDirection)
                // The Narrator gets first access to the device. Canonical memory
                // maintenance is deferred until after its answer is visible.
                val continuity = narratorKnowledge.continuity
                val hasCanonicalContinuity = narratorKnowledge.hasCanonicalContinuity
                narratorPhase = true
                notice = "El Narrador está escribiendo la respuesta…"
                streamingText = ""
                streamingStatus = "Iniciando generación del Narrador…"
                val narratorSystemPrompt = buildString {
                    append(NarratorCoreRules.toPromptText()).append("\n\n")
                    NarratorStyleProfile.promptFor(story.narratorStyleProfile).takeIf { it.isNotBlank() }?.let {
                        append(it).append("\n\n")
                    }
                    NarratorDeliveryProfile.promptFor(story.narratorTone, story.narratorIntensity).takeIf { it.isNotBlank() }?.let {
                        append(it).append("\n\n")
                    }
                    NarratorPresenceProfile.promptFor(
                        story.narratorPresenceMode, story.narratorPresencePersona, story.narratorFourthWall,
                        story.narratorCharacterName, story.narratorCharacterDescription
                    ).takeIf { it.isNotBlank() }?.let { append(it).append("\n\n") }
                    append(
                        narrativeSegmentFormatInstruction(
                            allowPlayerAside = story.narratorPresenceMode != NarratorPresenceMode.INVISIBLE.key &&
                                story.narratorFourthWall in setOf(NarratorFourthWall.PLAYER.key, NarratorFourthWall.BOTH.key),
                            allowReaderAside = story.narratorPresenceMode != NarratorPresenceMode.INVISIBLE.key &&
                                story.narratorFourthWall in setOf(NarratorFourthWall.READER.key, NarratorFourthWall.BOTH.key),
                            allowNarratorCharacter = story.narratorPresenceMode == NarratorPresenceMode.CHARACTER.key
                        )
                    ).append("\n\n")
                    append(
                        "Escribe la escena actual en español natural. Longitud habitual: 30-100 palabras, sin mínimo obligatorio; amplía solo si la escena lo necesita. " +
                        "El historial es memoria, no texto para repetir. Desarrolla gradualmente el trasfondo mediante pistas coherentes y conserva la incertidumbre cuando falten pruebas. " +
                        "El último mensaje puede incluir CONTEXTO DE REFERENCIA y ACCIÓN DEL JUGADOR: el contexto no es diálogo ni una acción nueva. " +
                        "No reveles razonamientos internos. Las marcas de segmentos son estructura interna: emítelas exactamente y la app las ocultará al presentar el texto. Los comentarios metanarrativos solo se permiten si la configuración de esta historia los habilita.\n\n"
                    )
                    append("TÍTULO: ${story.title.take(100)}\n")
                    if (story.premise.isNotBlank()) append("PREMISA: ${story.premise.take(450)}\n")
                    if (story.characterName.isNotBlank()) append("PROTAGONISTA: ${story.characterName}\n")
                    if (story.characterDescription.isNotBlank()) append("DESCRIPCIÓN: ${story.characterDescription.take(450)}\n")
                    if (story.characterBackground.isNotBlank()) append("TRASFONDO: ${story.characterBackground.take(500)}\n")
                    append(StorylinePromptBuilder.toPromptText(story.storyline))
                }
                // Old Narrator turns may contain a repeated loop. Keep the newest occurrence
                // of each assistant sentence so stale repetitions do not reinforce themselves.
                // User messages are preserved verbatim (apart from meta-only parentheticals).
                val seenAssistantSentences = mutableSetOf<String>()
                var removedRepeatedAssistantSentences = 0
                val sanitizedHistory = if (isOpening) emptyList() else promptHistoryMessages.asReversed().mapNotNull { message ->
                    val content = if (message.role == "user") {
                        removePersonalityOnlyParentheticalInstructions(message.text)
                    } else {
                        val sentences = message.text.split(Regex("""(?<=[.!?])\s+"""))
                        val retained = sentences.asReversed().filter { sentence ->
                            val normalized = sentence.lowercase()
                                .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
                            val deduplicationKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
                                segmentKind = message.segmentKind,
                                speakerId = message.speakerId,
                                speakerName = message.speakerName,
                                normalizedSentence = normalized,
                                sentenceText = sentence,
                                characters = story.characters
                            )
                            if (normalized.length < 24 || seenAssistantSentences.add(deduplicationKey)) {
                                true
                            } else {
                                removedRepeatedAssistantSentences++
                                false
                            }
                        }.asReversed()
                        message.toNarratorContextText(retained.joinToString(" ").trim())
                    }
                    val promptContent = if (
                        message.role == "assistant" &&
                        message.segmentKind == ChatSegmentKind.NARRATION.key &&
                        message.speakerName.isBlank()
                    ) {
                        NarratorHistorySanitizer.normalizeLegacySpeakerAttributionForPrompt(content, story)
                    } else {
                        content
                    }
                    if (promptContent.isBlank()) null else (message.role to promptContent)
                }.asReversed().let(NarratorHistorySanitizer::removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns)
                // Bound the actual role-separated history, not just its diagnostic preview.
                // Prioritize the newest sanitized turns and trim only the oldest retained excerpt.
                val chatHistory = NarratorHistoryContextBuilder.select(sanitizedHistory)
                val baseTurnDirective = when {
                    isOpening -> NarrativeDiscoveryPhase.openingDirective(story.premise.isNotBlank())
                    isContinuation -> "CONTINUACIÓN: retoma el punto exacto donde quedó la escena, sin recapitular."
                    NarrativeDiscoveryPhase.isActive(playerTurnCount) -> NarrativeDiscoveryPhase.discoveryDirective(playerTurnCount)
                    latestPlayerAction.isBlank() -> "CONTINUIDAD: avanza desde el último acontecimiento, sin resumir lo anterior."
                    else -> ""
                }
                // A deterministic, local projection of player-authored intent and explicit
                // character entrances/exits. It adds no model call and never trusts NPC narration
                // as the source of canonical presence.
                val turnControlContext = NarratorTurnControlContextBuilder.build(
                    characters = story.characters,
                    history = updated,
                    currentAction = latestPlayerAction,
                    rawCurrentInput = rawCurrentTurnInput,
                    isContinuation = isContinuation,
                    privateInteractionRecipients = privateInteractionTargets,
                    worldEventBlocks = memoryArchiveForTurn.blocks
                )
                val followUpContext = NarratorFollowUpContextBuilder.build(
                    currentPlayerAction = latestPlayerAction,
                    previousTurnNpcReplies = previousTurnNpcReplies,
                    characters = story.characters,
                    activeCharacterNames = activeIdentityNames,
                    directlyAddressedCharacterNames = directlyAddressedNpcNames
                )
                val turnDirective = listOf(baseTurnDirective, turnControlContext, followUpContext)
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                val characterCatalogContext = if (activeIdentityNames.isNotEmpty()) {
                    CharacterCatalogContextBuilder.build(
                        story = story,
                        sceneText = characterSceneText,
                        maxChars = 2200,
                        priorityNames = activeIdentityNames
                    )
                } else {
                    ""
                }
                val characterIdentityContext = CharacterIdentityContextBuilder.build(
                    characters = story.characters,
                    archive = memoryArchiveForTurn,
                    personality = personalityMemory,
                    identities = narrativeMemory,
                    activeCharacterNames = activeIdentityNames,
                    maxChars = 1800,
                    privateIdentityReaderNames = privateKnowledgeReaderNames
                )
                val combinedIdentityContext = listOf(
                    characterIdentityContext.takeIf { it.isNotBlank() },
                    characterCatalogContext.takeIf { it.isNotBlank() && characterIdentityContext.isBlank() }
                ).filterNotNull().joinToString("\n\n")
                val promptParts = NarratorPromptParts(
                    continuity = if (hasCanonicalContinuity) continuity else "",
                    selectedMemoryBlocks = selectedMemoryBlocks,
                    identities = combinedIdentityContext,
                    // Personality directives and approved evolution are already projected per NPC in characterIdentityContext.
                    personality = "",
                    playerInstructions = narratorInstructions,
                    turnDirective = turnDirective,
                    playerAction = latestPlayerAction
                )
                val narratorContextWindow = engine.contextWindow(EngineRole.NARRATOR)
                val narratorOutputReserve = engine.maxGenerationTokens(EngineRole.NARRATOR)
                val maximumPromptTokens = minOf(
                    NarratorPromptBudgeter.PREFERRED_MAX_PROMPT_TOKENS,
                    narratorContextWindow - narratorOutputReserve - NarratorPromptBudgeter.CONTEXT_SAFETY_MARGIN
                ).coerceAtLeast(1)
                val promptBudgetResult = withContext(Dispatchers.IO) {
                    NarratorPromptBudgeter.fit(
                        systemPrompt = narratorSystemPrompt,
                        history = chatHistory,
                        parts = promptParts,
                        maxPromptTokens = maximumPromptTokens
                    ) { systemPrompt, messages ->
                        engine.countPromptTokens(
                            encodeStructuredChatPrompt(systemPrompt, messages),
                            EngineRole.NARRATOR
                        )
                    }
                }
                if (!promptBudgetResult.fits) {
                    throw PromptBudgetExceededException(
                        promptTokens = promptBudgetResult.promptTokens,
                        maximumPromptTokens = maximumPromptTokens,
                        contextTokens = narratorContextWindow,
                        reservedOutputTokens = narratorOutputReserve
                    )
                }
                val turnMessage = promptBudgetResult.parts.buildMessage()
                val chatMessages = promptBudgetResult.history.toMutableList()
                chatMessages += "user" to turnMessage
                val structuredHistoryChars = promptBudgetResult.history.sumOf { it.second.length }
                // Human-readable form is retained only for aggregate diagnostics.
                // The native layer receives actual system/user/assistant messages.
                val narratorPrompt = buildString {
                    append("SYSTEM: ").append(narratorSystemPrompt).append("\n")
                    chatMessages.forEach { (role, content) ->
                        append(role.uppercase()).append(": ").append(content).append("\n")
                    }
                }
                diagnosticPromptSnapshot = buildString {
                    append("PROMPT ENVIADO (representación legible de los mensajes estructurados)\n")
                    append(narratorPrompt)
                    append("\n\nCONSULTA DE RECUPERACIÓN DE MEMORIA (no se envía literalmente al modelo)\n")
                    append(sceneLookupText)
                    append("\n\nSELECCIÓN DE CONTEXTO (metadatos no enviados literalmente)\n")
                    append("Entrada original: ").append(rawCurrentTurnInput).append("\n")
                    append("Personajes mencionados: ").append(priorityCharacterNames.joinToString().ifBlank { "ninguno" }).append("\n")
                    append("Personajes presentes: ").append(sceneCharacterNames.joinToString().ifBlank { "ninguno" }).append("\n")
                    append("Lectores autorizados para memoria: ").append(knowledgeReaderNames.joinToString().ifBlank { "ninguno" }).append("\n")
                    append("Identidades activas: ").append(activeIdentityNames.joinToString().ifBlank { "ninguna" }).append("\n")
                    append("Destinatarios privados: ").append(privateInteractionTargets.joinToString().ifBlank { "ninguno" })
                }
                val structuredNarratorPayload = encodeStructuredChatPrompt(narratorSystemPrompt, chatMessages)
                val narratorResult = withContext(Dispatchers.Default) {
                    engine.generateWithMetrics(
                        structuredNarratorPayload,
                        EngineRole.NARRATOR,
                        onProgress = { stage, snapshot ->
                            scope.launch(Dispatchers.Main) {
                                streamingStatus = stage
                                streamingText = snapshot
                                    .replace(Regex("""(?is)<think>.*?(?:</think>|$)"""), "")
                                    .replace(Regex("""(?i)</?think>"""), "")
                            }
                        }
                    )
                }
                recordActivity(story.id, "Narrador completado", narratorResult.diagnostics)
                val rawAnswer = narratorResult.text
                // Never expose internal reasoning tags, including empty or unfinished blocks.
                val answer = rawAnswer
                    .replace(Regex("""(?is)<think>.*?(?:</think>|$)"""), "")
                    .replace(Regex("""(?i)</?think>"""), "")
                    .trim()
                val answerParts = splitNarrativeSegments(answer, story)
                val plainAnswer = answerParts.joinToString("\n") { it.text }
                val canonicalAnswer = canonicalNarrativeText(answerParts)
                val narratorRevealsBackstory = !isOpening && orchestratorLoaded &&
                    Regex("""(?iu)\b(recuerdo|recordó|recordaba|infancia|niñez|de pequeño|de pequeña|años atrás|cuando era niño|cuando era niña|su madre|su padre|su familia|antes de llegar|en el pasado)\b""")
                        .containsMatchIn(canonicalAnswer)
                streamingText = ""
                streamingStatus = ""
                check(plainAnswer.isNotBlank()) { "El modelo no ha devuelto texto narrativo válido. Comprueba el GGUF y vuelve a intentarlo." }
                // Attribute overlap only to content that was actually sent to the model.
                // The former ESCENA_RECIENTE value was a separate, unsanitized preview,
                // not the final role-separated history after budgeting.
                val promptSections = NarratorPromptAudit.sourceSections(
                    systemPrompt = narratorSystemPrompt,
                    budget = promptBudgetResult
                )
                val sectionOutputOverlap = promptSections.mapValues { (_, section) ->
                    countSharedNgrams(section, plainAnswer, 8)
                }.filterValues { it > 0 }
                val sectionOverlap = mutableListOf<String>()
                val sourceEntries = promptSections.entries.toList()
                for (leftIndex in sourceEntries.indices) {
                    for (rightIndex in leftIndex + 1 until sourceEntries.size) {
                        val left = sourceEntries[leftIndex]
                        val right = sourceEntries[rightIndex]
                        val shared = countSharedNgrams(left.value, right.value, 8)
                        if (shared > 0) sectionOverlap += "${left.key}/${right.key}=$shared"
                    }
                }
                val previousNarration = updated.filter { it.role == "assistant" }.joinToString("\n") { it.text }
                val historicalNgramOverlap = countSharedNgrams(previousNarration, plainAnswer, 8)
                val historicalSentenceRepeats = countSharedSentences(previousNarration, plainAnswer)
                val narrativeNoveltyPercent = calculateNgramNoveltyPercent(plainAnswer, previousNarration, 8)
                val promptAudit = buildString {
                    append("AUDITORÍA DEL TURNO\n")
                    append("Prompt Narrador: ${narratorPrompt.length} caracteres; saltos reales=${narratorPrompt.count { it == '\n' }}; marcadores \n literales=${countLiteralNewlineMarkers(narratorPrompt)}.\n")
                    append("Historial: ${updated.size} mensajes totales; candidatos previos=${promptHistoryMessages.size}; ${if (latestPlayerAction.isNotBlank()) "última intervención separada" else "sin intervención nueva"}; duplicados exactos entre los últimos diez=${duplicateRecentMessages}.\n")
                    append("Formato Narrador: chat estructurado con 1 mensaje system y ${chatMessages.size} mensajes user/assistant; historial incluido=${structuredHistoryChars} caracteres; roles preservados.\n")
                    append("Presupuesto exacto: prompt inicial=${promptBudgetResult.initialPromptTokens} tokens; final=${promptBudgetResult.promptTokens}/${maximumPromptTokens}; contexto=${narratorContextWindow}; reserva de salida=${narratorOutputReserve}; mensajes antiguos retirados=${promptBudgetResult.removedHistoryMessages}; caracteres históricos retirados=${promptBudgetResult.removedHistoryCharacters}; secciones compactadas=${promptBudgetResult.trimmedSections.joinToString().ifBlank { "ninguna" }}.\n")
                    append("Limpieza de contexto: frases repetidas del historial assistant eliminadas=${removedRepeatedAssistantSentences}; mensajes históricos conservados=${promptBudgetResult.history.size}/${NarratorHistoryContextBuilder.DEFAULT_MAX_MESSAGES}; presupuesto de historial=${NarratorHistoryContextBuilder.DEFAULT_MAX_CHARS} caracteres.\n")
                    append("Trasfondo dinámico: ${if (story.characterBackground.isBlank()) "sin trasfondo inicial" else "trasfondo inicial aportado"}; hechos acumulados=${storyMemory.protagonistBackground.length} caracteres; incógnitas=${storyMemory.protagonistBackgroundUnknowns.size}; hipótesis=${storyMemory.protagonistBackgroundHypotheses.size}; activación por pista=${backgroundClueTrigger}.\n")
                    append("Memoria segmentada: bloques almacenados=${memoryArchiveForTurn.blocks.size}; caracteres recuperados=${selectedMemoryBlocks.length}; caracteres finalmente inyectados=${promptBudgetResult.parts.selectedMemoryBlocks.length}; selección semántica local, presupuesto inicial=${NarratorKnowledgeContextBuilder.DEFAULT_MAX_CHARS} caracteres.\n")
                    append("Identidad NPC: menciones exactas=${priorityCharacterNames.joinToString().ifBlank { "ninguna" }}; destinatarios directos=${Regex("INTERLOCUTORES DIRECTOS: ([^\\r\n.]+)").find(turnControlContext)?.groupValues?.get(1).orEmpty().ifBlank { "ninguno" }}; presentes=${sceneCharacterNames.joinToString().ifBlank { "ninguno" }}; identidades inyectadas=${activeIdentityNames.joinToString().ifBlank { "ninguna" }} (${promptBudgetResult.parts.identities.length} caracteres); modo privado=${privateInteractionTargets.joinToString().ifBlank { "no" }}; catálogo de reserva=${characterCatalogContext.length} caracteres.\n")
                    append("Fuentes reales del prompt (caracteres): ${promptSections.entries.joinToString { "${it.key}:${it.value.length}" }}.\n")
                    val promptSourceCharacterCount = promptSections.values.sumOf { it.length }
                    val promptStructureCharacterCount = (narratorPrompt.length - promptSourceCharacterCount).coerceAtLeast(0)
                    append("Desglose de caracteres: fuentes=")
                        .append(promptSourceCharacterCount)
                        .append("; estructura y etiquetas=")
                        .append(promptStructureCharacterCount)
                        .append("; total=")
                        .append(narratorPrompt.length)
                        .append(".\n")
                    append("Privacidad del historial: mensajes privados de NPC excluidos de esta proyección=$removedPrivateHistoryMessages.\n")
                    append("Consulta de recuperación: ${sceneLookupText.length} caracteres; acción de jugador usada=${sceneLookupAction.length}; diálogo NPC tipado del turno previo=${previousTurnNpcReplies.sumOf { it.second.length }} caracteres. Este antecedente solo se usa para resolver preguntas de seguimiento y no para seleccionar memoria.\n")
                    append("Solapamiento respuesta/prompt (8 palabras, grupos únicos): total=${countSharedNgrams(narratorPrompt, plainAnswer, 8)}; por fuente real=${sectionOutputOverlap.entries.joinToString { "${it.key}:${it.value}" }.ifBlank { "ninguno" }}.\n")
                    append("Solapamiento entre fuentes reales (8 palabras): ${sectionOverlap.joinToString().ifBlank { "ninguno detectado" }}.\n")
                    append("Repeticiones internas (6-10 palabras; posiciones por índice de palabra, desde 1): ${findRepeatedNgramPositions(plainAnswer)}.\n")
                    append("Reutilización frente a narraciones anteriores (8-gramas compartidos): $historicalNgramOverlap; frases completas coincidentes: $historicalSentenceRepeats.\n")
                    append("Novedad léxica aproximada frente a narraciones anteriores (8-gramas nuevos): $narrativeNoveltyPercent%.")
                }
                val narratorMetrics = narratorResult.diagnostics
                val narratorModelInfo = engine.modelInfo(EngineRole.NARRATOR)
                // Write the durable recovery marker before the completed answer enters
                // history. A process death can therefore never leave a saved turn
                // invisible to the Orchestrator merely because its coroutine had not started.
                val memoryTicketForTurn = if (shouldRunOrchestrator || narratorRevealsBackstory) {
                    withContext(Dispatchers.IO) { vault.beginMemoryUpdate(story.id) }
                } else null
                val persistedHistory = persistDurably(
                    updated + answerParts.map { part ->
                        ChatMessage(
                            role = "assistant",
                            text = part.text,
                            segmentKind = part.kind,
                            speakerName = part.speakerName,
                            speakerId = part.speakerId,
                            privateReaders = turnPrivateReaders
                        )
                    },
                    story
                )
                // Unlock the composer as soon as the Narrator's answer is durable.
                // The Orchestrator is background maintenance, never part of turn latency.
                busy = false
                val responseNotice = if (answerParts.size > 1) {
                    "Respuesta organizada en ${answerParts.size} intervenciones."
                } else {
                    "Respuesta guardada en la historia."
                }

                var memoryUpdateNotice = ""
                var orchestratorDiagnostics = ""
                if (shouldRunOrchestrator || narratorRevealsBackstory) {
                    // Persist the generation before background work. Older attempts can no
                    // longer clear or reopen the state owned by a newer update.
                    val memoryTicket = checkNotNull(memoryTicketForTurn) {
                        "Falta el ticket persistente de recuperación del Orquestador."
                    }
                    // Give the player a short head start. If another turn arrives,
                    // its entry point cancels this work and leaves the memory pending.
                    delay(1200)
                    if (!turnGate.isCurrent(thisTurnId)) {
                        memoryUpdateNotice = " · memoria pendiente: prioridad a la nueva intervención"
                    } else {
                    val orchestratorModelBeforeRun = engine.modelInfo(EngineRole.ORCHESTRATOR)
                    orchestratorDiagnostics = " · Orquestador INICIADO [$orchestratorModelBeforeRun]"
                    notice = "Respuesta guardada. Actualizando continuidad…"
                    streamingStatus = "El Orquestador está archivando los cambios importantes…"
                    try {
                        val recoveryPlan = withContext(Dispatchers.IO) {
                            val cursor = vault.readOrchestratorRecoveryCursor(story.id)
                            OrchestratorRecoveryPlanner.plan(
                                messages = projectOrchestratorRecoveryMessages(persistedHistory, story),
                                lastProcessedSequence = cursor,
                                maxBatchSize = 2,
                                maxBatchChars = 1600,
                                recentContextSize = 6
                            )
                        }
                        if (!mayStartOrchestratorWork(
                                turnIsCurrent = turnGate.isCurrent(thisTurnId),
                                storyIsActive = activeStory?.id == story.id,
                                narratorBusy = busy,
                                historyMutationInProgress = historyMutationInProgress,
                                orchestratorBusy = orchestratorActive
                            )
                        ) return@launch

                        // Bound recovery by both message count and text size. Messages are never split;
                        // the cursor advances only through complete events in the accepted batch.
                        // Supplementary context is clipped separately and never advances the cursor.
                        val pendingSequences = recoveryPlan.pendingMessages.map { it.sequence }.toSet()
                        val pendingHistory = recoveryPlan.pendingMessages.joinToString("\n") { message ->
                            val excerpt = if (message.role == "user") {
                                removePersonalityOnlyParentheticalInstructions(message.text)
                            } else {
                                message.text
                            }
                            message.toOrchestratorTranscript(excerpt)
                        }
                        val recentHistory = recoveryPlan.recentContext
                            .filterNot { it.sequence in pendingSequences }
                            .joinToString("\n") { message ->
                                val excerpt = if (message.role == "user") {
                                    removePersonalityOnlyParentheticalInstructions(message.text)
                                } else {
                                    message.text
                                }
                                message.toOrchestratorTranscript(excerpt)
                            }.takeLast(600)
                        val catalogAwareSceneText = StoryCharacterCatalog.includeCanonicalNamesForMentionedAliases(story, sceneLookupText)
                        val orchestratorBlocks = memoryArchiveForTurn.selectForScene(
                            catalogAwareSceneText,
                            (
                                memoryBeforeTurn.characters.map { it.substringBefore(":").trim() } +
                                    story.characters.flatMap { listOf(it.name) + it.aliases }
                                ).filter { it.isNotBlank() }.distinct(),
                            maxChars = 600
                        )
                        val memoryInstructions = OrchestratorPromptInstructions.toPromptText()
                        val orchestratorContextWindow = engine.contextWindow(EngineRole.ORCHESTRATOR)
                        val orchestratorOutputReserve = engine.maxGenerationTokens(EngineRole.ORCHESTRATOR)
                        val orchestratorPromptLimit = (
                            orchestratorContextWindow - orchestratorOutputReserve - NarratorPromptBudgeter.CONTEXT_SAFETY_MARGIN
                        ).coerceAtLeast(1)
                        val orchestratorBudget = withContext(Dispatchers.IO) {
                            OrchestratorPromptBudgeter.fitToTokenBudget(
                                instructions = memoryInstructions,
                                pendingEvents = pendingHistory,
                                optionalSections = listOf(
                                    OrchestratorPromptBudgeter.OptionalSection(
                                        "INSTRUCCIONES DEL JUGADOR",
                                        playerInstructions.joinToString("\n").ifBlank { "Ninguna." },
                                        350
                                    ),
                                    OrchestratorPromptBudgeter.OptionalSection("PREMISA", story.premise, 200),
                                    OrchestratorPromptBudgeter.OptionalSection("TRASFONDO INICIAL", story.characterBackground, 200),
                                    OrchestratorPromptBudgeter.OptionalSection("ESTADO PREVIO", if (recoveryPlan.pendingMessages.firstOrNull()?.privateReaders?.isNotEmpty() == true) "" else memoryBeforeTurn.toPromptText(), 450),
                                    OrchestratorPromptBudgeter.OptionalSection("BLOQUES RELEVANTES", orchestratorBlocks.toString(), 450),
                                    OrchestratorPromptBudgeter.OptionalSection("CONTEXTO RECIENTE", recentHistory.ifBlank { "Ninguno." }, 300),
                                    OrchestratorPromptBudgeter.OptionalSection("STORYLINE (guía flexible)", story.storyline, 350)
                                ),
                                maxPromptTokens = orchestratorPromptLimit,
                                countTokens = { prompt -> engine.countPromptTokens(prompt, EngineRole.ORCHESTRATOR) }
                            )
                        }
                        if (!orchestratorBudget.fits) {
                            throw PromptBudgetExceededException(
                                promptTokens = orchestratorBudget.promptTokens,
                                maximumPromptTokens = orchestratorPromptLimit,
                                contextTokens = orchestratorContextWindow,
                                reservedOutputTokens = orchestratorOutputReserve
                            )
                        }
                        val memoryPrompt = orchestratorBudget.prompt
                        orchestratorDiagnostics = " · Orquestador INICIADO [$orchestratorModelBeforeRun] · prompt ${orchestratorBudget.initialPromptTokens}→${orchestratorBudget.promptTokens}/${orchestratorPromptLimit} tokens; contexto opcional retirado=${orchestratorBudget.removedOptionalCharacters} caracteres"
                        if (!mayStartOrchestratorWork(
                                turnIsCurrent = turnGate.isCurrent(thisTurnId),
                                storyIsActive = activeStory?.id == story.id,
                                narratorBusy = busy,
                                historyMutationInProgress = historyMutationInProgress,
                                orchestratorBusy = orchestratorActive
                            )
                        ) return@launch

                        orchestratorActive = true
                        recordActivity(story.id, "Orquestador iniciado", "Procesando continuidad pendiente")
                        val orchestratorResult = withContext(Dispatchers.Default) {
                            engine.generateWithMetrics(
                                memoryPrompt,
                                EngineRole.ORCHESTRATOR,
                                shouldContinue = { turnGate.isCurrent(thisTurnId) }
                            )
                        }
                        orchestratorActive = false
                        if (!turnGate.isCurrent(thisTurnId)) {
                            memoryUpdateNotice = " · memoria pendiente: se priorizó una nueva intervención"
                        } else {
                        val rawMemory = orchestratorResult.text
                        val orchestratorMetrics = orchestratorResult.diagnostics
                        val orchestratorModelInfo = engine.modelInfo(EngineRole.ORCHESTRATOR)
                        orchestratorDiagnostics = " · Orquestador COMPLETADO [$orchestratorModelInfo] · $orchestratorMetrics"
                        recordActivity(story.id, "Orquestador completado", orchestratorMetrics)
                        val updatedMemory = StoryMemory.fromOrchestratorJson(rawMemory, recoveryPlan.pendingMessages)
                        // Never persist partial personality proposals from malformed or truncated output.
                        // Canonical continuity and personality evolution must share one accepted response.
                        val personalityWithProposals = if (updatedMemory != null) {
                            personalityMemory.mergeProposalsFromOrchestrator(rawMemory, narrativeMemory)
                        } else {
                            personalityMemory
                        }
                        if (updatedMemory != null) {
                            val savedMemory = OrchestratorMemoryMerger.merge(memoryBeforeTurn, updatedMemory)
                            val updatedSegmentedMemory = SegmentedStoryMemory.mergeOrchestratorJson(rawMemory, memoryArchiveForTurn, recoveryPlan.pendingMessages)
                                .mergeLegacy(savedMemory, story)
                            val committed = withContext(Dispatchers.IO) {
                                vault.commitMemoryUpdate(
                                    ticket = memoryTicket,
                                    storyMemory = savedMemory,
                                    segmentedMemory = updatedSegmentedMemory,
                                    personalityMemory = personalityWithProposals.takeIf { it != personalityMemory },
                                    shouldCommit = { turnGate.isCurrent(thisTurnId) },
                                    recoveryCursor = recoveryPlan.nextCursor,
                                    pendingAfterCommit = recoveryPlan.hasMorePending
                                )
                            }
                            // Continue only after a durable commit; a failed write stays queued for a later resume.
                            continueRecoveryAfterTurn = shouldContinueAfterMemoryCommit(committed, recoveryPlan.hasMorePending)
                            when (committed) {
                                MemoryUpdateWriteResult.COMMITTED -> {
                                    if (personalityWithProposals != personalityMemory) {
                                        personalityMemory = personalityWithProposals
                                    }
                                    storyMemory = savedMemory
                                    segmentedMemory = updatedSegmentedMemory
                                    memoryUpdateNotice = " · continuidad segmentada actualizada (${segmentedMemory.blocks.size} bloques)"
                                }
                                MemoryUpdateWriteResult.PENDING_RETRY -> {
                                    if (personalityWithProposals != personalityMemory) {
                                        personalityMemory = personalityWithProposals
                                    }
                                    storyMemory = savedMemory
                                    segmentedMemory = updatedSegmentedMemory
                                    memoryUpdateNotice = " · continuidad actualizada en sesión; persistencia pendiente de reintento"
                                }
                                MemoryUpdateWriteResult.STALE -> {
                                    memoryUpdateNotice = " · memoria pendiente: una actualización más reciente tiene prioridad"
                                }
                            }
                        } else {
                            memoryUpdateNotice = " · continuidad pendiente de revisar"
                        }
                        }
                    } catch (error: CancellationException) {
                        orchestratorActive = false
                        throw error
                    } catch (error: GenerationCancelledException) {
                        orchestratorActive = false
                        recordActivity(story.id, "Orquestador detenido", error.diagnostics)
                        orchestratorDiagnostics = " · Orquestador DETENIDO [$orchestratorModelBeforeRun] · ${error.diagnostics.ifBlank { "métricas no disponibles" }}"
                        memoryUpdateNotice = " · actualización de continuidad pendiente; se priorizó la conversación"
                    } catch (error: BackgroundWorkDeferredException) {
                        orchestratorActive = false
                        recordActivity(story.id, "Orquestador aplazado por política térmica", error.diagnostics)
                        orchestratorDiagnostics = " · Orquestador APLAZADO POR POLÍTICA TÉRMICA [$orchestratorModelBeforeRun] · ${error.diagnostics.ifBlank { "métricas no disponibles" }}"
                        memoryUpdateNotice = " · actualización de memoria aplazada por la política preventiva de carga térmica"
                    } catch (error: ThermalProtectionException) {
                        orchestratorActive = false
                        recordActivity(story.id, "Orquestador interrumpido por temperatura", error.diagnostics)
                        orchestratorDiagnostics = " · Orquestador INTERRUMPIDO POR TEMPERATURA [$orchestratorModelBeforeRun] · ${error.diagnostics.ifBlank { "métricas no disponibles" }}"
                        memoryUpdateNotice = " · memoria pendiente por protección térmica"
                    } catch (error: GenerationLimitException) {
                        orchestratorActive = false
                        recordActivity(story.id, "Orquestador alcanzó el límite", error.diagnostics)
                        orchestratorDiagnostics = " · Orquestador LIMITADO [$orchestratorModelBeforeRun] · ${error.diagnostics.ifBlank { "métricas no disponibles" }}"
                        memoryUpdateNotice = " · memoria pendiente: el Orquestador alcanzó su límite de generación"
                    } catch (error: PromptBudgetExceededException) {
                        orchestratorActive = false
                        recordActivity(
                            story.id,
                            "Orquestador pendiente por presupuesto de contexto",
                            "Tokens=${error.promptTokens}; máximo=${error.maximumPromptTokens}; contexto=${error.contextTokens}; reserva salida=${error.reservedOutputTokens}"
                        )
                        orchestratorDiagnostics = " · Orquestador NO INICIADO: el lote obligatorio excede el presupuesto seguro"
                        memoryUpdateNotice = " · memoria pendiente; no se ha avanzado el cursor"
                    } catch (error: EngineGenerationException) {
                        orchestratorActive = false
                        recordActivity(story.id, "Error del Orquestador", error.message.orEmpty() + " " + error.diagnostics)
                        orchestratorDiagnostics = " · Orquestador ERROR [$orchestratorModelBeforeRun] · ${error.message ?: "error sin detalle"} · ${error.diagnostics}"
                        memoryUpdateNotice = " · memoria pendiente de actualizar"
                    } catch (error: Exception) {
                        orchestratorActive = false
                        recordActivity(story.id, "Error del Orquestador", error.message.orEmpty())
                        orchestratorDiagnostics = " · Orquestador ERROR [$orchestratorModelBeforeRun] · ${error.message ?: "error sin detalle"} · métricas no disponibles"
                        memoryUpdateNotice = " · memoria pendiente de actualizar"
                    } finally {
                        orchestratorActive = false
                        if (turnGate.isCurrent(thisTurnId)) streamingStatus = ""
                    }
                    }
                } else {
                    orchestratorDiagnostics = " · Orquestador NO EJECUTADO: $orchestratorSkipReason"
                }
                if (continueRecoveryAfterTurn && turnGate.isCurrent(thisTurnId)) {
                    generationScope.launch {
                        delay(5_000)
                        if (activeStory?.id == story.id && !busy && !historyMutationInProgress && !orchestratorActive) {
                            resumePendingMemoryRecovery(story)
                        }
                    }
                }
                if (turnGate.isCurrent(thisTurnId)) {
                    diagnosticReport = responseNotice +
                        " · Narrador [$narratorModelInfo]" +
                        narratorMetrics.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() +
                        orchestratorDiagnostics +
                        memoryUpdateNotice +
                        "\n\n" + promptAudit
                    val diagnosticWrite = runCatching {
                        vault.writeDiagnosticReport(story.id, diagnosticReport)
                    }
                    recordActivity(story.id, "Turno guardado", diagnosticReport)
                    notice = if (diagnosticWrite.isSuccess) {
                        diagnosticReport
                    } else {
                        "Turno guardado. No se pudo actualizar el informe diagnóstico y el anterior se conserva sin modificar. " +
                            (diagnosticWrite.exceptionOrNull()?.message ?: "")
                    }
                }
            } catch (error: CancellationException) {
                recordActivity(story.id, "Generación cancelada por cierre de Activity", error.message.orEmpty())
                throw error
            } catch (error: ThermalProtectionException) {
                recordActivity(story.id, "Narrador interrumpido por temperatura", error.diagnostics)
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText, story)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    val saved = persistPartialOrReport(
                        updated + partialParts.map { ChatMessage(role = "assistant", text = it.text, segmentKind = it.kind, speakerName = it.speakerName, speakerId = it.speakerId, isIncomplete = true, privateReaders = turnPrivateReaders) },
                        story,
                        "protección térmica"
                    )
                    if (saved) {
                        notice = "Se detuvo la generación por temperatura elevada. Se han guardado ${partialParts.size} mensajes parciales. Espera a que el móvil se enfríe antes de continuar." + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                    }
                } else {
                    notice = (error.message ?: "Generación detenida para proteger el móvil del calor.") + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                }
            } catch (error: GenerationCancelledException) {
                recordActivity(story.id, "Generación del Narrador cancelada", error.diagnostics)
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText, story)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    val saved = persistPartialOrReport(
                        updated + partialParts.map { ChatMessage(role = "assistant", text = it.text, segmentKind = it.kind, speakerName = it.speakerName, speakerId = it.speakerId, isIncomplete = true, privateReaders = turnPrivateReaders) },
                        story,
                        "cancelación de generación"
                    )
                    if (saved) {
                        notice = "Generación detenida. Se han guardado ${partialParts.size} mensajes parciales." + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                    }
                } else {
                    notice = "Generación detenida." + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                }
            } catch (error: GenerationLimitException) {
                recordActivity(story.id, "Narrador alcanzó el límite", error.diagnostics)
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText, story)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    val saved = persistPartialOrReport(
                        updated + partialParts.map { ChatMessage(role = "assistant", text = it.text, segmentKind = it.kind, speakerName = it.speakerName, speakerId = it.speakerId, isIncomplete = true, privateReaders = turnPrivateReaders) },
                        story,
                        "límite de generación"
                    )
                    if (saved) {
                        notice = "Se han guardado ${partialParts.size} mensajes. Se alcanzó el límite total de esta intervención; puedes continuar la escena." + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                    }
                } else {
                    notice = "Se alcanzó el límite de generación sin texto visible." + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                }
            } catch (error: PromptBudgetExceededException) {
                recordActivity(
                    story.id,
                    "Prompt del Narrador fuera de presupuesto",
                    "Tokens=${error.promptTokens}; máximo=${error.maximumPromptTokens}; contexto=${error.contextTokens}; reserva salida=${error.reservedOutputTokens}"
                )
                streamingText = ""
                streamingStatus = ""
                notice = "No se inició la generación: el contenido obligatorio no cabe en el presupuesto seguro del modelo. " +
                    "Prompt=${error.promptTokens}, máximo=${error.maximumPromptTokens}, contexto=${error.contextTokens}, reserva=${error.reservedOutputTokens}."
            } catch (error: EngineGenerationException) {
                recordActivity(story.id, "Error del Narrador", error.message.orEmpty() + " " + error.diagnostics)
                streamingText = ""
                streamingStatus = ""
                notice = (error.message ?: "No se pudo generar la respuesta.") + error.diagnostics.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
            } catch (error: Exception) {
                recordActivity(story.id, "Error del Narrador", error.message.orEmpty())
                streamingText = ""
                streamingStatus = ""
                notice = error.message ?: "No se pudo generar la respuesta."
            } finally {
                if (turnGate.isCurrent(thisTurnId)) busy = false
            }
        }
    }

    val currentStory = activeStory
    LaunchedEffect(currentStory?.id, narratorLoaded, messages.size) {
        if (currentStory != null &&
            messages.isEmpty() &&
            narratorLoaded &&
            !busy &&
            !suppressAutoOpening
        ) {
            generateReply(
                story = currentStory,
                sourceMessages = emptyList(),
                promptText = "",
                addUserMessage = false,
                isOpening = true
            )
        }
    }
    if (currentStory != null) {
        StoryChatScreen(
            story = currentStory,
            messages = messages,
            hasOlderMessages = hasOlderMessages,
            canLoadOlder = !busy && !historyMutationInProgress,
            onLoadOlder = { beforeSequence ->
                val olderPage = withContext(Dispatchers.IO) {
                    vault.readMessagePageBefore(currentStory.id, beforeSequence)
                }
                messages = olderPage.messages + messages
                hasOlderMessages = olderPage.hasOlder
            },
            onLoadAllMessages = {
                withContext(Dispatchers.IO) { vault.readMessages(currentStory.id) }
            },
            busy = busy,
            notice = notice,
            diagnosticReport = diagnosticReport,
            promptSnapshot = diagnosticPromptSnapshot,
            activityLog = activityLog,
            narratorConnected = narratorLoaded,
            orchestratorConnected = orchestratorLoaded,
            canDisconnectNarrator = !busy,
            canDisconnectOrchestrator = !busy && !orchestratorActive,
            onDisconnectNarrator = { disconnectEngine(EngineRole.NARRATOR) },
            onDisconnectOrchestrator = { disconnectEngine(EngineRole.ORCHESTRATOR) },
            streamingText = streamingText,
            streamingStatus = streamingStatus,
            onChangeNarratorStyle = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val normalizedKey = NarratorStyleProfile.fromKey(selectedKey).key
                    val updatedStory = currentStory.copy(narratorStyleProfile = normalizedKey)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories)
                    activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Estilo del Narrador cambiado a ${NarratorStyleProfile.fromKey(normalizedKey).label}. Se aplicará en la próxima respuesta."
                }
            },
            storyMemory = storyMemory,
            onChangeNarratorTone = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val normalizedKey = NarratorTone.fromKey(selectedKey).key
                    val updatedStory = currentStory.copy(narratorTone = normalizedKey)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories)
                    activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Tono cambiado a ${NarratorTone.fromKey(normalizedKey).label}. Se aplicará en la próxima respuesta."
                }
            },
            onChangeNarratorIntensity = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val normalizedKey = NarratorIntensity.fromKey(selectedKey).key
                    val updatedStory = currentStory.copy(narratorIntensity = normalizedKey)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories); activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Intensidad cambiada a ${NarratorIntensity.fromKey(normalizedKey).label}. Se aplicará en la próxima respuesta."
                }
            },
            onChangeNarratorPresence = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val updatedStory = currentStory.copy(narratorPresenceMode = NarratorPresenceMode.fromKey(selectedKey).key)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories); activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Presencia del Narrador actualizada. Se aplicará en la próxima respuesta."
                }
            },
            onChangeNarratorPresencePersona = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val updatedStory = currentStory.copy(narratorPresencePersona = NarratorPresencePersona.fromKey(selectedKey).key)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories); activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Personalidad del Narrador actualizada. Se aplicará en la próxima respuesta."
                }
            },
            onChangeNarratorFourthWall = { selectedKey ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val updatedStory = currentStory.copy(narratorFourthWall = NarratorFourthWall.fromKey(selectedKey).key)
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories); activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Cuarta pared actualizada. Se aplicará en la próxima respuesta."
                }
            },
            onSaveCharacter = { candidate ->
                if (busy || activeStory?.id != currentStory.id) {
                    "La historia está ocupada. Inténtalo de nuevo cuando termine la generación."
                } else {
                    val result = StoryCharacterCatalog.upsert(currentStory, candidate)
                    if (result.accepted) {
                        val updatedStory = checkNotNull(result.story)
                        val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                        stories = vault.writeStories(updatedStories)
                        activeStory = stories.firstOrNull { it.id == updatedStory.id }
                        notice = "Personaje «${candidate.name.trim()}» guardado."
                        null
                    } else {
                        when (result.rejection) {
                            StoryCharacterCatalog.Rejection.INVALID_ID -> "La identidad del personaje no es válida."
                            StoryCharacterCatalog.Rejection.BLANK_NAME -> "El personaje necesita un nombre."
                            StoryCharacterCatalog.Rejection.NAME_OR_ALIAS_ALREADY_CLAIMED -> "Ese nombre o alias ya pertenece a otro personaje."
                            null -> "No se pudo guardar el personaje."
                        }
                    }
                }
            },
            onDeleteCharacter = { characterId ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val updatedStory = currentStory.copy(
                        characters = currentStory.characters.filterNot { it.id == characterId }
                    )
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories)
                    activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Personaje eliminado del catálogo."
                }
            },
            onChangeNarratorCharacterIdentity = { name, description ->
                if (!busy && activeStory?.id == currentStory.id) {
                    val updatedStory = currentStory.copy(narratorCharacterName = name.trim().take(80), narratorCharacterDescription = description.trim().take(240))
                    val updatedStories = stories.map { if (it.id == currentStory.id) updatedStory else it }
                    stories = vault.writeStories(updatedStories); activeStory = stories.firstOrNull { it.id == updatedStory.id }
                    notice = "Identidad del Narrador guardada. Se aplicará en la próxima respuesta."
                }
            },
            personalityMemory = personalityMemory,
            onApproveEvolution = { id ->
                if (!historyMutationInProgress) {
                    val updated = personalityMemory.approveEvolution(id, narrativeMemory)
                    personalityMemory = updated
                    vault.writePersonalityMemory(currentStory.id, updated)
                    notice = "Evolución aprobada. Se aplicará en las próximas escenas."
                }
            },
            onRejectEvolution = { id ->
                if (!historyMutationInProgress) {
                    val updated = personalityMemory.rejectEvolution(id)
                    personalityMemory = updated
                    vault.writePersonalityMemory(currentStory.id, updated)
                    notice = "Propuesta rechazada y archivada."
                }
            },
            onClearEvolution = { target ->
                if (!historyMutationInProgress) {
                    val updated = personalityMemory.clearEvolution(target)
                    personalityMemory = updated
                    vault.writePersonalityMemory(currentStory.id, updated)
                    notice = "Evolución contextual revertida."
                }
            },
            onBack = {
                if (!historyMutationInProgress) {
                    // Invalidate and stop recovery before leaving its story.
                    if (orchestratorActive && !busy) {
                        turnGate.beginTurn()
                        engine.cancelGeneration()
                    }
                    activeStory = null
                }
            },
            onStop = { engine.cancelGeneration() },
            onSend = { text ->
                generateReply(currentStory, messages, text, true)
            },
            onContinue = {
                generateReply(
                    story = currentStory,
                    sourceMessages = messages,
                    promptText = "",
                    addUserMessage = false,
                    isContinuation = true
                )
            },
            canUndo = undoMessages != null,
            onUndo = { undoDelete() },
            onDeleteMessage = { messageId, includeFollowing -> deleteMessage(messageId, includeFollowing) },
            onRegenerate = {
                if (!historyMutationInProgress && !busy) {
                    scope.launch {
                        try {
                            val fullHistory = withContext(Dispatchers.IO) { vault.readMessages(currentStory.id) }
                            val lastUserIndex = fullHistory.indexOfLast { it.role == "user" }
                            if (lastUserIndex >= 0) {
                                val base = fullHistory.take(lastUserIndex + 1)
                                generateReply(currentStory, base, base.last().text, false)
                            } else notice = "Todavía no hay un mensaje que regenerar."
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            notice = error.message ?: "No se pudo recuperar el historial para regenerar."
                        }
                    }
                }
            }
        )
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("HYBRID AI", style = MaterialTheme.typography.headlineMedium)
        Text("Story Engine · Alpha 1.5.0-alpha.81")
        Spacer(Modifier.height(10.dp))
        Text("Modelos IA", style = MaterialTheme.typography.titleLarge)
        Text("La aplicación descarga los modelos desde sus repositorios oficiales y los conserva en el almacenamiento privado. Al abrirla, comprueba automáticamente cuáles están instalados.", style = MaterialTheme.typography.bodySmall)
        val narratorInstalled = models.any { it.fileName == "Qwen3-4B-Q4_K_M.gguf" }
        val orchestratorInstalled = models.any { it.fileName == "Qwen3-1.7B-Q4_K_M.gguf" }
        val orchestratorQ4_0Installed = models.any { it.fileName == "Qwen_Qwen3-1.7B-Q4_0.gguf" }
        ModelDownloadRow(
            title = "Narrador · Qwen3 4B",
            description = "Modelo principal de escritura · aproximadamente 2,5 GB",
            installed = narratorInstalled,
            downloading = downloadingModel == "Qwen3-4B-Q4_K_M.gguf",
            progress = if (downloadingModel == "Qwen3-4B-Q4_K_M.gguf") downloadProgress else 0f,
            enabled = downloadingModel.isBlank(),
            onDownload = { downloadModel("Qwen3-4B-Q4_K_M.gguf", "https://huggingface.co/ggml-org/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf") }
        )
        ModelDownloadRow(
            title = "Orquestador · Qwen3 1.7B",
            description = "Memoria y continuidad · aproximadamente 1,3 GB",
            installed = orchestratorInstalled,
            downloading = downloadingModel == "Qwen3-1.7B-Q4_K_M.gguf",
            progress = if (downloadingModel == "Qwen3-1.7B-Q4_K_M.gguf") downloadProgress else 0f,
            enabled = downloadingModel.isBlank(),
            onDownload = { downloadModel("Qwen3-1.7B-Q4_K_M.gguf", "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf") }
        )
        ModelDownloadRow(
            title = "Orquestador experimental · Qwen3 1.7B Q4_0",
            description = "Prueba de compatibilidad con kernels ARM I8MM · 1,23 GB. Cuantización clásica con posible pérdida de calidad. No sustituye al Q4_K_M original.",
            installed = orchestratorQ4_0Installed,
            downloading = downloadingModel == "Qwen_Qwen3-1.7B-Q4_0.gguf",
            progress = if (downloadingModel == "Qwen_Qwen3-1.7B-Q4_0.gguf") downloadProgress else 0f,
            enabled = downloadingModel.isBlank(),
            onDownload = { downloadModel("Qwen_Qwen3-1.7B-Q4_0.gguf", "https://huggingface.co/bartowski/Qwen_Qwen3-1.7B-GGUF/resolve/main/Qwen_Qwen3-1.7B-Q4_0.gguf") }
        )
        if (downloadingModel.isNotBlank()) {
            LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
            Text("Descargando: ${(downloadProgress * 100).toInt()} %", style = MaterialTheme.typography.labelSmall)
        }
        if (models.isEmpty()) Text("Todavía no hay modelos importados.", style = MaterialTheme.typography.bodySmall)
        else Column(Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState())) {
            models.forEach { model ->
                ListItem(
                    headlineContent = { Text(model.fileName) },
                    supportingContent = { Text("${formatBytes(model.sizeBytes)} · GGUF válido") }
                )
                HorizontalDivider()
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Motores locales", style = MaterialTheme.typography.titleLarge)
        Text("Carga primero el Narrador. Para usar ambos a la vez, reserva un GGUF pequeño para el Orquestador y otro para el Narrador; si falta memoria, descarga uno de ellos.", style = MaterialTheme.typography.bodySmall)
        Text("Orquestador", style = MaterialTheme.typography.titleSmall)
        ModelChoice(models.map { it.fileName }, orchestratorModel, { orchestratorModel = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && loadingRole == null && orchestratorModel.isNotBlank(), onClick = { load(EngineRole.ORCHESTRATOR, orchestratorModel) }, modifier = Modifier.weight(1f)) { Text(if (loadingRole == EngineRole.ORCHESTRATOR) "Cargando…" else if (orchestratorLoaded) "Recargar" else "Cargar") }
            OutlinedButton(enabled = !busy && !orchestratorActive && orchestratorLoaded, onClick = {
                disconnectEngine(EngineRole.ORCHESTRATOR)
            }) { Text("Desconectar") }
        }
        Text("Narrador", style = MaterialTheme.typography.titleSmall)
        ModelChoice(models.map { it.fileName }, narratorModel, { narratorModel = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && loadingRole == null && narratorModel.isNotBlank(), onClick = { load(EngineRole.NARRATOR, narratorModel) }, modifier = Modifier.weight(1f)) { Text(if (loadingRole == EngineRole.NARRATOR) "Cargando…" else if (narratorLoaded) "Recargar" else "Cargar") }
            OutlinedButton(enabled = !busy && narratorLoaded, onClick = {
                disconnectEngine(EngineRole.NARRATOR)
            }) { Text("Desconectar") }
        }

        Spacer(Modifier.height(12.dp))
        Text("Nueva historia", style = MaterialTheme.typography.titleLarge)
        if (storyListReadError != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("No se puede leer la bóveda de historias", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(
                        "La lista cifrada no se ha podido descifrar o validar. Por seguridad, la creación y modificación de historias queda bloqueada para evitar sobrescribir el registro existente. No desinstales la aplicación ni borres sus datos.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(storyListReadError.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { retryStoryListRead() }) { Text("Reintentar lectura") }
                }
            }
        }
        OutlinedTextField(title, { title = it }, label = { Text("Título de la historia") }, modifier = Modifier.fillMaxWidth(), enabled = storyListReadError == null)
        OutlinedTextField(premise, { premise = it }, label = { Text("Idea inicial (opcional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, placeholder = { Text("Una frase basta. Puedes descubrir el resto jugando.") })
        OutlinedTextField(
            storyline, { storyline = it },
            label = { Text("Storyline o trama preparada (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            placeholder = { Text("Pega aquí el argumento, los hitos o los giros que ya tengas preparados. El Narrador lo usará como guía flexible.") }
        )
        Spacer(Modifier.height(8.dp))
        Text("Estilo del Narrador", style = MaterialTheme.typography.titleMedium)
        Text("Elige la voz creativa de esta historia. Puedes cambiarla al crear otra sin alterar las anteriores.", style = MaterialTheme.typography.bodySmall)
        Box {
            OutlinedButton(onClick = { narratorStyleMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(NarratorStyleProfile.fromKey(narratorStyleProfile).label)
            }
            DropdownMenu(
                expanded = narratorStyleMenuExpanded,
                onDismissRequest = { narratorStyleMenuExpanded = false }
            ) {
                NarratorStyleProfile.values().forEach { profile ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(profile.label)
                                Text(profile.description, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        onClick = {
                            narratorStyleProfile = profile.key
                            narratorStyleMenuExpanded = false
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Tono emocional", style = MaterialTheme.typography.titleSmall)
        Text("Define la actitud emocional de la voz, independiente del género.", style = MaterialTheme.typography.bodySmall)
        Box {
            OutlinedButton(onClick = { narratorToneMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(NarratorTone.fromKey(narratorTone).label)
            }
            DropdownMenu(expanded = narratorToneMenuExpanded, onDismissRequest = { narratorToneMenuExpanded = false }) {
                NarratorTone.values().forEach { tone ->
                    DropdownMenuItem(
                        text = { Column { Text(tone.label); Text(tone.description, style = MaterialTheme.typography.bodySmall) } },
                        onClick = { narratorTone = tone.key; narratorToneMenuExpanded = false }
                    )
                }
            }
        }
        Text("Intensidad narrativa: ${NarratorIntensity.fromLevel(narratorIntensityLevel).label}", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = narratorIntensityLevel.toFloat(),
            onValueChange = { narratorIntensityLevel = it.roundToInt() },
            valueRange = 0f..4f,
            steps = 3
        )
        Text(NarratorIntensity.fromLevel(narratorIntensityLevel).description, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        Text("Presencia del Narrador", style = MaterialTheme.typography.titleMedium)
        Text("Decide si la voz permanece invisible, comenta la experiencia o participa como entidad del mundo.", style = MaterialTheme.typography.bodySmall)
        Box {
            OutlinedButton(onClick = { narratorPresenceMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(NarratorPresenceMode.fromKey(narratorPresenceMode).label) }
            DropdownMenu(expanded = narratorPresenceMenuExpanded, onDismissRequest = { narratorPresenceMenuExpanded = false }) {
                NarratorPresenceMode.values().forEach { mode ->
                    DropdownMenuItem(text = { Column { Text(mode.label); Text(mode.description, style = MaterialTheme.typography.bodySmall) } }, onClick = {
                        narratorPresenceMode = mode.key; narratorPresenceMenuExpanded = false
                    })
                }
            }
        }
        if (NarratorPresenceMode.fromKey(narratorPresenceMode) != NarratorPresenceMode.INVISIBLE) {
            Box {
                OutlinedButton(onClick = { narratorPresencePersonaMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Personalidad: ${NarratorPresencePersona.fromKey(narratorPresencePersona).label}") }
                DropdownMenu(expanded = narratorPresencePersonaMenuExpanded, onDismissRequest = { narratorPresencePersonaMenuExpanded = false }) {
                    NarratorPresencePersona.values().forEach { persona ->
                        DropdownMenuItem(text = { Text(persona.label) }, onClick = { narratorPresencePersona = persona.key; narratorPresencePersonaMenuExpanded = false })
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { narratorFourthWallMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Cuarta pared: ${NarratorFourthWall.fromKey(narratorFourthWall).label}") }
                DropdownMenu(expanded = narratorFourthWallMenuExpanded, onDismissRequest = { narratorFourthWallMenuExpanded = false }) {
                    NarratorFourthWall.values().forEach { wall ->
                        DropdownMenuItem(text = { Text(wall.label) }, onClick = { narratorFourthWall = wall.key; narratorFourthWallMenuExpanded = false })
                    }
                }
            }
            if (NarratorPresenceMode.fromKey(narratorPresenceMode) == NarratorPresenceMode.CHARACTER) {
                OutlinedTextField(narratorCharacterName, { narratorCharacterName = it }, label = { Text("Identidad del Narrador (opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Nombre o título") })
                OutlinedTextField(narratorCharacterDescription, { narratorCharacterDescription = it }, label = { Text("Aspecto y personalidad del personaje") }, modifier = Modifier.fillMaxWidth(), minLines = 2, placeholder = { Text("Define solo los rasgos que quieras fijar.") })
            }
        }
        Text("Tu personaje", style = MaterialTheme.typography.titleMedium)
        Text("Define solo lo que ya tengas claro. Nombre, aspecto y pasado pueden descubrirse durante los primeros intercambios.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            protagonistName, { protagonistName = it },
            label = { Text("Nombre del protagonista") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            protagonistDescription, { protagonistDescription = it },
            label = { Text("Descripción física y personalidad") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
        OutlinedTextField(
            protagonistBackground, { protagonistBackground = it },
            label = { Text("Pasado (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
        Button(enabled = storyListReadError == null && title.isNotBlank(), onClick = {
            if (title.isNotBlank() && storyListReadError == null) {
                stories = stories + Story(
                    title = title.trim(),
                    premise = premise.trim(),
                    characterName = protagonistName.trim(),
                    characterDescription = protagonistDescription.trim(),
                    characterBackground = protagonistBackground.trim(),
                    storyline = storyline.trim(),
                    narratorStyleProfile = narratorStyleProfile,
                    narratorTone = narratorTone,
                    narratorIntensity = NarratorIntensity.fromLevel(narratorIntensityLevel).key,
                    narratorPresenceMode = narratorPresenceMode,
                    narratorPresencePersona = narratorPresencePersona,
                    narratorFourthWall = narratorFourthWall,
                    narratorCharacterName = narratorCharacterName.trim(),
                    narratorCharacterDescription = narratorCharacterDescription.trim()
                )
                stories = vault.writeStories(stories)
                title = ""; premise = ""; storyline = ""; protagonistName = ""; protagonistDescription = ""; protagonistBackground = ""; narratorStyleProfile = NarratorStyleProfile.BALANCED.key; narratorTone = NarratorTone.NEUTRAL.key; narratorIntensityLevel = NarratorIntensity.BALANCED.level; narratorPresenceMode = NarratorPresenceMode.INVISIBLE.key; narratorPresencePersona = NarratorPresencePersona.NEUTRAL.key; narratorFourthWall = NarratorFourthWall.NEVER.key; narratorCharacterName = ""; narratorCharacterDescription = ""
                notice = "Historia guardada. Ábrela para comenzar a conversar."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Crear historia") }

        Spacer(Modifier.height(8.dp))
        Text("Tus historias", style = MaterialTheme.typography.titleLarge)
        if (stories.isEmpty() && storyListReadError == null) Text("Crea tu primera historia para abrir su chat.")
        stories.forEach { story ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Card(
                    onClick = {
                        if (openingStoryId == null) {
                            openingStoryId = story.id
                            notice = "Abriendo historial cifrado…"
                            scope.launch {
                                try {
                                    val loaded = withContext(Dispatchers.IO) {
                                        val latestPage = vault.readLatestMessagePage(story.id)
                                        val report = runCatching { vault.readDiagnosticReport(story.id) }
                                            .getOrElse { DiagnosticReportRead.Unreadable }
                                        val logRead = runCatching { vault.readActivityLog(story.id) }
                                        val suppressOpening = vault.readOpeningSuppressed(story.id)
                                        val knowledge = vault.readStoryKnowledgeSnapshot(story)
                                        Triple(
                                            Pair(latestPage, report),
                                            Pair(
                                                Pair(logRead.getOrDefault(emptyList()), logRead.exceptionOrNull()?.message),
                                                suppressOpening
                                            ),
                                            knowledge
                                        )
                                    }
                                    val latestPage = loaded.first.first
                                    val knowledge = loaded.third
                                    activeStory = story
                                    messages = latestPage.messages
                                    hasOlderMessages = latestPage.hasOlder
                                    diagnosticReport = (loaded.first.second as? DiagnosticReportRead.Available)?.report.orEmpty()
                                    diagnosticPromptSnapshot = ""
                                    activityLog = loaded.second.first.first
                                    val openingWarnings = buildList {
                                        loaded.second.first.second?.let { logError ->
                                            add("El registro de actividad no se pudo leer y se conserva sin modificar. $logError")
                                        }
                                        if (loaded.first.second is DiagnosticReportRead.Unreadable) {
                                            add("El informe diagnóstico no se pudo leer y se conserva sin modificar.")
                                        }
                                    }
                                    if (openingWarnings.isNotEmpty()) {
                                        notice = openingWarnings.joinToString(" ") +
                                            " El historial y la memoria se han abierto normalmente."
                                    }
                                    undoMessages = null
                                    undoStoryMemory = null
                                    undoNarrativeMemory = null
                                    undoPersonalityMemory = null
                                    suppressAutoOpening = loaded.second.second
                                    storyMemory = knowledge.storyMemory
                                    if (storyMemory.protagonistBackground.isNotBlank()) {
                                        vault.writeStoryMemory(story.id, storyMemory)
                                    }
                                    segmentedMemory = knowledge.segmentedMemory.also {
                                        vault.writeSegmentedStoryMemory(story.id, it)
                                    }
                                    undoSegmentedMemory = null
                                    narrativeMemory = knowledge.narrativeMemory
                                    personalityMemory = knowledge.personalityMemory
                                    undoPersonalityMemory = null
                                    if (orchestratorLoaded) resumePendingMemoryRecovery(story)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    notice = error.message ?: "No se pudo abrir el historial. Los datos se conservan."
                                } finally {
                                    openingStoryId = null
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(story.title, style = MaterialTheme.typography.titleMedium)
                        Text(story.premise.ifBlank { "Sin premisa" }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        if (story.characterName.isNotBlank()) {
                            Text("Protagonista: ${story.characterName}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("${messageCounts[story.id] ?: 0} mensajes · Abrir historia", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { copyHomeReport(story) }) { Text("Copiar informe") }
                    TextButton(onClick = { copyArchiveDiagnostic(story) }) { Text("Diagnóstico chat") }
                    TextButton(onClick = { storyToDelete = story }) { Text("Eliminar") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { copySchema2RecoveryCheck(story) }) {
                        Text("Comprobar recuperación schema 2")
                    }
                }
            }
        }
        storyToDelete?.let { story ->
            AlertDialog(
                onDismissRequest = { storyToDelete = null },
                title = { Text("Eliminar historia") },
                text = { Text("Se eliminarán «${story.title}», todos sus mensajes y su memoria. Esta acción no se puede deshacer.") },
                confirmButton = {
                    TextButton(onClick = {
                        if (historyMutationInProgress || busy || orchestratorActive) {
                            notice = "Espera a que terminen las operaciones de la historia antes de eliminarla."
                        } else {
                            historyMutationInProgress = true
                            notice = "Eliminando historia y archivando su estado…"
                            scope.launch {
                                try {
                                    val remainingStories = messagePersistenceQueue.executeAndClose(story.id) {
                                        vault.deleteStory(story.id)
                                    }
                                    stories = remainingStories
                                    messageCounts.remove(story.id)
                                    storyToDelete = null
                                    notice = "Historia eliminada."
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    notice = error.message ?: "No se pudo eliminar la historia. Sus datos se conservan."
                                } finally {
                                    historyMutationInProgress = false
                                }
                            }
                        }
                    }) { Text("Eliminar") }
                },
                dismissButton = {
                    TextButton(onClick = { storyToDelete = null }) { Text("Cancelar") }
                }
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(notice, style = MaterialTheme.typography.bodySmall)
        Text("Los modelos instalados funcionan sin conexión. Internet solo se utiliza cuando solicitas una descarga.", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StoryChatScreen(
    story: Story,
    messages: List<ChatMessage>,
    hasOlderMessages: Boolean,
    canLoadOlder: Boolean,
    onLoadOlder: suspend (Long) -> Unit,
    onLoadAllMessages: suspend () -> List<ChatMessage>,
    busy: Boolean,
    notice: String,
    diagnosticReport: String,
    promptSnapshot: String,
    activityLog: List<ActivityLogEntry>,
    narratorConnected: Boolean,
    orchestratorConnected: Boolean,
    canDisconnectNarrator: Boolean,
    canDisconnectOrchestrator: Boolean,
    onDisconnectNarrator: () -> Unit,
    onDisconnectOrchestrator: () -> Unit,
    streamingText: String,
    streamingStatus: String,
    onChangeNarratorStyle: (String) -> Unit,
    onChangeNarratorTone: (String) -> Unit,
    onChangeNarratorIntensity: (String) -> Unit,
    onChangeNarratorPresence: (String) -> Unit,
    onChangeNarratorPresencePersona: (String) -> Unit,
    onChangeNarratorFourthWall: (String) -> Unit,
    onChangeNarratorCharacterIdentity: (String, String) -> Unit,
    onSaveCharacter: (StoryCharacter) -> String?,
    onDeleteCharacter: (String) -> Unit,
    storyMemory: StoryMemory,
    personalityMemory: CharacterPersonalityMemory,
    onApproveEvolution: (String) -> Unit,
    onRejectEvolution: (String) -> Unit,
    onClearEvolution: (String) -> Unit,
    onBack: () -> Unit,
    onStop: () -> Unit,
    onSend: (String) -> Unit,
    onContinue: () -> Unit,
    onRegenerate: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onDeleteMessage: (String, Boolean) -> Unit
) {
    var deleteTarget by remember(story.id) { mutableStateOf<Pair<String, ChatMessage>?>(null) }
    var draft by remember(story.id) { mutableStateOf("") }
    var diagnosticsDialogOpen by remember(story.id) { mutableStateOf(false) }
    var narratorSettingsExpanded by remember(story.id) { mutableStateOf(false) }
    var characterStudioOpen by remember(story.id) { mutableStateOf(false) }
    var backgroundDialogOpen by remember(story.id) { mutableStateOf(false) }
    var styleMenuExpanded by remember(story.id) { mutableStateOf(false) }
    var toneMenuExpanded by remember(story.id) { mutableStateOf(false) }
    var intensitySliderValue by remember(story.id, story.narratorIntensity) { mutableFloatStateOf(NarratorIntensity.fromKey(story.narratorIntensity).level.toFloat()) }
    var presenceMenuExpanded by remember(story.id) { mutableStateOf(false) }
    var presencePersonaMenuExpanded by remember(story.id) { mutableStateOf(false) }
    var fourthWallMenuExpanded by remember(story.id) { mutableStateOf(false) }
    var narratorIdentityNameDraft by remember(story.id, story.narratorCharacterName) { mutableStateOf(story.narratorCharacterName) }
    var narratorIdentityDescriptionDraft by remember(story.id, story.narratorCharacterDescription) { mutableStateOf(story.narratorCharacterDescription) }
    val context = LocalContext.current
    fun copyToClipboard(label: String, content: String) {
        if (content.isBlank()) {
            Toast.makeText(context, "No hay contenido para copiar todavía.", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, content))
        Toast.makeText(context, "$label copiado.", Toast.LENGTH_SHORT).show()
    }
    val listState = rememberLazyListState()
    val chatScope = rememberCoroutineScope()
    var initialScrollDone by remember(story.id) { mutableStateOf(false) }
    var loadingOlder by remember(story.id) { mutableStateOf(false) }
    var pagingError by remember(story.id) { mutableStateOf("") }
    suspend fun loadOlderSafely(before: Long) {
        if (loadingOlder || !canLoadOlder) return
        loadingOlder = true
        pagingError = ""
        try {
            onLoadOlder(before)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            pagingError = error.message ?: "No se pudieron cargar los mensajes anteriores."
        } finally {
            loadingOlder = false
        }
    }
    LaunchedEffect(story.id, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) {
            if (!initialScrollDone) {
                listState.scrollToItem(messages.lastIndex)
                initialScrollDone = true
            } else {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }
    LaunchedEffect(listState.firstVisibleItemIndex, hasOlderMessages, initialScrollDone, canLoadOlder) {
        if (initialScrollDone && hasOlderMessages && canLoadOlder && !loadingOlder && listState.firstVisibleItemIndex <= 1) {
            val before = messages.firstOrNull()?.sequence
            if (before != null) loadOlderSafely(before)
        }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Historias") }
            Column(Modifier.weight(1f)) {
                Text(story.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("Conversación local cifrada", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = { characterStudioOpen = true }, enabled = !busy) { Text("Personajes") }
            TextButton(
                onClick = {
                    chatScope.launch {
                    try {
                    val transcript = onLoadAllMessages().joinToString("\n\n") { message ->
                        val kind = ChatSegmentKind.fromKey(message.segmentKind)
                        val speaker = when (kind) {
                            ChatSegmentKind.PLAYER -> "TÚ"
                            ChatSegmentKind.CHARACTER_DIALOGUE -> message.speakerName.ifBlank { "PERSONAJE" }
                            ChatSegmentKind.NARRATOR_ASIDE -> "NARRADOR · ${message.speakerName}"
                            ChatSegmentKind.NARRATOR_CHARACTER -> message.speakerName.ifBlank { "NARRADOR" }
                            ChatSegmentKind.NARRATION -> if (message.isIncomplete) "NARRADOR · RESPUESTA INTERRUMPIDA" else "NARRADOR"
                        }
                        val interrupted = if (message.isIncomplete && kind != ChatSegmentKind.NARRATION) " · RESPUESTA INTERRUMPIDA" else ""
                        "$speaker$interrupted:\n${message.text}"
                    }
                    copyToClipboard("Chat", transcript)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Toast.makeText(context, error.message ?: "No se pudo exportar el historial completo.", Toast.LENGTH_LONG).show()
                    }
                    }
                },
                enabled = messages.isNotEmpty()
            ) { Text("Copiar chat") }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Configuración del Narrador", style = MaterialTheme.typography.labelLarge)
                Text(
                    "${NarratorStyleProfile.fromKey(story.narratorStyleProfile).label} · ${NarratorTone.fromKey(story.narratorTone).label} · ${NarratorIntensity.fromKey(story.narratorIntensity).label}",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            TextButton(onClick = { narratorSettingsExpanded = !narratorSettingsExpanded }) {
                Text(if (narratorSettingsExpanded) "Ocultar ▲" else "Configurar ▼")
            }
        }
        if (narratorSettingsExpanded) {
            Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Narrador: ${NarratorStyleProfile.fromKey(story.narratorStyleProfile).label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Box {
                    TextButton(onClick = { styleMenuExpanded = true }, enabled = !busy) { Text("Cambiar estilo") }
                    DropdownMenu(expanded = styleMenuExpanded, onDismissRequest = { styleMenuExpanded = false }) {
                        NarratorStyleProfile.values().forEach { profile ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(profile.label)
                                        Text(profile.description, style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                onClick = {
                                    onChangeNarratorStyle(profile.key)
                                    styleMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Tono: ${NarratorTone.fromKey(story.narratorTone).label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Box {
                    TextButton(onClick = { toneMenuExpanded = true }, enabled = !busy) { Text("Cambiar tono") }
                    DropdownMenu(expanded = toneMenuExpanded, onDismissRequest = { toneMenuExpanded = false }) {
                        NarratorTone.values().forEach { tone ->
                            DropdownMenuItem(
                                text = { Column { Text(tone.label); Text(tone.description, style = MaterialTheme.typography.bodySmall) } },
                                onClick = { onChangeNarratorTone(tone.key); toneMenuExpanded = false }
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Presencia: ${NarratorPresenceMode.fromKey(story.narratorPresenceMode).label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Box {
                    TextButton(onClick = { presenceMenuExpanded = true }, enabled = !busy) { Text("Cambiar presencia") }
                    DropdownMenu(expanded = presenceMenuExpanded, onDismissRequest = { presenceMenuExpanded = false }) {
                        NarratorPresenceMode.values().forEach { mode ->
                            DropdownMenuItem(text = { Text(mode.label) }, onClick = { onChangeNarratorPresence(mode.key); presenceMenuExpanded = false })
                        }
                    }
                }
            }
            if (NarratorPresenceMode.fromKey(story.narratorPresenceMode) != NarratorPresenceMode.INVISIBLE) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Personalidad: ${NarratorPresencePersona.fromKey(story.narratorPresencePersona).label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Box {
                        TextButton(onClick = { presencePersonaMenuExpanded = true }, enabled = !busy) { Text("Cambiar") }
                        DropdownMenu(expanded = presencePersonaMenuExpanded, onDismissRequest = { presencePersonaMenuExpanded = false }) {
                            NarratorPresencePersona.values().forEach { persona -> DropdownMenuItem(text = { Text(persona.label) }, onClick = { onChangeNarratorPresencePersona(persona.key); presencePersonaMenuExpanded = false }) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Cuarta pared: ${NarratorFourthWall.fromKey(story.narratorFourthWall).label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Box {
                        TextButton(onClick = { fourthWallMenuExpanded = true }, enabled = !busy) { Text("Cambiar") }
                        DropdownMenu(expanded = fourthWallMenuExpanded, onDismissRequest = { fourthWallMenuExpanded = false }) {
                            NarratorFourthWall.values().forEach { wall -> DropdownMenuItem(text = { Text(wall.label) }, onClick = { onChangeNarratorFourthWall(wall.key); fourthWallMenuExpanded = false }) }
                        }
                    }
                }
                if (NarratorPresenceMode.fromKey(story.narratorPresenceMode) == NarratorPresenceMode.CHARACTER) {
                    OutlinedTextField(narratorIdentityNameDraft, { narratorIdentityNameDraft = it }, label = { Text("Identidad del Narrador") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                    OutlinedTextField(narratorIdentityDescriptionDraft, { narratorIdentityDescriptionDraft = it }, label = { Text("Descripción del Narrador") }, modifier = Modifier.fillMaxWidth(), minLines = 2, enabled = !busy)
                    TextButton(onClick = { onChangeNarratorCharacterIdentity(narratorIdentityNameDraft, narratorIdentityDescriptionDraft) }, enabled = !busy && (narratorIdentityNameDraft != story.narratorCharacterName || narratorIdentityDescriptionDraft != story.narratorCharacterDescription)) { Text("Guardar identidad") }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                Text("Intensidad: ${NarratorIntensity.fromKey(story.narratorIntensity).label}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = intensitySliderValue,
                    onValueChange = { intensitySliderValue = it },
                    onValueChangeFinished = { onChangeNarratorIntensity(NarratorIntensity.fromLevel(intensitySliderValue.roundToInt()).key) },
                    valueRange = 0f..4f,
                    steps = 3,
                    enabled = !busy
                )
                Text(NarratorIntensity.fromKey(story.narratorIntensity).description, style = MaterialTheme.typography.bodySmall)
            }
            }
        }
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onDisconnectNarrator,
                enabled = narratorConnected && canDisconnectNarrator,
                modifier = Modifier.weight(1f)
            ) { Text(if (narratorConnected) "Desconectar Narrador" else "Narrador desconectado") }
            OutlinedButton(
                onClick = onDisconnectOrchestrator,
                enabled = orchestratorConnected && canDisconnectOrchestrator,
                modifier = Modifier.weight(1f)
            ) { Text(if (orchestratorConnected) "Desconectar Orquestador" else "Orquestador desconectado") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { backgroundDialogOpen = true }) { Text("Consultar trasfondo") }
        }
        if (personalityMemory.pendingEvolution.isNotEmpty() || personalityMemory.activeEvolution.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (personalityMemory.pendingEvolution.isNotEmpty()) {
                        Text("EVOLUCIÓN DE PERSONAJES · REVISIÓN", style = MaterialTheme.typography.labelMedium)
                        personalityMemory.pendingEvolution.forEach { item ->
                            Text(item.target, style = MaterialTheme.typography.titleSmall)
                            Text(item.change, style = MaterialTheme.typography.bodyMedium)
                            Text("Evidencia: ${item.evidence}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { onApproveEvolution(item.id) }) { Text("Aprobar") }
                                TextButton(onClick = { onRejectEvolution(item.id) }) { Text("Rechazar") }
                            }
                            HorizontalDivider()
                        }
                    }
                    if (personalityMemory.activeEvolution.isNotEmpty()) {
                        Text("EVOLUCIÓN CONTEXTUAL ACTIVA", style = MaterialTheme.typography.labelMedium)
                        personalityMemory.activeEvolution.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.target, style = MaterialTheme.typography.titleSmall)
                                    Text(item.change, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { onClearEvolution(item.target) }) { Text("Revertir") }
                            }
                        }
                    }
                }
            }
        }
        if (messages.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text("La historia comienza aquí", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(story.premise.ifBlank { "Escribe la primera acción o frase para poner en marcha la historia." })
                Spacer(Modifier.height(16.dp))
                Text("Escribe tu primera intervención. El Narrador responderá usando la premisa y el contexto de la conversación.")
            }
        } else {
            if (loadingOlder) {
                Text("Cargando mensajes anteriores…", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelSmall)
            }
            if (pagingError.isNotBlank()) {
                Text(pagingError, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    val isUser = message.role == "user"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top) {
                        Surface(
                            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.weight(1f).fillMaxWidth(0.88f)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                val segmentKind = if (isUser) ChatSegmentKind.PLAYER else ChatSegmentKind.fromKey(message.segmentKind)
                                val speakerBase = when (segmentKind) {
                                    ChatSegmentKind.PLAYER -> "TÚ"
                                    ChatSegmentKind.CHARACTER_DIALOGUE -> message.speakerName.ifBlank { "PERSONAJE" }
                                    ChatSegmentKind.NARRATOR_ASIDE -> "NARRADOR · ${message.speakerName}"
                                    ChatSegmentKind.NARRATOR_CHARACTER -> message.speakerName.ifBlank { "NARRADOR" }
                                    ChatSegmentKind.NARRATION -> if (message.isIncomplete) "NARRADOR · RESPUESTA INTERRUMPIDA" else "NARRADOR · MUNDO"
                                }
                                val speakerLabel = if (message.isIncomplete && segmentKind != ChatSegmentKind.NARRATION) "$speakerBase · INTERRUMPIDO" else speakerBase
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Surface(
                                        shape = androidx.compose.foundation.shape.CircleShape,
                                        color = when (segmentKind) {
                                            ChatSegmentKind.PLAYER -> MaterialTheme.colorScheme.primary
                                            ChatSegmentKind.CHARACTER_DIALOGUE -> MaterialTheme.colorScheme.secondary
                                            ChatSegmentKind.NARRATOR_ASIDE -> MaterialTheme.colorScheme.tertiary
                                            ChatSegmentKind.NARRATOR_CHARACTER -> MaterialTheme.colorScheme.primary
                                            ChatSegmentKind.NARRATION -> MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                                            Text(
                                                when (segmentKind) {
                                                    ChatSegmentKind.PLAYER -> "T"
                                                    ChatSegmentKind.CHARACTER_DIALOGUE -> speakerLabel.take(1).uppercase()
                                                    ChatSegmentKind.NARRATOR_ASIDE -> "✧"
                                                    ChatSegmentKind.NARRATOR_CHARACTER -> "N"
                                                    ChatSegmentKind.NARRATION -> "·"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when (segmentKind) {
                                                    ChatSegmentKind.PLAYER, ChatSegmentKind.NARRATOR_CHARACTER -> MaterialTheme.colorScheme.onPrimary
                                                    ChatSegmentKind.CHARACTER_DIALOGUE -> MaterialTheme.colorScheme.onSecondary
                                                    ChatSegmentKind.NARRATOR_ASIDE -> MaterialTheme.colorScheme.onTertiary
                                                    ChatSegmentKind.NARRATION -> MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                    Text(speakerLabel, style = MaterialTheme.typography.labelSmall, color = if (message.isIncomplete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    message.text,
                                    style = if (segmentKind == ChatSegmentKind.NARRATOR_ASIDE) MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) else MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        TextButton(
                            onClick = { deleteTarget = message.id to message },
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text("⋮") }
                    }
                }
            }
        }
        if (canUndo) {
            TextButton(onClick = onUndo, modifier = Modifier.fillMaxWidth()) { Text("↶ Deshacer último borrado") }
        }
        if (messages.any { it.role == "assistant" }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = onRegenerate, modifier = Modifier.weight(1f)) { Text("Regenerar") }
                OutlinedButton(enabled = !busy, onClick = onContinue, modifier = Modifier.weight(1f)) { Text("Continuar") }
            }
        }
        if (busy && streamingText.isNotBlank()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.Start) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(0.92f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        splitNarrativeSegments(streamingText, story).forEach { segment ->
                            val kind = ChatSegmentKind.fromKey(segment.kind)
                            Text(
                                when (kind) {
                                    ChatSegmentKind.CHARACTER_DIALOGUE -> segment.speakerName.ifBlank { "PERSONAJE" }
                                    ChatSegmentKind.NARRATOR_ASIDE -> "NARRADOR · ${segment.speakerName}"
                                    ChatSegmentKind.NARRATOR_CHARACTER -> segment.speakerName.ifBlank { "NARRADOR" }
                                    else -> "NARRADOR · EN DIRECTO"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                segment.text,
                                style = if (kind == ChatSegmentKind.NARRATOR_ASIDE) MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) else MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
        if (busy) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(streamingStatus.ifBlank { "El Narrador está trabajando…" }, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onStop) { Text("Detener") }
            }
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            placeholder = { Text("Escribe tu acción o diálogo…") },
            minLines = 1,
            maxLines = 5,
            enabled = !busy
        )
        Button(
            enabled = !busy && draft.isNotBlank(),
            onClick = { val text = draft.trim(); draft = ""; onSend(text) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
        ) { Text(if (busy) "Generando…" else "Enviar mensaje") }
        Text(
            notice.take(150) + if (notice.length > 150) "…" else "",
            Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2
        )
        OutlinedButton(
            onClick = { diagnosticsDialogOpen = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
        ) { Text("Ver diagnóstico completo") }
    }
    if (characterStudioOpen) {
        CharacterStudioDialog(
            story = story,
            onDismiss = { characterStudioOpen = false },
            onSave = onSaveCharacter,
            onDelete = onDeleteCharacter
        )
    }
    if (backgroundDialogOpen) {
        AlertDialog(
            onDismissRequest = { backgroundDialogOpen = false },
            title = { Text("Origen y trasfondo del protagonista") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (story.characterBackground.isNotBlank()) {
                        Text("APORTADO POR TI", style = MaterialTheme.typography.labelMedium)
                        Text(story.characterBackground)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (storyMemory.protagonistBackground.isNotBlank()) {
                        Text("TRASFONDO DESCUBIERTO", style = MaterialTheme.typography.labelMedium)
                        Text(storyMemory.protagonistBackground)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (storyMemory.protagonistBackgroundUnknowns.isNotEmpty()) {
                        Text("AÚN DESCONOCIDO", style = MaterialTheme.typography.labelMedium)
                        storyMemory.protagonistBackgroundUnknowns.forEach { Text("• $it") }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (storyMemory.protagonistBackgroundHypotheses.isNotEmpty()) {
                        Text("HIPÓTESIS NO CONFIRMADAS", style = MaterialTheme.typography.labelMedium)
                        storyMemory.protagonistBackgroundHypotheses.forEach { Text("• $it") }
                    }
                    if (story.characterBackground.isBlank() && storyMemory.protagonistBackground.isBlank() &&
                        storyMemory.protagonistBackgroundUnknowns.isEmpty() && storyMemory.protagonistBackgroundHypotheses.isEmpty()) {
                        Text("El trasfondo todavía no se ha descubierto. El Narrador podrá desarrollarlo gradualmente durante la historia. Para archivar los cambios automáticamente, carga el Orquestador.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { backgroundDialogOpen = false }) { Text("Cerrar") }
            }
        )
    }
    if (diagnosticsDialogOpen) {
        AlertDialog(
            onDismissRequest = { diagnosticsDialogOpen = false },
            title = { Text("Diagnóstico de motores") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(notice, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Text("HISTORIAL DE ACTIVIDAD", style = MaterialTheme.typography.labelMedium)
                    if (activityLog.isEmpty()) {
                        Text("Todavía no hay eventos registrados.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        activityLog.asReversed().forEach { entry ->
                            Text(
                                "${android.text.format.DateFormat.format("dd/MM HH:mm:ss", entry.timestamp)} · ${entry.event}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            if (entry.details.isNotBlank()) {
                                Text(entry.details, style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { copyToClipboard("Informe técnico", diagnosticReport) },
                            enabled = diagnosticReport.isNotBlank()
                        ) { Text("Copiar informe") }
                        TextButton(
                            onClick = { copyToClipboard("Historial de actividad", activityLog.joinToString("\n") { "${it.timestamp} · ${it.event} · ${it.details}" }) },
                            enabled = activityLog.isNotEmpty()
                        ) { Text("Copiar actividad") }
                    }
                    Text(
                        "La auditoría puede contener diálogos, memoria privada y datos de selección. No se guarda en el informe; solo se copia si lo solicitas.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { copyToClipboard("Prompt y consulta de recuperación", promptSnapshot) },
                            enabled = promptSnapshot.isNotBlank()
                        ) { Text("Copiar auditoría del prompt") }
                        TextButton(onClick = { diagnosticsDialogOpen = false }) { Text("Cerrar") }
                    }
                }
            }
        )
    }
    deleteTarget?.let { (messageId, message) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar mensaje") },
            text = { Text("¿Qué quieres eliminar? Puedes borrar solo este mensaje o también todo lo que viene después para rehacer la historia desde aquí.") },
            confirmButton = {
                Column {
                    TextButton(onClick = {
                        onDeleteMessage(messageId, false)
                        deleteTarget = null
                    }) { Text("Solo este mensaje") }
                    TextButton(onClick = {
                        onDeleteMessage(messageId, true)
                        deleteTarget = null
                    }) { Text("Este y los posteriores") }
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun ModelDownloadRow(
    title: String,
    description: String,
    installed: Boolean,
    downloading: Boolean,
    progress: Float,
    enabled: Boolean,
    onDownload: () -> Unit
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            if (installed) {
                Text("✓ Instalado y detectado", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            } else {
                Button(onClick = onDownload, enabled = enabled && !downloading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (downloading) "Descargando…" else "Descargar e instalar")
                }
                if (downloading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(progress * 100).toInt()} %", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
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


/** Encodes structured chat messages for the native GGUF chat-template adapter. */
private fun encodeStructuredChatPrompt(systemPrompt: String, messages: List<Pair<String, String>>): String {
    fun encode(value: String): String = android.util.Base64.encodeToString(
        value.toByteArray(Charsets.UTF_8),
        android.util.Base64.NO_WRAP
    )
    return buildString {
        append("HYBRID_CHAT_V1\n")
        append(encode(systemPrompt)).append('\n')
        append(messages.size).append('\n')
        messages.forEach { (role, content) ->
            append(if (role == "assistant") "assistant" else "user").append('\n')
            append(encode(content)).append('\n')
        }
    }
}

private fun countLiteralNewlineMarkers(text: String): Int =
    Regex("""\n""").findAll(text).count()

private fun countSharedNgrams(first: String, second: String, size: Int): Int {
    fun ngrams(value: String): Set<String> {
        val words = Regex("""[\p{L}\p{N}]+""")
            .findAll(value.lowercase())
            .map { it.value }
            .toList()
        if (words.size < size) return emptySet()
        return (0..(words.size - size))
            .map { start -> words.subList(start, start + size).joinToString(" ") }
            .toSet()
    }
    val firstNgrams = ngrams(first)
    if (firstNgrams.isEmpty()) return 0
    return ngrams(second).count { it in firstNgrams }
}

private fun findRepeatedNgramPositions(text: String): String {
    val words = Regex("""[\p{L}\p{N}]+""")
        .findAll(text.lowercase())
        .map { it.value }
        .toList()
    val summaries = (10 downTo 6).mapNotNull { size ->
        if (words.size < size * 2) return@mapNotNull null
        val positions = mutableMapOf<String, MutableList<Int>>()
        for (start in 0..(words.size - size)) {
            val phraseKey = words.subList(start, start + size).joinToString(" ")
            positions.getOrPut(phraseKey) { mutableListOf() }.add(start + 1)
        }
        val repeated = positions.values.filter { it.size > 1 }
        if (repeated.isEmpty()) null else {
            val locations = repeated.take(3).joinToString("; ") { group ->
                group.take(4).joinToString("/")
            }
            "$size palabras: ${repeated.size} grupos ($locations)"
        }
    }
    return summaries.joinToString("; ").ifBlank { "ninguna detectada" }
}

private fun countSharedSentences(previous: String, current: String): Int {
    fun sentences(value: String): Set<String> = value
        .split(Regex("[.!?\n]+"))
        .map { it.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim() }
        .filter { it.length >= 24 }
        .toSet()
    val previousSentences = sentences(previous)
    if (previousSentences.isEmpty()) return 0
    return sentences(current).count { it in previousSentences }
}

private fun calculateNgramNoveltyPercent(current: String, previous: String, size: Int): Int {
    fun ngrams(value: String): Set<String> {
        val words = Regex("""[\p{L}\p{N}]+""").findAll(value.lowercase()).map { it.value }.toList()
        if (words.size < size) return emptySet()
        return (0..(words.size - size)).map { words.subList(it, it + size).joinToString(" ") }.toSet()
    }
    val currentNgrams = ngrams(current)
    if (currentNgrams.isEmpty()) return 100
    val previousNgrams = ngrams(previous)
    val newCount = currentNgrams.count { it !in previousNgrams }
    return ((newCount * 100.0) / currentNgrams.size).toInt()
}
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "$bytes bytes"
}
