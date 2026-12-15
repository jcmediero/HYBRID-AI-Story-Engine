# Alpha 51

## Limpieza del contexto narrativo
- Antes de construir el chat estructurado del Narrador, elimina frases completas duplicadas entre mensajes históricos del asistente.
- Conserva la aparición más reciente de cada frase, manteniendo el orden original de la conversación.
- Preserva los mensajes del jugador y los roles `user` / `assistant`.
- Mantiene el límite de 1.800 caracteres y la última intervención del jugador separada.
- Añade métricas agregadas sobre frases repetidas eliminadas y mensajes históricos conservados, sin registrar el texto privado.

## Alcance
- No modifica el modelo GGUF, cuantización, temperatura, Top-K, Top-P, penalización de repetición, contexto, KV, hilos, batch/microbatch, Orquestador ni protección térmica.
- Esta limpieza es una primera defensa frente a bucles históricos exactos. No elimina paráfrasis ni garantiza por sí sola la corrección narrativa; debe validarse con la historia larga de Neithan.
