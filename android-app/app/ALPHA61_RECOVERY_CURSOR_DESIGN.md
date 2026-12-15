# Alpha61 · diseño del cursor de recuperación del Orquestador

## Objetivo

Evitar que una actualización pendiente dependa exclusivamente de los últimos mensajes del chat. Si el Orquestador no está cargado durante varios turnos, los acontecimientos antiguos deben seguir siendo recuperables aunque salgan del contexto reciente.

## Regla de identidad

El cursor debe usar una secuencia monotónica por historia, no timestamps ni posiciones de lista. Los timestamps pueden colisionar y las posiciones cambian al borrar o deshacer mensajes. La secuencia debe persistirse en cada mensaje y no reutilizarse después de borrar mensajes.

Los mensajes históricos sin secuencia necesitan migración determinista antes de activar el cursor. El planificador Alpha61 rechaza secuencias cero o duplicadas deliberadamente para impedir que una migración incompleta omita acontecimientos.

## Política de procesamiento

1. Leer los mensajes cuya secuencia sea superior al cursor confirmado.
2. Procesar el lote pendiente más antiguo primero, con un máximo acotado por turno.
3. Adjuntar por separado contexto reciente, incluyendo siempre la escena/turno actual. El backlog no puede ocultar la intervención más reciente.
4. Avanzar el cursor únicamente después de que la memoria y el estado pendiente se hayan guardado correctamente.
5. Si el commit falla, el cursor no avanza y el lote se puede repetir de forma segura.
6. La generación/ticket latest-wins de Alpha60 protege el commit y el cursor frente a tareas obsoletas.
7. Si quedan mensajes pendientes, se procesa como máximo otro lote en un turno posterior. No se encadenan inferencias pesadas ni se ejecuta una cola ilimitada en segundo plano.

## Límites de rendimiento

- El planificador es una función pura: no crea hilos, corrutinas, timers ni inferencias.
- Tamaño inicial propuesto: 6 mensajes pendientes por lote y 8 mensajes de contexto reciente. Son límites de diseño, no parámetros de inferencia del Narrador.
- El Narrador conserva prioridad absoluta y no espera al Orquestador.
- La integración debe respetar el aplazamiento térmico existente y no iniciar trabajo si el dispositivo debe diferirlo.

## Estado de Alpha61

Esta entrega introduce y prueba el planificador puro, todavía sin conectarlo a VaultStore ni al flujo de generación. La siguiente fase integrará secuencias persistentes, migración de historial, cursor por historia y commit atómico con la memoria. Así evitamos activar una recuperación a medias.

## Validación requerida antes de integrar

- Migración de historial antiguo sin duplicar ni perder el orden.
- Mensajes borrados, undo, regeneración y secuencias con huecos.
- Cursor que no avanza tras cancelación, fallo de cifrado o fallo de persistencia.
- Ticket antiguo que no puede avanzar cursor de una generación nueva.
- Lote antiguo más contexto reciente: el turno actual debe estar presente siempre.
- Suite JVM, build arm64 y revisión estática completa.
