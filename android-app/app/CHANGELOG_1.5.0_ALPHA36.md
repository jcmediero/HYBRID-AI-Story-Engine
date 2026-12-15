# Alpha 52

## Trasfondo dinámico del protagonista
- El campo de origen/trasfondo inicial sigue siendo opcional.
- Si está vacío o incompleto, el Narrador puede desarrollar el pasado gradualmente mediante recuerdos, pistas, conversaciones y revelaciones coherentes.
- El Orquestador archiva los datos del pasado que hayan quedado establecidos en la narración, sin generar una segunda llamada adicional: aprovecha la actualización de continuidad que ya se ejecuta cuando corresponde.
- Separa trasfondo confirmado, incógnitas e hipótesis no confirmadas.
- Se activa también una actualización de memoria cuando la intervención del jugador o la respuesta del Narrador contiene indicios claros sobre el pasado.
- Se añade una vista «Trasfondo» dentro del chat para consultar lo aportado por el usuario, lo descubierto, las incógnitas y las hipótesis.
- La memoria se guarda cifrada en el almacenamiento local existente y se incluye en el contexto del Narrador solo cuando hay información disponible.

## Límites y rendimiento
- No se añade una llamada extra al Narrador.
- El archivado automático requiere que el Orquestador esté cargado. Si no está cargado, el Narrador puede revelar detalles en la historia, pero no se consolidarán automáticamente en la memoria hasta que el Orquestador esté disponible y se produzca una actualización.
- No se inventa una biografía completa para rellenar el campo: los hechos se consolidan a medida que aparecen en la historia.
- No cambia el modelo, cuantización, sampling, KV, contexto, hilos, batch/microbatch ni protección térmica.

## Versión
- versionCode 52
- versionName 1.5.0-alpha.36
