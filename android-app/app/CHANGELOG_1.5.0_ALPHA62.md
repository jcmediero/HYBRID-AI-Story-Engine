# HYBRID AI Story Engine · Alpha 62

## Memoria persistente y continuidad de escena

- Reanuda automáticamente un lote pendiente del Orquestador al reabrir una historia, o al cargar el modelo del Orquestador.
- Detecta mensajes no procesados comparando la secuencia del historial con el cursor persistido, incluso si el proceso se cerró antes de escribir la marca de pendiente.
- Mantiene la cola y el cursor por historia. Solo avanza el cursor después de una confirmación de memoria válida y persistida.
- Carga recuerdos, bloques segmentados, narrativa y personalidad como una instantánea coherente bajo el mismo bloqueo usado por los commits del Orquestador.
- Serializa escrituras directas de memoria para evitar mezclas entre instantáneas y actualizaciones.
- Confirma en disco la respuesta completa del Narrador antes de liberar el turno.
- Extrae la fusión incremental de memoria a un componente puro compartido por los turnos normales y la recuperación tras reinicio.
- Comparte un único contrato JSON estricto para el Orquestador en ambos caminos.
- NarratorCoreRules v5: las acciones transitorias, como abrazos o apretones de manos, deben evolucionar y finalizar naturalmente; no se repiten indefinidamente. Evita volver a presentar como novedad el escenario o hechos ya establecidos.

## Rendimiento y seguridad

- La recuperación se limita a un lote pequeño y se ejecuta solo si el Orquestador está cargado y libre.
- El Narrador no espera a la recuperación; un nuevo turno puede cancelarla y dejar el trabajo pendiente.
- No se modifican inferencia, KV cache, sampling, cuantización, hilos, batch sizes ni umbrales térmicos.
- Se conserva la compatibilidad con el formato de memoria y las historias existentes.
