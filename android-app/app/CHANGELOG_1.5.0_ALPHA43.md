# HYBRID AI Story Engine · Alpha 1.5.0-alpha.43

## Alpha58 · Orquestador consciente de la temperatura

- El Orquestador aplaza su generación cuando Android informa de presión térmica moderada o superior.
- Si la temperatura sube a presión moderada mientras el Orquestador trabaja, la generación de mantenimiento se cancela y la actualización queda pendiente.
- El umbral de protección del Narrador se mantiene independiente: el Narrador no hereda el umbral conservador del Orquestador.
- Se conserva el acceso serializado al motor nativo, de modo que nunca se ejecutan ambos modelos a la vez.
- Se registra el aplazamiento térmico como mantenimiento pendiente, sin marcar como fallida la escena del jugador.
- Se añaden pruebas JVM para los umbrales térmicos, el estado desconocido en Android antiguo y la protección crítica del Narrador.

## Alcance y límites

- No se modifican sampling, cuantización, KV cache, tamaño de contexto, plantillas del Narrador ni parámetros de generación del Narrador.
- No se afirma una mejora medida de temperatura, consumo o TTFT. La política reduce trabajo de fondo en estados térmicos moderados o superiores; su efecto real debe medirse en dispositivo.
- En Android anterior a API 29, donde el estado térmico puede no estar disponible, se conserva el comportamiento anterior.
