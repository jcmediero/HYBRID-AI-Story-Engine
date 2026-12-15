# Alpha 42: diagnóstico de modelo por motor

- Conserva la información del modelo cargado separada por rol (Narrador y Orquestador).
- Los avisos de carga y los bloques de diagnóstico consultan el modelo correspondiente al motor que se está midiendo.
- Al descargar un motor, elimina también su información de diagnóstico para evitar mostrar datos obsoletos.
- Mantiene intactos los parámetros de inferencia, prompts, gestión KV, hilos, batch, micro-batch y protección térmica.

## Validación pendiente

Compilar APK arm64 y comprobar en una historia que el bloque Narrador identifica el GGUF del Narrador y el bloque Orquestador identifica el GGUF del Orquestador, tanto con Q4_K_M como con Q4_0.
