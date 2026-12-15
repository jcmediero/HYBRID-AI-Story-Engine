# Alpha60 · Validación

## Pruebas JVM añadidas
- Una generación nueva invalida el ticket anterior.
- Reintentar una actualización pendiente incrementa la generación sin perder el estado pendiente.
- La finalización de una tarea antigua no puede limpiar una actualización nueva.
- Un fallo antiguo no puede reactivar una actualización más reciente ya completada.
- Un fallo de la generación vigente conserva el estado pendiente.
- La generación vigente puede completar y limpiar su estado.
- El contador no puede desbordarse ni reutilizar identidades antiguas.
- La migración desde el booleano pendiente antiguo conserva el trabajo pendiente.

## Revisión de persistencia
- La generación y el indicador pendiente se guardan juntos.
- Los commits se ejecutan fuera del hilo principal.
- Los datos de continuidad y la limpieza del estado pendiente se guardan en una única transacción.
- Si solo hay propuestas de personalidad válidas, se guardan y completan el ticket en una transacción.
- Tras un cierre inesperado, el indicador pendiente se detecta al siguiente turno con el Orquestador disponible y se vuelve a procesar desde el historial guardado; no se ejecuta inferencia automática al abrir la app.
- Cada commit comprueba el ticket vigente y la identidad del turno.
- La eliminación de una historia limpia también la generación persistida.

## No regresión
- No cambiar la ruta de inferencia del Narrador ni sus parámetros.
- No añadir inferencias, modelos, hilos o tareas periódicas.
- Suite JVM completa y build arm64 deben pasar en CI.
- TTFT, temperatura y latencia real requieren medición física.
