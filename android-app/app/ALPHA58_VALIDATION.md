# Alpha58 · Validación

## Pruebas automatizadas
- Verificar que el mantenimiento se permite con estado térmico NONE y LIGHT.
- Verificar que el mantenimiento se aplaza desde MODERATE hasta SHUTDOWN.
- Verificar que un estado térmico desconocido no desactiva permanentemente el Orquestador en Android anterior a API 29.
- Verificar que el umbral crítico del Narrador permanece en CRITICAL.

## Protección de generación
- El Orquestador consulta el estado térmico después de adquirir el mutex nativo y antes de empezar inferencia.
- Si Android notifica MODERATE o superior durante el mantenimiento, se cancela el Orquestador.
- La cancelación térmica del Orquestador deja la actualización pendiente.
- El Narrador conserva su umbral de interrupción crítica independiente.

## No regresión
- No se modifica la ruta de prompt, sampling ni inferencia nativa del Narrador.
- La suite JVM y la compilación arm64 deben pasar en CI.
- TTFT, temperatura y consumo sostenido requieren medición física y no se consideran validados por CI.
