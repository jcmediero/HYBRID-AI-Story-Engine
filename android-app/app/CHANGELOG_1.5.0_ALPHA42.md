# HYBRID AI Story Engine · Alpha 1.5.0-alpha.42

## Alpha57 · Núcleo canónico y evolución narrativa

- Se separa explícitamente la personalidad canónica, definida por instrucciones persistentes del jugador, de la evolución contextual que un personaje puede experimentar durante la historia.
- Se incorpora un modelo de evolución con personaje objetivo, cambio, evidencia narrativa, fecha y estado: propuesta, activa o rechazada.
- Las propuestas requieren una identidad secundaria confirmada y evidencia no vacía.
- Una propuesta no llega al Narrador hasta recibir aprobación explícita mediante la API de memoria.
- La aprobación vuelve a comprobar que el personaje sigue siendo una identidad confirmada.
- La evolución aprobada se presenta al Narrador como estado contextual, no como rasgo permanente. Las instrucciones canónicas conservan prioridad.
- Las propuestas rechazadas se conservan para auditoría, pero no se incorporan al prompt.
- Se amplía la persistencia JSON a versión 2 y se mantiene la lectura de memorias antiguas de versión 1.
- Se añaden pruebas JVM para separación, aprobación, rechazo, identidad confirmada y migración.

## Revisión dentro del chat

- El Orquestador puede proponer evoluciones contextuales únicamente para personajes secundarios confirmados y debe adjuntar evidencia narrativa concreta.
- Las propuestas aparecen en una tarjeta de revisión dentro del chat.
- El jugador puede aprobarlas, rechazarlas o revertir una evolución activa.
- Solo las propuestas aprobadas llegan al Narrador; las pendientes se ignoran y las rechazadas quedan fuera del prompt.
- La evolución aprobada se presenta como estado contextual, sin reemplazar los rasgos canónicos.

No se modifican modelos GGUF, inferencia nativa, cuantización, sampling, KV cache, hilos ni política térmica.

## Validación pendiente

- Suite JVM y compilación Android en GitHub Actions.
- Revisión de persistencia y compatibilidad con datos previos.
- No se solicita prueba manual hasta disponer de una compilación validada.
