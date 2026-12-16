# Alpha70 · Memoria continua de bajo impacto

## Cambios
- El Orquestador continúa archivando el historial pendiente en segundo plano después de que el Narrador haya guardado su respuesta.
- Las recuperaciones procesan lotes limitados de hasta tres mensajes completos y 1.600 caracteres de eventos.
- Tras un lote confirmado con más historial pendiente, se programa otro ciclo con cinco segundos de separación, solo si la misma historia sigue abierta y el Narrador, el historial y el Orquestador están libres.
- La revisión de memoria mantiene la cadencia inicial cada dos turnos durante los seis primeros y pasa a cada cuatro turnos a partir de entonces, además de los disparadores por acontecimientos relevantes.
- Se corrige la liberación de estado por recuperaciones obsoletas: una tarea antigua ya no puede marcar como libre una ranura que pertenece a otra ejecución.
- Se añaden pruebas para la propiedad del turno de recuperación, la cadencia de revisiones y el bloqueo de recuperaciones cuando la historia deja de estar abierta.
- Al salir de una historia se invalida y cancela cualquier recuperación activa; una tarea que aún prepara el prompt no puede arrancar si la historia ya no está visible.

## Protección de recursos y durabilidad
- No se introduce inferencia del Orquestador en la ruta crítica del Narrador ni se ejecuta mientras el Narrador está ocupado.
- Se mantienen los límites actuales del Orquestador: máximo dos hilos de inferencia y 320 tokens de salida.
- La política térmica de Android puede aplazar o interrumpir el trabajo de fondo; el cursor no avanza si no se confirma la persistencia.
- Si la app/proceso se cierra, los mensajes pendientes permanecen guardados y se recuperan al volver a abrir la historia con el modelo disponible.
- No se añade servicio permanente, wakelock ni worker que cargue un modelo local pesado después de la muerte del proceso.

## Validación
- Pendiente de CI completo para Alpha70.
- Pendiente de inspección de APK y pruebas instrumentales de TTFT, memoria, batería y temperatura en dispositivo.
- No se afirma todavía una mejora térmica medida.
