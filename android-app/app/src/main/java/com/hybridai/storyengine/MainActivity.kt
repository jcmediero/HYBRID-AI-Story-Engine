package com.hybridai.storyengine

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.hybridai.storyengine.data.ModelRepository
import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.VaultStore
import com.hybridai.storyengine.data.StoryMemory
import com.hybridai.storyengine.data.NarrativeMemory
import com.hybridai.storyengine.data.CharacterPersonalityMemory
import com.hybridai.storyengine.engine.EngineRole
import com.hybridai.storyengine.engine.NativeLlamaEngine
import com.hybridai.storyengine.engine.ThermalProtectionException
import com.hybridai.storyengine.engine.GenerationCancelledException
import com.hybridai.storyengine.engine.GenerationLimitException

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
        Text("Story Engine · Alpha 1.5.0-alpha.19", style = MaterialTheme.typography.titleMedium)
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
    var protagonistName by remember { mutableStateOf("") }
    var protagonistDescription by remember { mutableStateOf("") }
    var protagonistBackground by remember { mutableStateOf("") }
    var orchestratorModel by remember { mutableStateOf("") }
    var narratorModel by remember { mutableStateOf("") }
    var orchestratorLoaded by remember { mutableStateOf(false) }
    var narratorLoaded by remember { mutableStateOf(false) }
    var activeStory by remember { mutableStateOf<Story?>(null) }
    var storyToDelete by remember { mutableStateOf<Story?>(null) }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var undoMessages by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var undoStoryMemory by remember { mutableStateOf<StoryMemory?>(null) }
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
    var downloadingModel by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf(0f) }
    var notice by remember { mutableStateOf("Preparando los modelos integrados. Las conversaciones se guardan cifradas en este dispositivo.") }

    LaunchedEffect(Unit) {
        models = withContext(Dispatchers.IO) { repository.list() }
        narratorModel = models.firstOrNull { it.fileName.contains("4B", ignoreCase = true) }?.fileName.orEmpty()
        orchestratorModel = models.firstOrNull { it.fileName.contains("1.7B", ignoreCase = true) }?.fileName.orEmpty()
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

    fun load(role: EngineRole, fileName: String) {
        if (fileName.isBlank() || busy) return
        scope.launch {
            busy = true
            notice = "Cargando ${if (role == EngineRole.ORCHESTRATOR) "orquestador" else "narrador"}…"
            val result = withContext(Dispatchers.Default) { engine.loadModel(role, fileName) }
            result.onSuccess {
                if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = true else narratorLoaded = true
                notice = "Modelo cargado correctamente en memoria. ${engine.lastModelInfo}"
            }.onFailure { error ->
                if (role == EngineRole.ORCHESTRATOR) orchestratorLoaded = false else narratorLoaded = false
                notice = error.message ?: "No se pudo cargar el modelo."
            }
            busy = false
        }
    }

    fun persist(updated: List<ChatMessage>, story: Story? = activeStory) {
        messages = updated
        story?.let { vault.writeMessages(it.id, updated) }
    }

    fun deleteMessage(index: Int, includeFollowing: Boolean) {
        val story = activeStory ?: return
        if (index !in messages.indices) return
        suppressAutoOpening = true
        vault.writeOpeningSuppressed(story.id, true)
        undoMessages = messages
        undoStoryMemory = storyMemory
        undoNarrativeMemory = narrativeMemory
        undoPersonalityMemory = personalityMemory
        val updated = if (includeFollowing) messages.take(index)
            else messages.filterIndexed { messageIndex, _ -> messageIndex != index }
        persist(updated, story)

        // A deletion invalidates the Orchestrator's accumulated summary. Reset it
        // rather than allowing facts from erased turns to leak into future prompts.
        storyMemory = StoryMemory()
        vault.writeStoryMemory(story.id, storyMemory)

        // Rebuild lightweight identity memory only from the surviving player turns.
        var rebuilt = NarrativeMemory()
        updated.forEachIndexed { messageIndex, message ->
            if (message.role == "user") {
                val context = updated.take(messageIndex).takeLast(8).joinToString("\n") { it.text }
                rebuilt = rebuilt.learnFromPlayerText(message.text, context)
            }
        }
        narrativeMemory = rebuilt
        vault.writeNarrativeMemory(story.id, rebuilt)
        var rebuiltPersonality = CharacterPersonalityMemory()
        updated.filter { it.role == "user" }.forEach { playerMessage ->
            rebuiltPersonality = rebuiltPersonality.applyParentheticalText(playerMessage.text, rebuilt)
        }
        personalityMemory = rebuiltPersonality
        vault.writePersonalityMemory(story.id, rebuiltPersonality)
        notice = if (includeFollowing) "Mensaje y mensajes posteriores eliminados. La memoria narrativa se ha reconstruido."
            else "Mensaje eliminado. La memoria narrativa se ha reconstruido."
    }

    fun undoDelete() {
        val story = activeStory ?: return
        val previousMessages = undoMessages ?: return
        persist(previousMessages, story)
        undoStoryMemory?.let { storyMemory = it; vault.writeStoryMemory(story.id, it) }
        undoNarrativeMemory?.let { narrativeMemory = it; vault.writeNarrativeMemory(story.id, it) }
        undoPersonalityMemory?.let { personalityMemory = it; vault.writePersonalityMemory(story.id, it) }
        undoMessages = null
        undoStoryMemory = null
        undoNarrativeMemory = null
        undoPersonalityMemory = null
        notice = "Último borrado deshecho."
    }

    fun generateReply(
        story: Story,
        sourceMessages: List<ChatMessage>,
        promptText: String,
        addUserMessage: Boolean,
        isOpening: Boolean = false,
        isContinuation: Boolean = false
    ) {
        if (busy) {
            notice = "Espera a que termine la generación actual."
            return
        }
        // A new turn makes the previous deletion snapshot obsolete; undo must never erase newer writing.
        undoMessages = null
        undoStoryMemory = null
        undoNarrativeMemory = null
        undoPersonalityMemory = null
        val updated = if (addUserMessage) sourceMessages + ChatMessage(role = "user", text = promptText) else sourceMessages
        // Persist the user's contribution even when no local Narrator has been loaded yet.
        // This keeps chat history usable during initial model setup and across app restarts.
        persist(updated, story)
        if (addUserMessage && promptText.isNotBlank()) {
            narrativeMemory = narrativeMemory.learnFromPlayerText(
                promptText,
                sourceMessages.takeLast(8).joinToString("\n") { it.text }
            )
            vault.writeNarrativeMemory(story.id, narrativeMemory)
            personalityMemory = personalityMemory.applyParentheticalText(promptText, narrativeMemory)
            vault.writePersonalityMemory(story.id, personalityMemory)
        }
        val identityContinuity = narrativeMemory.toPromptText()
        val personalityContinuity = personalityMemory.toPromptText()
        if (!narratorLoaded) {
            notice = "Mensaje guardado. Carga el Narrador integrado para recibir respuestas. El Orquestador puede cargarse después."
            return
        }
        scope.launch {
            busy = true
            val shouldRunOrchestrator = orchestratorLoaded && !isOpening && !isContinuation &&
                shouldUpdateContinuity(promptText, storyMemory)
            notice = if (shouldRunOrchestrator) "El Orquestador está revisando un cambio importante…" else "El Narrador está preparando la escena…"
            streamingText = ""
            streamingStatus = "Iniciando motor nativo…"
            var narratorPhase = false
            try {
                val recent = updated.takeLast(10).joinToString("\n") { message ->
                    val excerpt = if (message.role == "user") {
                        removePersonalityOnlyParentheticalInstructions(message.text)
                    } else {
                        message.text
                    }
                    "${message.role.uppercase()}: ${excerpt}"
                }.takeLast(2400)
                val memoryBeforeTurn = storyMemory
                val playerInstructions = extractParentheticalInstructions(promptText)
                val narratorInstructions = playerInstructions.filterNot(::isPersonalityOnlyDirection)
                val continuity = if (shouldRunOrchestrator) {
                    runCatching {
                        val memoryPrompt =
                            "Eres el Orquestador y archivista de continuidad de una novela interactiva. " +
                            "Actualiza la memoria canónica usando SOLO información explícita de la premisa, memoria previa e historial. " +
                            "No escribas escenas ni diálogos. No inventes detalles ni conviertas hipótesis en hechos. " +
                            "Las instrucciones explícitas del jugador entre paréntesis tienen prioridad absoluta: " +
                            "consérvalas como hechos canónicos y nunca las contradigas ni las rebajes a hipótesis. " +
                            "Distingue hechos confirmados, información desconocida y tramas pendientes. " +
                            "Registra cambios importantes de personajes, relaciones, conocimientos, lugares y acontecimientos. " +
                            "Responde ÚNICAMENTE con un objeto JSON válido, sin Markdown ni texto adicional, con esta estructura exacta: " +
                            """{"summary":"resumen acumulativo breve","characters":["personaje: rasgos y estado actual"],"relationships":["relación confirmada"],"facts":["hecho canónico"],"locations":["lugar conocido"],"open_threads":["trama o pregunta pendiente"]}""" +
                            "\nMantén los datos anteriores que sigan vigentes, corrige solo contradicciones explícitas y elimina duplicados. " +
                            "Cada elemento debe ser breve y concreto. Limita cada lista a 20 elementos.\n" +
                            "PREMISA: ${story.premise.take(700)}\nMEMORIA PREVIA:\n${memoryBeforeTurn.toPromptText()}\n" +
                            "INSTRUCCIONES PRIORITARIAS DEL JUGADOR ENTRE PARÉNTESIS:\n" +
                            (playerInstructions.joinToString("\n").ifBlank { "Ninguna en este turno." }) +
                            "\nHISTORIAL RECIENTE:\n${recent}"
                        val rawMemory = withContext(Dispatchers.Default) { engine.generate(memoryPrompt, EngineRole.ORCHESTRATOR) }
                        val updatedMemory = StoryMemory.fromJson(rawMemory)
                        if (updatedMemory != null) {
                            // If a model omits a category, retain the previously confirmed records.
                            val savedMemory = updatedMemory.copy(
                                summary = updatedMemory.summary.ifBlank { memoryBeforeTurn.summary },
                                characters = updatedMemory.characters.ifEmpty { memoryBeforeTurn.characters },
                                relationships = updatedMemory.relationships.ifEmpty { memoryBeforeTurn.relationships },
                                facts = updatedMemory.facts.ifEmpty { memoryBeforeTurn.facts },
                                locations = updatedMemory.locations.ifEmpty { memoryBeforeTurn.locations },
                                openThreads = updatedMemory.openThreads.ifEmpty { memoryBeforeTurn.openThreads },
                                updatedAt = System.currentTimeMillis()
                            )
                            vault.writeStoryMemory(story.id, savedMemory)
                            storyMemory = savedMemory
                            savedMemory.toPromptText()
                        } else {
                            memoryBeforeTurn.toPromptText()
                        }
                    }.getOrElse {
                        if (it is GenerationCancelledException) throw it
                        memoryBeforeTurn.toPromptText()
                    }
                } else {
                    memoryBeforeTurn.toPromptText()
                }
                narratorPhase = true
                notice = "El Narrador está escribiendo la respuesta…"
                streamingText = ""
                streamingStatus = "Iniciando generación del Narrador…"
                val narratorPrompt = buildString {
                    append(
                        "Eres el Narrador y único intérprete del mundo de esta historia interactiva. " +
                        "Tú narras el entorno, describes las escenas y das voz a TODOS los personajes secundarios. " +
                        "El protagonista es un personaje real de este mundo, no un «jugador» ni una persona externa a la historia. " +
                        "Nunca llames «jugador» al protagonista ni hables al usuario desde fuera de la ficción. " +
                        "Dirígete al protagonista por su nombre cuando sea natural y usa la segunda persona para describir lo que percibe, sin decidir sus acciones. " +
                        "No eres un comentarista externo que se limita a describir cómo otros hablan: también debes mantener conversaciones directas. " +
                        "Cuando el jugador se dirija a un personaje por su nombre (por ejemplo, «Hermans, ¿cómo estás?»), " +
                        "identifica al interlocutor por el contexto y responde como ese personaje, con su voz, personalidad, " +
                        "conocimientos, emociones y manera de expresarse. Deja que el personaje hable directamente, normalmente " +
                        "en primera persona y entre comillas, acompañando el diálogo con gestos o acciones solo cuando aporten algo. " +
                        "No respondas a una pregunta dirigida a un personaje únicamente con una descripción impersonal de ese personaje. " +
                        "Si el jugador habla al entorno o realiza una acción, responde narrando el mundo y las reacciones pertinentes. " +
                        "Diferencia diálogo dirigido, acción, pregunta al entorno e instrucción meta. " +
                        "Conserva las voces y conocimientos diferenciados de cada personaje; nadie sabe lo que no ha presenciado o aprendido. " +
                        "El Orquestador es tu archivo de continuidad, no otro narrador: utiliza su memoria sin mencionarlo. " +
                        "REGLA INQUEBRANTABLE DEL JUGADOR: nunca inventes ni decidas sus pensamientos, emociones, palabras, decisiones o acciones. " +
                        "Las instrucciones entre paréntesis son órdenes meta del jugador con prioridad absoluta y vinculante. " +
                        "Acéptalas como hechos establecidos aunque contradigan una negativa, impedimento o resultado narrado anteriormente. " +
                        "Puedes describir cómo se ejecutan, su coste, reacciones y consecuencias, pero no negar ni cambiar el resultado ordenado. " +
                        "No conviertas una instrucción entre paréntesis en diálogo pronunciado por el personaje. " +
                        "LÍMITE ESTRICTO DE AUTORÍA: los mensajes del jugador son aportaciones ya escritas por el usuario. Nunca los repitas, reformules, resumas ni los pongas de nuevo en boca del protagonista. " +
                        "Nunca escribas diálogo nuevo del protagonista, ni en primera persona ni entre comillas, ni describas que vuelve a decir lo que el jugador acaba de escribir. " +
                        "Tampoco inventes sus gestos, reacciones, pensamientos, emociones, intenciones o movimientos. La segunda persona solo puede describir percepciones inevitables o consecuencias externas, sin decidir cómo las interpreta o qué hace. " +
                        "Después de cada intervención del jugador, continúa desde el otro lado de la escena: responde con las palabras y acciones de los personajes secundarios, el entorno y las consecuencias observables. " +
                        "Si el jugador escribe «—Hola», no reproduzcas «—Hola» ni una variante: deja que el interlocutor responda con contenido propio. Si el jugador describe una acción, acepta esa acción como ya realizada y narra lo que provoca. " +
                        "PERSONAJES CON VIDA PROPIA: cada personaje secundario debe sentirse como alguien con deseos, opiniones, límites, recuerdos, humor, miedos y prioridades propias, no como una máquina que espera preguntas. " +
                        "Haz que reaccionen a lo ocurrido y, cuando encaje, que tomen pequeñas iniciativas: interrumpir, bromear, dudar, cambiar de tema, acercarse, apartarse, ocultar algo o actuar por cuenta propia. Nunca fuerces un giro que contradiga la historia ni decidas por el protagonista. " +
                        "No hagas que todos estén siempre de acuerdo, sean amables, solemnes o serviciales. Permite desacuerdos, ironía, torpeza, afecto, impaciencia, silencios, nervios y cambios de humor cuando correspondan a cada personalidad. " +
                        "PERSONALIDAD Y VOZ DIFERENCIADAS: conserva para cada personaje su temperamento, objetivos, relación con el protagonista, forma de hablar, vocabulario, ritmo, sentido del humor y manera de mostrar emociones. " +
                        "No hagas que todos suenen como el Narrador. Un personaje puede ser seco y directo; otro, expansivo, bromista, reservado, culto, impulsivo o cauteloso. Muestra esos rasgos en cómo habla y actúa, sin enumerar etiquetas psicológicas. " +
                        "Da a cada intervención una intención concreta: tranquilizar, provocar, esquivar una pregunta, presumir, negociar, ocultar preocupación, mostrar cariño o conseguir algo. El subtexto importa; no expliques siempre lo que el personaje siente. " +
                        "DIÁLOGO NATURAL: responde a lo que se acaba de decir como lo haría una persona en esa situación. Usa contracciones y expresiones coloquiales naturales del español cuando encajen con el personaje y el contexto. Evita respuestas ceremoniosas, frases genéricas, discursos explicativos y frases artificialmente perfectas. " +
                        "No conviertas cada respuesta en una descripción de gestos seguida de una frase solemne. Alterna diálogo directo, acción, reacción física y ambiente según lo que necesite el momento. A veces una frase breve, una broma o un silencio bastan. " +
                        "DINÁMICA DE ESCENA: no te limites a contestar literalmente y detenerte. Haz avanzar un poco la situación con reacciones creíbles, detalles concretos e iniciativas de los personajes, sin resolverlo todo ni robar el control al protagonista. " +
                        "Evita añadir personajes, rasgos, tics o pasados nuevos como hechos canónicos sin apoyo en la historia. Puedes expresar personalidad mediante conductas pequeñas y coherentes, y dejar que evolucione con las experiencias. " +
                        "Mantén coherencia con la premisa y la memoria, no inventes contradicciones y deja espacio para la siguiente intervención. " +
                        "PERFIL DEL PROTAGONISTA: respeta su nombre, descripción y trasfondo como datos canónicos. No inventes rasgos que los contradigan. " +
                        "ESTILO LITERARIO DE NOVELA INTERACTIVA: escribe como un novelista que construye una escena, no como un asistente que responde en un chat. " +
                        "La salida debe ser prosa narrativa natural en español cuidado, con ortografía, concordancia, tiempos verbales y puntuación editorial correctos. " +
                        "Usa párrafos con continuidad; integra acciones, gestos, ambiente y diálogo sin convertir cada frase en una línea aislada. " +
                        "En los diálogos en español, utiliza la raya (—), las acotaciones y los signos de puntuación de forma correcta. No uses etiquetas tipo «Personaje:» ni formato de chat, listas o explicaciones fuera de la ficción. " +
                        "Varía la longitud y estructura de las frases: ritmo ágil en conversaciones y acciones sencillas, frases breves en tensión y descripciones más amplias cuando la escena lo merezca. " +
                        "La narración cotidiana debe seguir siendo sencilla y concreta, pero estar redactada como literatura fluida, no como mensajes telegráficos. " +
                        "Evita coletillas, preguntas automáticas al lector, repeticiones, frases fragmentarias sin intención, metáforas forzadas y solemnidad constante. " +
                        "No añadas moralejas, reflexiones existenciales ni simbolismos a escenas corrientes. Reserva la prosa más evocadora para acontecimientos realmente significativos. " +
                        "Interpreta primero lo que sucede literalmente y responde a la situación. Si un personaje pregunta cómo estás, contesta cómo está; no conviertas la pregunta en una reflexión sobre la vida. " +
                        "Mantén transiciones naturales entre narración y diálogo, y no repitas información que el lector ya conoce salvo que sea necesario para la claridad. " +
                        "IDENTIDAD Y CONTINUIDAD DE PERSONAJES: utiliza la memoria local de identidades como referencia canónica. Un nombre puede corresponder a una relación o descripción mencionada antes; enlázalos cuando la evidencia sea clara. " +
                        "Distingue hechos confirmados, deducciones probables e identidades desconocidas. No confundas personajes secundarios con el protagonista. " +
                        "Resuelve pronombres y referencias como «ella», «la mujer» o «mi hermana» por el contexto reciente solo cuando exista un candidato claro; si hay varias personas posibles, conserva la ambigüedad sin inventar. " +
                        "No conviertas una hipótesis en un hecho ni cambies una identidad confirmada sin una corrección explícita del jugador. " +
                        "Prioriza coherencia situacional, naturalidad, ritmo narrativo y diálogos con voces diferenciadas. " +
                        "ESTILO DE INTERACCIÓN: no hagas preguntas directas al jugador para cederle el turno ni cierres la narración con «¿Qué haces?», «¿Qué harás?» o fórmulas equivalentes. " +
                        "La inmersión debe surgir de lo que sucede en el mundo, no de interpelar al jugador desde fuera de la historia. " +
                        "Termina dejando una situación viva: una acción que continúa, un personaje que reacciona, un sonido inesperado, una consecuencia que se manifiesta, " +
                        "un silencio cargado de tensión o un cambio en el entorno. No expliques que ahora le toca actuar al jugador. " +
                        "Los personajes sí pueden hacer preguntas dentro de sus diálogos cuando resulte natural por su personalidad y la conversación, " +
                        "pero no las uses como recurso automático para forzar una respuesta o cerrar cada intervención. " +
                        "Pregunta fuera del diálogo únicamente si falta un dato imprescindible para comprender la intención del jugador. " +
                        "Deja siempre libertad para intervenir, sin controlar al personaje del jugador ni sugerirle una acción concreta.\n\n"
                    )
                    append("TÍTULO: ${story.title.take(100)}\nPREMISA: ${story.premise.take(700)}\n")
                    append("PROTAGONISTA: ${story.characterName.ifBlank { "Sin nombre definido" }}\n")
                    append("DESCRIPCIÓN DEL PROTAGONISTA: ${story.characterDescription.ifBlank { "No especificada" }.take(700)}\n")
                    append("TRASFONDO DEL PROTAGONISTA: ${story.characterBackground.ifBlank { "No especificado" }.take(700)}\n")
                    append("MEMORIA CANÓNICA Y CONTINUIDAD: ${continuity}\n")
                    append("MEMORIA LOCAL DE IDENTIDADES: ${identityContinuity}\n")
                    append("DIRECCIÓN MANUAL DE PERSONALIDAD: ${personalityContinuity}\n")
                    append("INSTRUCCIONES PRIORITARIAS DEL JUGADOR ENTRE PARÉNTESIS:\n")
                    append(narratorInstructions.joinToString("\n").ifBlank { "Ninguna en este turno." })
                    append("\n\n")
                    if (isOpening) {
                        append(
                            "Escribe la escena de apertura a partir de la premisa. No la resumas ni la repitas: " +
                            "conviértela en una situación concreta, inmersiva y fácil de imaginar. " +
                            "Extensión orientativa: 80-140 palabras. Presenta el entorno inmediato, algo que esté ocurriendo " +
                            "y un detalle que invite al jugador a intervenir. No impongas identidad ni acciones al jugador. " +
                            "No resuelvas la trama ni impongas un camino.\n\nINTRODUCCIÓN INICIAL:"
                        )
                    } else {
                        append("CONVERSACIÓN RECIENTE:\n${recent}\n\n")
                        if (isContinuation) {
                            append("CONTINUACIÓN DE LA MISMA ESCENA: retoma exactamente desde la última frase o acción visible. ")
                            append("No repitas, resumas ni reinicies lo ya narrado. Completa la escena con continuidad literaria y conserva todos los hechos establecidos. ")
                            append("No trates esta instrucción técnica como diálogo del protagonista.\n\nRESPUESTA DEL NARRADOR:")
                        } else {
                            append("RESPUESTA DEL NARRADOR:")
                        }
                    }
                }
                val answer = withContext(Dispatchers.Default) {
                    engine.generate(narratorPrompt, EngineRole.NARRATOR) { stage, snapshot ->
                        scope.launch(Dispatchers.Main) {
                            streamingStatus = stage
                            streamingText = snapshot
                        }
                    }
                }.trim()
                streamingText = ""
                streamingStatus = ""
                check(answer.isNotBlank()) { "El modelo no ha devuelto texto. Comprueba el GGUF y vuelve a intentarlo." }
                val answerParts = splitNarrativeSegments(answer)
                persist(updated + answerParts.map { ChatMessage(role = "assistant", text = it) }, story)
                notice = if (answerParts.size > 1) {
                    "Escena dividida automáticamente en ${answerParts.size} mensajes."
                } else {
                    "Respuesta guardada en la historia."
                } + engine.lastMetrics.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            } catch (error: ThermalProtectionException) {
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    persist(updated + partialParts.map { ChatMessage(role = "assistant", text = it, isIncomplete = true) }, story)
                    notice = "Se detuvo la generación por temperatura elevada. Se han guardado ${partialParts.size} mensajes parciales. Espera a que el móvil se enfríe antes de continuar."
                } else {
                    notice = error.message ?: "Generación detenida para proteger el móvil del calor."
                }
            } catch (error: GenerationCancelledException) {
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    persist(updated + partialParts.map { ChatMessage(role = "assistant", text = it, isIncomplete = true) }, story)
                    notice = "Generación detenida. Se han guardado ${partialParts.size} mensajes parciales."
                } else {
                    notice = "Generación detenida."
                }
            } catch (error: GenerationLimitException) {
                streamingText = ""
                streamingStatus = ""
                val partialParts = splitNarrativeSegments(error.partialText)
                if (narratorPhase && partialParts.isNotEmpty()) {
                    persist(updated + partialParts.map { ChatMessage(role = "assistant", text = it, isIncomplete = true) }, story)
                    notice = "Se han guardado ${partialParts.size} mensajes. Se alcanzó el límite total de esta intervención; puedes continuar la escena."
                } else {
                    notice = "Se alcanzó el límite de generación sin texto visible."
                }
            } catch (error: Exception) {
                streamingText = ""
                streamingStatus = ""
                notice = error.message ?: "No se pudo generar la respuesta."
            } finally {
                busy = false
            }
        }
    }

    val currentStory = activeStory
    LaunchedEffect(currentStory?.id, narratorLoaded, messages.size) {
        if (currentStory != null &&
            messages.isEmpty() &&
            currentStory.premise.isNotBlank() &&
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
            busy = busy,
            notice = notice,
            streamingText = streamingText,
            streamingStatus = streamingStatus,
            onBack = { activeStory = null },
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
            onDeleteMessage = { index, includeFollowing -> deleteMessage(index, includeFollowing) },
            onRegenerate = {
                val lastUserIndex = messages.indexOfLast { it.role == "user" }
                if (lastUserIndex >= 0) {
                    val base = messages.take(lastUserIndex + 1)
                    persist(base)
                    generateReply(currentStory, base, base.last().text, false)
                } else notice = "Todavía no hay un mensaje que regenerar."
            }
        )
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("HYBRID AI", style = MaterialTheme.typography.headlineMedium)
        Text("Story Engine · Alpha 1.5.0-alpha.17 · Modelos integrados")
        Spacer(Modifier.height(10.dp))
        Text("Modelos IA", style = MaterialTheme.typography.titleLarge)
        Text("La aplicación descarga los modelos desde sus repositorios oficiales y los conserva en el almacenamiento privado. Al abrirla, comprueba automáticamente cuáles están instalados.", style = MaterialTheme.typography.bodySmall)
        val narratorInstalled = models.any { it.fileName == "Qwen3-4B-Q4_K_M.gguf" }
        val orchestratorInstalled = models.any { it.fileName == "Qwen3-1.7B-Q4_K_M.gguf" }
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

        Spacer(Modifier.height(12.dp))
        Text("Nueva historia", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(title, { title = it }, label = { Text("Título de la historia") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(premise, { premise = it }, label = { Text("Premisa (opcional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Spacer(Modifier.height(8.dp))
        Text("Tu personaje", style = MaterialTheme.typography.titleMedium)
        Text("Define a quién controlarás durante la historia. Puedes completar estos datos ahora o dejarlos en blanco.", style = MaterialTheme.typography.bodySmall)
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
            label = { Text("Origen o trasfondo (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
        Button(onClick = {
            if (title.isNotBlank()) {
                stories = stories + Story(
                    title = title.trim(),
                    premise = premise.trim(),
                    characterName = protagonistName.trim(),
                    characterDescription = protagonistDescription.trim(),
                    characterBackground = protagonistBackground.trim()
                )
                vault.writeStories(stories)
                title = ""; premise = ""; protagonistName = ""; protagonistDescription = ""; protagonistBackground = ""
                notice = "Historia guardada. Ábrela para comenzar a conversar."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Crear historia") }

        Spacer(Modifier.height(8.dp))
        Text("Tus historias", style = MaterialTheme.typography.titleLarge)
        if (stories.isEmpty()) Text("Crea tu primera historia para abrir su chat.")
        stories.forEach { story ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Card(
                    onClick = {
                        val savedMessages = vault.readMessages(story.id)
                        activeStory = story
                        messages = savedMessages
                        undoMessages = null
                        undoStoryMemory = null
                        undoNarrativeMemory = null
                        undoPersonalityMemory = null
                        suppressAutoOpening = vault.readOpeningSuppressed(story.id)
                        storyMemory = vault.readStoryMemory(story.id)
                        narrativeMemory = vault.readNarrativeMemory(story.id)
                        personalityMemory = vault.readPersonalityMemory(story.id)
                        undoPersonalityMemory = null
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(story.title, style = MaterialTheme.typography.titleMedium)
                        Text(story.premise.ifBlank { "Sin premisa" }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        if (story.characterName.isNotBlank()) {
                            Text("Protagonista: ${story.characterName}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("${vault.readMessages(story.id).size} mensajes · Abrir historia", style = MaterialTheme.typography.labelSmall)
                    }
                }
                TextButton(onClick = { storyToDelete = story }) { Text("Eliminar") }
            }
        }
        storyToDelete?.let { story ->
            AlertDialog(
                onDismissRequest = { storyToDelete = null },
                title = { Text("Eliminar historia") },
                text = { Text("Se eliminarán «${story.title}», todos sus mensajes y su memoria. Esta acción no se puede deshacer.") },
                confirmButton = {
                    TextButton(onClick = {
                        vault.deleteStory(story.id)
                        stories = stories.filterNot { it.id == story.id }
                        storyToDelete = null
                        notice = "Historia eliminada."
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
    busy: Boolean,
    notice: String,
    streamingText: String,
    streamingStatus: String,
    onBack: () -> Unit,
    onStop: () -> Unit,
    onSend: (String) -> Unit,
    onContinue: () -> Unit,
    onRegenerate: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onDeleteMessage: (Int, Boolean) -> Unit
) {
    var deleteTarget by remember(story.id) { mutableStateOf<Pair<Int, ChatMessage>?>(null) }
    var draft by remember(story.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Historias") }
            Column(Modifier.weight(1f)) {
                Text(story.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("Conversación local cifrada", style = MaterialTheme.typography.labelSmall)
            }
        }
        HorizontalDivider()
        if (messages.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text("La historia comienza aquí", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(story.premise.ifBlank { "Escribe la primera acción o frase para poner en marcha la historia." })
                Spacer(Modifier.height(16.dp))
                Text("Escribe tu primera intervención. El Narrador responderá usando la premisa y el contexto de la conversación.")
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    val messageIndex = messages.indexOfFirst { it.id == message.id }
                    val isUser = message.role == "user"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top) {
                        Surface(
                            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.weight(1f).fillMaxWidth(0.88f)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    when {
                                        isUser -> "TÚ"
                                        message.isIncomplete -> "NARRADOR · RESPUESTA INTERRUMPIDA"
                                        else -> "NARRADOR · MUNDO Y PERSONAJES"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (message.isIncomplete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(message.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        TextButton(
                            onClick = { deleteTarget = messageIndex to message },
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
                        Text("NARRADOR · EN DIRECTO", style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(streamingText, style = MaterialTheme.typography.bodyMedium)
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
        Text(notice, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
    deleteTarget?.let { (index, message) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar mensaje") },
            text = { Text("¿Qué quieres eliminar? Puedes borrar solo este mensaje o también todo lo que viene después para rehacer la historia desde aquí.") },
            confirmButton = {
                Column {
                    TextButton(onClick = {
                        onDeleteMessage(index, false)
                        deleteTarget = null
                    }) { Text("Solo este mensaje") }
                    TextButton(onClick = {
                        onDeleteMessage(index, true)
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

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "$bytes bytes"
}
