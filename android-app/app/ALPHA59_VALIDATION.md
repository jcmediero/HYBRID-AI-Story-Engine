# Alpha59 · Validación

## Pruebas automatizadas
- Un turno nuevo invalida el identificador del trabajo anterior.
- El identificador del turno actual permanece válido hasta la siguiente intervención.
- Una tarea de Orquestador obsoleta no puede cancelar una generación del Narrador.
- El Narrador inactivo puede preemptar una tarea activa del Orquestador.
- No se solicita cancelación cuando el Orquestador no está activo.
- Suite JVM completa y build arm64 deben pasar en CI.

## Revisión de concurrencia
- El control de Narrador ocupado ocurre antes de cualquier cancelación nativa.
- El identificador nuevo se publica antes de cancelar el trabajo anterior.
- La comprobación de vigencia usa AtomicLong y no lee estado Compose desde el hilo de inferencia.
- Las actualizaciones pendientes continúan persistidas en la bóveda cifrada.
- El Orquestador no ejecuta tareas simultáneas ni se introduce trabajo periódico.

## No regresión
- No modificar la ruta de inferencia del Narrador, sampling, cuantización, KV cache ni plantillas.
- TTFT, latencia de relevo, temperatura y consumo requieren medición física.
