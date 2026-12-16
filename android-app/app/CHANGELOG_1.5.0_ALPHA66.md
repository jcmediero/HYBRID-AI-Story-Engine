# Alpha66 · Diagnóstico de memoria disponible

## Cambios
- Captura `ActivityManager.MemoryInfo` inmediatamente antes de cada carga de modelo.
- Registra memoria disponible, memoria total, umbral del sistema y estado `lowMemory`.
- La captura se realiza después de liberar el modelo anterior del mismo rol y antes de reservar el nuevo modelo nativo.
- Mantiene separada la RAM total del dispositivo (capacidad) de la RAM disponible en ese instante (presión de memoria).
- Añade pruebas JVM para formato, valores negativos y distinción entre memoria disponible y total.

## Garantías
- Diagnóstico únicamente: no cambia tamaño de contexto, hilos, batch, microbatch, cuantización, CPU_REPACK, backend, KV cache ni política térmica.
- No consulta memoria en cada turno ni en la ruta crítica del primer token.
- No modifica el comportamiento del Narrador ni el scheduling del Orquestador.
- Se corrige la etiqueta visible de versión en la pantalla de desbloqueo.

## Validación pendiente
- CI: tests JVM y build de APK.
- Dispositivo: comprobar que ambos roles muestran sus propias capturas de memoria y que la carga y generación siguen funcionando.
