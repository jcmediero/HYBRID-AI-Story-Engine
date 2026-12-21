package com.hybridai.storyengine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.StoryCharacterCatalog

/**
 * Lightweight, per-story character editor. It only edits encrypted catalog metadata:
 * it does not trigger inference, memory updates, image generation or file operations.
 */
@Composable
internal fun CharacterStudioDialog(
    story: Story,
    onDismiss: () -> Unit,
    onSave: (StoryCharacter) -> String?,
    onDelete: (String) -> Unit
) {
    var editorOpen by remember(story.id) { mutableStateOf(false) }
    var original by remember(story.id) { mutableStateOf<StoryCharacter?>(null) }
    var name by remember(story.id) { mutableStateOf("") }
    var aliases by remember(story.id) { mutableStateOf("") }
    var description by remember(story.id) { mutableStateOf("") }
    var background by remember(story.id) { mutableStateOf("") }
    var voice by remember(story.id) { mutableStateOf("") }
    var editorError by remember(story.id) { mutableStateOf("") }
    var deleteTarget by remember(story.id) { mutableStateOf<StoryCharacter?>(null) }

    fun beginEdit(character: StoryCharacter?) {
        original = character
        name = character?.name.orEmpty()
        aliases = character?.aliases?.joinToString(", ").orEmpty()
        description = character?.description.orEmpty()
        background = character?.background.orEmpty()
        voice = character?.voice.orEmpty()
        editorError = ""
        editorOpen = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Character Studio") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Personajes de «${story.title}». Sus fichas se guardan en esta historia y se incorporan al contexto narrativo cuando son relevantes para la escena.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = { beginEdit(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("＋ Crear personaje")
                }
                if (story.characters.isEmpty()) {
                    Text("Todavía no hay personajes registrados. Puedes añadirlos a medida que aparezcan en la historia.")
                } else {
                    story.characters.forEach { character ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(character.name, style = MaterialTheme.typography.titleMedium)
                                if (character.isProvisional) {
                                    Text(
                                        "Ficha provisional · revisa y guarda para confirmarla",
                                        color = MaterialTheme.colorScheme.tertiary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    if (character.discoveryEvidence.isNotBlank()) {
                                        Text(
                                            "Detectado en la historia: «${character.discoveryEvidence}»",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2
                                        )
                                    }
                                }
                                if (character.aliases.isNotEmpty()) {
                                    Text("Alias: ${character.aliases.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (character.description.isNotBlank()) {
                                    Text(character.description, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { beginEdit(character) }) { Text("Editar") }
                                    TextButton(onClick = { deleteTarget = character }) { Text("Eliminar") }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("El protagonista conserva su ficha independiente. No se mezcla con este catálogo.", style = MaterialTheme.typography.bodySmall)
                Text("Los retratos y las referencias visuales se incorporarán en una fase posterior.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )

    if (editorOpen) {
        AlertDialog(
            onDismissRequest = { editorOpen = false },
            title = { Text(if (original == null) "Nuevo personaje" else "Editar personaje") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(80) },
                        label = { Text("Nombre principal") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = aliases,
                        onValueChange = { aliases = it.take(400) },
                        label = { Text("Alias (separados por comas)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it.take(1200) },
                        label = { Text("Descripción y personalidad") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    OutlinedTextField(
                        value = voice,
                        onValueChange = { voice = it.take(700) },
                        label = { Text("Voz y forma de hablar (opcional)") },
                        supportingText = { Text("Describe ritmo, vocabulario, franqueza, humor y registro. Evita imponer muletillas o acentos.") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    OutlinedTextField(
                        value = background,
                        onValueChange = { background = it.take(2400) },
                        label = { Text("Trasfondo") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    if (editorError.isNotBlank()) {
                        Text(editorError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cleanName = name.trim()
                    val parsedAliases = aliases.split(',')
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinctBy { StoryCharacterCatalog.normalizeName(it) }
                    val candidate = original?.copy(
                        name = cleanName,
                        aliases = parsedAliases,
                        description = description.trim(),
                        background = background.trim(),
                        voice = voice.trim()
                    ) ?: StoryCharacterCatalog.create(
                        storyId = story.id,
                        name = cleanName,
                        description = description,
                        background = background,
                        voice = voice
                    )?.copy(aliases = parsedAliases)

                    if (candidate == null) {
                        editorError = "Escribe un nombre para el personaje."
                    } else {
                        val error = onSave(candidate)
                        if (error == null) editorOpen = false else editorError = error
                    }
                }, enabled = name.isNotBlank()) {
                    Text("Guardar personaje")
                }
            },
            dismissButton = {
                TextButton(onClick = { editorOpen = false }) { Text("Cancelar") }
            }
        )
    }

    deleteTarget?.let { character ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar personaje") },
            text = {
                Text("Se eliminará «${character.name}» del catálogo de esta historia. Los mensajes antiguos conservarán el nombre y el texto guardados.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(character.id)
                    deleteTarget = null
                }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") }
            }
        )
    }
}
