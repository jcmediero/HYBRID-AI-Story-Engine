# HYBRID AI Story Engine · Alpha 1.5.0-alpha.44

## Alpha59 · Relevo seguro entre Narrador y Orquestador

- Se comprueba primero si el Narrador está ocupado. Un intento de envío durante la generación ya no puede cancelar accidentalmente el motor nativo por una bandera obsoleta del Orquestador.
- Una nueva intervención invalida el identificador del trabajo anterior antes de solicitar la cancelación del Orquestador.
- Se sustituye el contador Compose compartido con tareas de inferencia por un identificador de turno atómico y seguro entre hilos.
- El Orquestador conserva la política de una única tarea pendiente por historia: las intervenciones nuevas tienen prioridad y el historial persistido permite reconstruir la actualización pendiente.
- Se añaden pruebas JVM para prioridad del Narrador, invalidación de turnos antiguos y decisión de cancelación.

## Protección de rendimiento

- No se añaden inferencias, modelos, hilos ni tareas periódicas.
- No se cambia el prompt, sampling, KV cache, cuantización ni parámetros del Narrador.
- El cambio solo afecta al control de concurrencia y al relevo entre tareas ya existentes.
- La reducción de esperas o interrupciones debe confirmarse con mediciones en el dispositivo.
