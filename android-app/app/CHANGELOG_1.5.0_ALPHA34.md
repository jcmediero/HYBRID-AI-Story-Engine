# Alpha 50

## Corrección de estructura conversacional del Narrador
- Sustituye el prompt aplanado en un único mensaje de usuario por una conversación estructurada con un mensaje `system` y mensajes independientes `user` / `assistant`.
- Aplica la plantilla de chat incluida en el GGUF a los roles reales de la conversación.
- Conserva la última intervención del jugador como último mensaje `user`, separada del historial anterior.
- Limita el historial estructurado a los últimos ocho mensajes y 1.800 caracteres, conservando el final de los mensajes más recientes.
- Mantiene la orden `/no_think` en el último mensaje del jugador para Qwen3.
- Añade diagnóstico agregado del número de mensajes y caracteres de historial estructurado, sin guardar texto privado.
- El Orquestador conserva su ruta de prompt legado y su política de ejecución.

## Seguridad y rendimiento
- No cambia modelo GGUF, cuantización, temperatura, Top-K, Top-P, penalización de repetición, KV, contexto, hilos, batch/microbatch ni protección térmica.
- La caché KV continúa reutilizando únicamente prefijos exactos de tokens; la plantilla estructurada forma parte de la secuencia tokenizada.
- Si la plantilla GGUF no puede procesar el chat estructurado, la generación falla de forma explícita en lugar de tokenizar accidentalmente el paquete codificado.
- La modificación cambia el formato de entrada del Narrador; el efecto sobre calidad, TTFT y reutilización KV debe validarse en el dispositivo.
