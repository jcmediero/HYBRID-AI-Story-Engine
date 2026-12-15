# Alpha 43: diagnóstico real de ejecución y panel desplazable

- Registra si el Orquestador se ha iniciado, completado, detenido, interrumpido por protección térmica o ha fallado.
- Cuando no se ejecuta, muestra el motivo: modelo no cargado, apertura inicial, continuación manual o turno sin cambios de continuidad que archivar.
- Conserva las métricas y el modelo asociado al rol del Orquestador en el mismo bloque de diagnóstico.
- Añade un panel de diagnóstico completo con desplazamiento vertical para consultar el texto sin ocupar permanentemente el espacio del chat.
- En el chat se muestra solo un resumen compacto y un botón para abrir el diagnóstico completo.
- No modifica prompts, inferencia nativa, caché KV, hilos, batch, micro-batch, sampling ni protección térmica.

## Validación pendiente

Compilar APK arm64. Probar un turno que active el Orquestador y otro que no deba activarlo. Confirmar que el diagnóstico indique COMPLETADO o el motivo exacto de NO EJECUTADO y que el panel permita desplazarse hasta el final sin tapar la conversación.
