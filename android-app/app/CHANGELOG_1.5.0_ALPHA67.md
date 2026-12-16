# Alpha67 · Validación atómica de propuestas del Orquestador

## Cambios
- Las propuestas de evolución de personalidad solo se procesan cuando la respuesta completa del Orquestador supera la validación estricta de memoria.
- Una respuesta vacía, truncada o mal formada ya no puede guardar propuestas parciales de personalidad mientras la continuidad canónica queda pendiente.
- Se conserva el comportamiento de recuperación: el cursor solo avanza tras validar y confirmar la persistencia de la memoria.
- Actualiza la versión visible y el versionCode a Alpha67.

## Garantías
- No cambia el prompt, el modelo, la inferencia nativa, el TTFT, la KV cache, el sampling, los hilos, el batch, la cuantización ni la política térmica.
- No añade trabajo a la ruta crítica del Narrador.
- La validación estricta existente de StoryMemory se reutiliza sin duplicar parsers.

## Validación pendiente
- CI: pruebas JVM y APK.
- Revisión final de firma APK persistente antes de cualquier entrega instalable.
