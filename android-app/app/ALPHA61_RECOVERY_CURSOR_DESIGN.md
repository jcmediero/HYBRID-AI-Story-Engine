# Alpha61 · diseño del cursor de recuperación del Orquestador

## Objetivo

Evitar que una actualización pendiente dependa exclusivamente de los últimos mensajes del chat. Si el Orquestador no está cargado durante varios turnos, los acontecimientos antiguos deben seguir siendo recuperables aunque salgan del contexto reciente.

## Regla de identidad

El cursor debe usar una secuencia monotónica por historia, no timestamps ni posiciones de lista. Los timestamps pueden colisionar y las posiciones cambian al borrar o deshacer mensajes. La secuencia debe persistirse en cada mensaje y no reutilizarse después de borrar mensajes.

Los mensajes históricos sin secuencia necesitan migración determinista antes de activar el cursor. El planificador Alpha61 rechaza secuencias cero o duplicadas deliberadamente para impedir que una migración incompleta omita acontecimientos.

La migración o reparación de identidad invalida cualquier ticket anterior, reinicia el cursor y deja `pending=true` para recuperar el historial legacy de forma incremental. El borrado de una historia conserva una generación tombstone monotónica aunque elimine sus datos, para impedir que una tarea tardía coincida con una historia recreada con el mismo ID.

## Política de procesamiento

1. Leer los mensajes cuya secuencia sea superior al cursor confirmado.
2. Procesar el lote pendiente más antiguo primero, con un máximo acotado por turno.
3. Adjuntar por separado contexto reciente, incluyendo siempre la escena/turno actual. El backlog no puede ocultar la intervención más reciente.
4. Avanzar el cursor únicamente después de que la memoria y el estado pendiente se hayan guardado correctamente.
5. Si el commit falla, el cursor no avanza y el lote se puede repetir de forma segura.
6. La generación/ticket latest-wins de Alpha60 protege el commit y el cursor frente a tareas obsoletas.
7. Si quedan mensajes pendientes, se procesa como máximo otro lote en un turno posterior. No se encadenan inferencias pesadas ni se ejecuta una cola ilimitada en segundo plano.
8. Los mensajes marcados como incompletos no entran en el backlog canónico ni en el contexto reciente del Orquestador. Se omiten sin bloquear mensajes completos posteriores.

## Límites de rendimiento

- El planificador es una función pura: no crea hilos, corrutinas, timers ni inferencias.
- Tamaño inicial propuesto: 6 mensajes pendientes por lote y 8 mensajes de contexto reciente. Son límites de diseño, no parámetros de inferencia del Narrador.
- El Narrador conserva prioridad absoluta y no espera al Orquestador.
- La integración debe respetar el aplazamiento térmico existente y no iniciar trabajo si el dispositivo debe diferirlo.

## Estado de Alpha61 · integración inicial implementada

La rama ya integra la primera versión persistente del cursor:
- `ChatMessage.sequence` añade una secuencia monotónica por historia.
- La migración legacy asigna secuencias deterministas respetando el orden almacenado.
- `writeMessages()` conserva secuencias por UUID, asigna nuevas a mensajes nuevos y nunca reduce el contador, incluso después de borrados.
- El planificador se conecta al flujo del Orquestador: lote pendiente antiguo + contexto reciente, deduplicado por secuencia.
- El cursor avanza junto a la memoria narrativa y segmentada en la misma transacción de SharedPreferences. Las propuestas de personalidad pueden guardarse por separado, pero nunca avanzan el cursor ni completan la recuperación canónica.
- Fallos de commit dejan el trabajo pendiente y no avanzan el cursor.
- Si un lote se confirma y aún quedan mensajes antiguos, el indicador persistente `pending` permanece activo para reanudar como máximo un lote en el siguiente turno.
- Borrar/editar/restaurar el historial persiste los mensajes e invalida ticket/cursor bajo el mismo lock compartido, sin ventana de carrera entre ambas operaciones.
- Las respuestas incompletas se excluyen del canon del Orquestador.

Esta integración está pendiente de validación CI y revisión adicional. No se considera lista para APK hasta que compile y pase las pruebas.

