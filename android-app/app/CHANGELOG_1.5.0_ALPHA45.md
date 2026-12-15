# HYBRID AI Story Engine · Alpha 1.5.0-alpha.45

## Alpha60 · Persistencia latest-wins del Orquestador

- Cada actualización de memoria obtiene un identificador de generación monotónico por historia.
- Las tareas antiguas no pueden borrar ni reactivar el indicador pendiente de una generación más reciente.
- La bóveda conserva compatibilidad con el indicador pendiente de versiones anteriores.
- La escritura de memoria principal, memoria segmentada, propuestas de personalidad y limpieza del estado pendiente se agrupan en una única transacción de SharedPreferences.
- La persistencia crítica usa commit en Dispatchers.IO, fuera del hilo de interfaz.
- Si el Orquestador se cancela, se aplaza por temperatura o falla, la actualización permanece pendiente para recuperarse desde el historial persistido.
- Al eliminar una historia también se elimina su generación de actualización.

## Protección de rendimiento

- El Narrador sigue liberando el compositor antes de iniciar el Orquestador.
- No se añaden modelos, inferencias, hilos ni tareas periódicas.
- No se modifica la inferencia nativa, sampling, cuantización, KV cache ni parámetros del Narrador.
- La escritura de metadatos de cola y los commits de memoria se ejecutan en Dispatchers.IO.
- La validación de TTFT, latencia y temperatura real requiere el dispositivo físico.
