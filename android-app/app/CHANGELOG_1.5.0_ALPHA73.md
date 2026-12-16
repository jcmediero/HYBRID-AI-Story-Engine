# HYBRID AI Story Engine · Alpha73

## Objetivo: repetición segura de lotes de memoria

Alpha73 refuerza la idempotencia de los merges de memoria para que una repetición del mismo lote, necesaria después de una persistencia no confirmada o una recuperación interrumpida, no duplique hechos ni bloques.

### Cambios
- Añade pruebas de regresión para repetir un mismo lote de memoria canónica.
- Comprueba que personajes, hechos y tramas no se duplican al volver a aplicar el mismo resultado del Orquestador.
- Comprueba que una evidencia de trasfondo repetida no se concatena de nuevo.
- Añade pruebas de repetición de memoria segmentada, verificando que los bloques existentes conservan identidad y timestamp si su contenido no cambia.
- Comprueba que la proyección de memoria legacy usa IDs estables y no crea bloques duplicados al reconstruirse.

### Límites
- No cambia el algoritmo de merge en producción: las pruebas fijan el comportamiento actual y detectan regresiones.
- No añade inferencias, reintentos automáticos, timers ni servicios.
- No modifica el Narrador, prompts, sampling, KV cache, cuantización, backend nativo, hilos ni política térmica.
- No se afirma que esto simule un fallo real de SharedPreferences; es cobertura determinista de la propiedad idempotente del merge.

### Validación
Pendiente de CI y revisión del APK. No validado en dispositivo.