La edición del historial también tiene un fallback de persistencia que vuelve a escribir historial, contador, generación y cursor si falla el commit atómico inicial.

## Validación requerida antes de entregar

- Migración de historial antiguo sin duplicar ni perder el orden.
- Escritura concurrente y asignación monotónica de secuencias bajo el lock compartido.
- Cursor guardado solo tras commit correcto de memoria.
- Mensajes borrados, undo, regeneración y secuencias con huecos.
- Cursor que no avanza tras cancelación, fallo de cifrado o fallo de persistencia.
- Ticket antiguo que no puede avanzar cursor de una generación nueva.
- `pending` permanece activo después de un lote parcial y se limpia al confirmar el último lote.
- Escritura de historial e invalidación de cursor/ticket serializadas como una única operación respecto a commits del Orquestador.
- Lote antiguo más contexto reciente: el turno actual debe estar presente siempre.
- Mensajes incompletos del Narrador excluidos del canon y del contexto de memoria.
- Suite JVM, build arm64 y revisión estática completa.

## Hallazgos de la revisión del modelo de mensajes (Alpha60)

El modelo actual `ChatMessage` ya tiene `id` UUID, `timestamp` e `isIncomplete`, pero no una secuencia monotónica. `VaultStore.readMessages()` reconstruye los mensajes desde JSON y `writeMessages()` serializa los campos actuales. Por tanto, el cursor no debe implementarse usando el índice de lista ni el timestamp existente.

La implementación actual añade el campo `sequence` con migración compatible:
- Los mensajes existentes sin secuencia reciben números deterministas siguiendo el orden almacenado.
- El contador de secuencia por historia se guarda junto al historial y nunca retrocede cuando se borran mensajes o se ejecuta undo.
- Los mensajes nuevos reciben una secuencia superior al contador persistido.
- Los huecos son válidos; las duplicaciones y secuencias cero no lo son.
- La eliminación de mensajes invalida la memoria derivada y reinicia el cursor confirmado a cero, pero no reinicia el contador de secuencia. Undo conserva las secuencias de los mensajes restaurados y tampoco reduce el contador.
- La migración no debe depender de IDs recién generados en cada lectura ni de timestamps potencialmente repetidos.

## Contrato de persistencia atómica

El cursor confirmado debe guardarse en la misma transacción de SharedPreferences que los documentos de memoria y el estado `pending=false`. La escritura se autoriza únicamente si el ticket latest-wins y el turno siguen vigentes. Si falla el commit, se restaura `pending=true` y el cursor anterior permanece intacto.

El cursor solo puede avanzar hasta la última secuencia del lote realmente incluido en el prompt del Orquestador. No se avanza al final de todo el historial cuando solo se procesó un lote parcial.

El Orquestador necesita dos entradas diferenciadas: el lote pendiente más antiguo y el contexto reciente. Así se preserva el orden histórico sin perder la última intervención. El lote y el contexto no deben duplicar innecesariamente mensajes; si se solapan, el ensamblador debe deduplicar por secuencia manteniendo el orden cronológico.

## Riesgos de integración que deben resolverse antes de activar

- La lista usada para el prompt del Orquestador debe contener las mismas secuencias que se han persistido. No crear copias de `ChatMessage` con secuencia cero para el análisis.
- Las escrituras de historial, asignación de secuencias y actualización del contador deben ser coherentes frente a dos operaciones concurrentes de la misma historia.
- Las operaciones de borrado y undo deben invalidar de forma segura el cursor, sin permitir que una tarea Orquestador antigua lo restaure.
- Si el Narrador produce respuesta parcial/incompleta, debe definirse si ese mensaje entra en el cursor de memoria; por defecto no debe archivarse como canon completo sin una regla explícita.
- No ejecutar recuperación automáticamente al abrir la app. Se reanuda en un turno posterior cuando el Orquestador esté disponible, respetando la prioridad térmica.


Additional recovery invariant: personality-only output may be saved, but it does not advance the recovery cursor; the batch remains pending until StoryMemory/segmented continuity is committed.
