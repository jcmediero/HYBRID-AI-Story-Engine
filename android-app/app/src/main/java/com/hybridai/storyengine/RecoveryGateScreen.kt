package com.hybridai.storyengine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hybridai.storyengine.data.StoryIndexVaultInspection
import com.hybridai.storyengine.data.StoryIndexRecordStatus

@Composable
internal fun RecoveryGateScreen(
    inspection: StoryIndexVaultInspection,
    exportInProgress: Boolean,
    onExport: () -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onLock: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Inspección de la bóveda", style = MaterialTheme.typography.headlineSmall)
        Text("La comprobación se ha realizado antes de abrir la lista de historias y no ha modificado la bóveda.")

        when (inspection) {
            StoryIndexVaultInspection.Missing -> {
                Text("No existe un índice de historias que necesite recuperación.")
            }
            is StoryIndexVaultInspection.Scanned -> {
                val report = inspection.report
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Resumen del índice", style = MaterialTheme.typography.titleMedium)
                        Text("Registros válidos: ${report.validCount}")
                        Text("Necesitan un ID estable: ${report.needsIdMigrationCount}")
                        Text("Inválidos: ${report.invalidCount}")
                        Text("IDs duplicados: ${report.duplicateIdCount}")
                        Text("Con problemas de esquema o contenido: ${report.schemaInvalidCount}")
                    }
                }
                Text("Hallazgos por registro", style = MaterialTheme.typography.titleMedium)
                val findings = report.records.filter { it.findings.isNotEmpty() }
                if (findings.isEmpty()) {
                    Text("No se han detectado problemas en los registros.")
                } else {
                    findings.forEach { record ->
                        Text(
                            "Registro ${record.index + 1}: ${record.status.name}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            record.findings.sortedBy { it.ordinal }.joinToString(" · ") { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    "Exportar genera un informe legible de metadatos y personajes. No conserva conversaciones ni memorias y no sirve para restaurar una historia completa.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onExport,
                    enabled = !exportInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (exportInProgress) "Preparando exportación…" else "Exportar inspección")
                }
                OutlinedButton(
                    onClick = onContinue,
                    enabled = !exportInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (report.needsIdMigrationCount > 0) "Continuar y confirmar migración"
                        else "Intentar abrir historias"
                    )
                }
                Text(
                    if (report.needsIdMigrationCount > 0) {
                        "Al continuar, el lector normal podrá migrar los IDs antiguos que falten tras una confirmación adicional. Si también hay registros inválidos o duplicados, la lectura podría fallar sin completar la migración."
                    } else {
                        "Al continuar se intentará abrir la lista normal. Si hay registros inválidos o duplicados, podría no abrirse. La inspección por sí sola no ha cambiado nada."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            is StoryIndexVaultInspection.Unreadable -> {
                Text(
                    when (inspection.reason) {
                        StoryIndexVaultInspection.UnreadableReason.STORED_VALUE_TYPE ->
                            "El valor guardado del índice tiene un tipo inesperado."
                        StoryIndexVaultInspection.UnreadableReason.KEY_UNAVAILABLE ->
                            "No se ha podido acceder a la clave de cifrado existente."
                        StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB ->
                            "No se ha podido autenticar o descifrar el índice cifrado."
                        StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT ->
                            "El contenido descifrado no es un documento JSON válido."
                        StoryIndexVaultInspection.UnreadableReason.RECORD_SCAN ->
                            "No se ha podido inspeccionar de forma segura el contenido del índice."
                    }
                )
                Text("Por seguridad, no se abrirá la lista normal ni se ofrecerá una exportación parcial. El valor cifrado original permanece intacto.")
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Reintentar inspección") }
            }
        }
        OutlinedButton(
            onClick = onLock,
            enabled = !exportInProgress,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Volver a bloquear la aplicación")
        }
    }
}
