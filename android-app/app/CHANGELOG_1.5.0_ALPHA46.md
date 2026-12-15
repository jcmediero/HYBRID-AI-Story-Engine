# HYBRID AI Story Engine · Alpha46

## Recuperación persistente del Orquestador

- Añade secuencia monotónica por historia a cada mensaje.
- Migra historiales legacy preservando el orden almacenado.
- Conserva las secuencias en operaciones de edición y deshacer; el contador no retrocede.
- Recupera backlog antiguo en lotes acotados y añade contexto reciente independiente.
- Guarda el cursor junto a los documentos de memoria y el estado pending en una sola transacción.
- Invalida tickets antiguos y reinicia el cursor cuando se modifica el historial.
- Excluye respuestas incompletas del Narrador del contexto canónico.

## Rendimiento y alcance

- El planificador es puro y no crea hilos ni tareas.
- El trabajo del Orquestador sigue después de persistir y desbloquear la respuesta del Narrador.
- No se modifican inferencia nativa, sampling, KV cache, cuantización ni parámetros del Narrador.
- Validación CI y pruebas de regresión pendientes.
