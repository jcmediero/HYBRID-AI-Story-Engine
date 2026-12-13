# HYBRID AI Story Engine · Alpha 0.5

## Objetivo
Mejorar la continuidad de historias largas con asociación por capítulos y memoria automática revisable, manteniendo el funcionamiento local.

## Añadido
- Asociación `messages.chapter_id` y selección de capítulo activo por historia.
- Migraciones SQLite aditivas para instalaciones anteriores.
- Resúmenes basados en la transcripción del capítulo correspondiente.
- Extracción local de recuerdos propuestos al completar cada turno.
- Revisión explícita: aprobar o rechazar cada recuerdo desde la interfaz/API.
- Detección heurística de posibles contradicciones con recuerdos aprobados, sin resolverlas automáticamente.
- Contexto inteligente con resumen del capítulo activo, canon estructurado y recuerdos aprobados relevantes.
- Interfaz web actualizada con selector de capítulo y panel de propuestas de memoria.

## API nueva
- `POST /api/stories/{story_id}/active-chapter` con `{ "chapter_id": "..." }` o `null` para desactivar capítulo.
- `POST /api/stories/{story_id}/turn` devuelve `chapter_id` y `memory_proposals`.
- `GET /api/stories/{story_id}/messages` incluye `chapter_id`.
- `GET /api/stories/{story_id}/memories` incluye `conflicts_with`.
- `PATCH /api/memories/{memory_id}` acepta `status: approved|rejected|proposed|pinned`.

## Validación
11 pruebas automatizadas superadas.

## Limitaciones
No es una APK Android. La extracción automática depende del orquestador local y añade una pasada de inferencia. Las alertas de contradicción son aproximadas y requieren revisión humana. Los mensajes históricos sin capítulo no se reasignan automáticamente.
