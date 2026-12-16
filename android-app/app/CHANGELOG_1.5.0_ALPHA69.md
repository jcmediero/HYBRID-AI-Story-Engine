# Alpha69 · Protección contra arranques obsoletos del Orquestador

## Cambios
- Añade una compuerta final antes de iniciar inferencia del Orquestador: el turno debe seguir vigente, el Narrador debe estar libre, no debe haber una mutación del historial y no puede existir otro Orquestador activo.
- Comprueba la vigencia tras leer snapshots y tras operaciones suspendibles de preparación de recuperación.
- Aplica la misma protección tanto a la recuperación al reabrir/cargar una historia como al trabajo de fondo posterior a un turno normal.
- Evita que una tarea antigua, cuyo trabajo de preparación termina tarde, arranque inferencia y compita con un nuevo turno del Narrador.

## Garantías
- No cambia parámetros de inferencia, modelos, prompts, KV cache, sampling, hilos, batch/microbatch, cuantización, backend ni política térmica.
- No introduce trabajo adicional en la ruta crítica del primer token del Narrador.
- Si una tarea queda obsoleta, la memoria continúa pendiente y el cursor no avanza.

## Pruebas añadidas
- Turno obsoleto rechazado.
- Narrador ocupado rechaza el inicio.
- Mutación de historial rechaza el inicio.
- Inicio duplicado rechazado.
- Turno vigente e inactivo puede iniciar el Orquestador.

## Validación
Pendiente de CI, revisión del diff y verificación del APK/firma persistente.
