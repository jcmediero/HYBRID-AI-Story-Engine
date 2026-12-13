# Alpha 0.4

## Objetivo
Memoria narrativa estructurada para historias largas, manteniendo el almacenamiento local y la separación entre hechos canónicos y contexto conversacional.

## Añadido
- Fichas persistentes de personajes: perfil, rasgos, objetivos y estado.
- Relaciones entre personajes, vinculadas a fichas de la misma historia.
- Cronología de acontecimientos con fecha opcional, importancia y personajes asociados.
- Registro de capítulos con número, título, estado y resumen canónico.
- Resumen de capítulo mediante el orquestador local o texto revisado/proporcionado por el usuario.
- Endpoint de canon compacto que reúne personajes, relaciones, acontecimientos y resúmenes recientes.
- El canon estructurado se incorpora a los prompts de razonamiento y narración para mejorar la continuidad.
- Tablas nuevas creadas mediante `CREATE TABLE IF NOT EXISTS`, sin borrar las tablas existentes de 0.2/0.3.

## Endpoints nuevos
- `GET /api/stories/{story_id}/canon`
- `GET|POST /api/stories/{story_id}/characters`
- `PATCH /api/characters/{character_id}`
- `POST /api/stories/{story_id}/relationships`
- `GET|POST /api/stories/{story_id}/chapters`
- `POST /api/chapters/{chapter_id}/summarize`
- `GET|POST /api/stories/{story_id}/timeline`

## Limitaciones conocidas
- El resumen automático requiere que el orquestador local esté activo.
- El resumen automático usa los últimos 80 mensajes de la historia, ya que en esta versión los mensajes todavía no están vinculados individualmente a capítulos. El usuario puede introducir un resumen manual para evitar mezclar capítulos.
- Las fichas y los eventos se crean/actualizan manualmente; la extracción automática de propuestas de canon queda para una iteración posterior con revisión del usuario.
- No se incluye aún proyecto Android, cifrado de base de datos ni APK. No afirmar que esta alpha sea una app Android privada terminada.
