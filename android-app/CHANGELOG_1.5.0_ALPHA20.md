# HYBRID AI Story Engine 1.5.0-alpha.20

## Cambios
- Procesamiento del prompt en bloques de hasta 256 tokens para evitar un único prefill masivo.
- Progreso visible entre bloques durante el prefill.
- Cancelación comprobada entre bloques y limpieza de la caché KV al cancelar.
- Registro del número de tokens procesados si falla `llama_decode`.

## Objetivo de pruebas
Comprobar si Qwen3 4B completa el prefill y comienza a generar en el Samsung S24 Ultra. Esta versión mejora la observabilidad y limita el tamaño de cada llamada, pero no garantiza por sí sola que el modelo genere correctamente.
