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
- CI run `49848654668` completado con éxito: pruebas JVM, build APK y subida de artifact.
- Artifact ZIP: 30,666,511 bytes; SHA256 `5776de2b070a23dcfe23319ec89f574402ff1110f494616ef7dc5aa305f4b443`.
- APK extraída: 30,666,371 bytes; SHA256 `80bc7b3361a6e845adbf97ef89b2c2adbeacf77b5d9aed8b6215e3e5d6d91d71`.
- ZIP/APK íntegros; siete bibliotecas ARM64 presentes, incluidos backend genérico e I8MM.
- Firma APK v2 inspeccionada manualmente; certificado SHA256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`, coincide con identidad persistente conocida.
- No se dispone de `apksigner`/`aapt` en el entorno: no se afirma verificación criptográfica completa ni lectura independiente del manifest binario. Configuración de Gradle declara package `com.hybridai.storyengine`, versionCode 85 y `1.5.0-alpha.69`.
- PR #88 draft, abierta y sin merge; `main` intacta.
- No validada todavía en dispositivo.
