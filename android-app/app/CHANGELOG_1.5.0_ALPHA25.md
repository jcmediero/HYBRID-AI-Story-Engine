# Alpha 41: diagnóstico separado por motor

- Captura y muestra por separado la información del modelo y las métricas de inferencia del Narrador.
- Cuando interviene el Orquestador, captura y muestra también su modelo y sus métricas después de su propia generación.
- Mantiene intactos los prompts, las condiciones de activación del Orquestador, los parámetros de inferencia, el perfil térmico y la gestión de caché KV.
- Permite identificar qué motor ha generado cada bloque de métricas sin confundir los datos del último motor ejecutado.

## Validación pendiente

Compilar APK arm64 y comprobar en una conversación normal que aparecen las métricas del Narrador y, cuando se actualiza la continuidad, las del Orquestador por separado. Confirmar que el comportamiento narrativo y la temperatura no cambian.
