# HYBRID AI Story Engine — Proyecto local-first

> **Dirección de producto aprobada:** arquitectura híbrida local-first con generación visual manual y sugerencias automáticas que siempre requieren aprobación. Consulta [Arquitectura híbrida y sistema visual](docs/ARQUITECTURA_HIBRIDA_Y_SISTEMA_VISUAL.md) para los requisitos y criterios de aceptación.
> **Hoja de ruta del producto:** visión local-first, etapas de implementación, memoria narrativa, personajes, rendimiento, privacidad y criterios de aceptación: [Dirección de producto y hoja de ruta](docs/DIRECCION_PRODUCTO_Y_HOJA_DE_RUTA.md).

**Versión Android más reciente de este paquete: Beta 1.0.0-beta.1.** Consulta `README_ALPHA_1.0_BETA.md` y `android-app/RELEASE_1.0_BETA.md` para las funciones y limitaciones actuales. Esta sección documenta el backend web histórico Alpha 0.5, que se conserva como componente de desarrollo.

Base de trabajo local-first para historias largas. Esta entrega **sigue sin ser una APK Android**. Es el motor backend y la interfaz web de desarrollo, preparados para usar dos servidores de inferencia locales compatibles con OpenAI Chat Completions.

## Privacidad y límites de esta versión

- El backend solo acepta direcciones loopback (`127.0.0.1`, `::1` o `localhost`) para los modelos. Se rechazan URLs remotas.
- Las peticiones HTTP del cliente de modelos no heredan proxies del entorno (`trust_env=False`).
- No hay llamadas a OpenAI, SpicyChat, analítica, telemetría ni publicidad.
- El servidor de desarrollo debe iniciarse ligado a `127.0.0.1`, nunca a `0.0.0.0`.
- SQLite guarda historias, mensajes y recuerdos localmente.
- Las intervenciones se guardan junto con la respuesta solo cuando ambos motores terminan correctamente; no se duplica el turno actual en el contexto.
- Se validan títulos, tamaños de texto, importancia de recuerdos y existencia de la historia antes de añadir recuerdos.
- Se incluyen pruebas automatizadas del flujo de historias, memoria y restricción de endpoints locales.
- **La base de datos aún no está cifrada en reposo y esta alpha no incorpora autenticación propia.** Protege el dispositivo con bloqueo de pantalla y no compartas la carpeta `data`.
- No se debe considerar aún una APK privada auditada. La integración Android, el cifrado en reposo, el control de acceso y las pruebas de aislamiento de red son trabajo pendiente.

## Arquitectura local de dos motores

1. Orquestador/razonamiento: servidor local en `127.0.0.1:8081`.
2. Narrador: servidor local en `127.0.0.1:8082`.
3. Memoria e historial: SQLite local.

Los dos servidores deben implementar `/v1/chat/completions`. Puedes usar dos instancias de `llama.cpp` (`llama-server`) y modelos GGUF distintos. Los nombres de modelo enviados por la API se configuran en `.env`.

## Requisitos

- Python 3.11+
- Dos instancias locales de `llama.cpp` compiladas para tu sistema, o servidores locales compatibles.
- Dos modelos GGUF descargados previamente. La descarga inicial requiere Internet; una vez guardados localmente, el uso diario puede ser offline.

## Arranque de los modelos

Ejemplo genérico (ajusta rutas y parámetros a la RAM disponible):

```bash
llama-server -m ./models/reasoner.gguf --host 127.0.0.1 --port 8081 -c 8192
llama-server -m ./models/storyteller.gguf --host 127.0.0.1 --port 8082 -c 8192
```

Para un móvil Android no basta con copiar estos comandos: habrá que compilar/integrar `llama.cpp` mediante Android NDK/JNI y seleccionar modelos cuantizados adecuados al dispositivo. Esa integración aún no está incluida en esta alpha.

## Arranque del backend

```bash
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Abre `http://127.0.0.1:8000`. Sin ambos modelos activos, la generación devuelve un error explícito; no se sustituye por respuestas demo ni se intenta acceder a Internet.

## Endpoints

- `GET /api/health`
- `POST /api/stories`
- `GET /api/stories`
- `GET /api/stories/{story_id}`
- `POST /api/stories/{story_id}/turn`
- `GET /api/stories/{story_id}/messages`
- `GET /api/stories/{story_id}/memories`
- `POST /api/stories/{story_id}/memories`
- `PATCH /api/memories/{memory_id}`

## Cambios de Alpha 0.3

- Corregido el doble envío del turno actual al contexto de los modelos.
- Corregido el guardado prematuro de intervenciones cuando falla la generación.
- Validación adicional de títulos y límites de texto.
- Validación de existencia de historia al añadir recuerdos.
- Restricción de valores de importancia de memoria entre 1 y 5.
- Política de endpoints de modelos limitada a loopback y sin proxies heredados.
- Pruebas automatizadas: `PYTHONPATH=. pytest -q`.

La base de datos de una instalación 0.2 existente conserva su esquema original; esta alpha no incluye todavía un migrador completo de base de datos.

## Próximos hitos antes de distribuir la APK

1. Aplicación Android nativa (Kotlin/Compose) y motor local `llama.cpp` vía NDK/JNI. Este repositorio aún no contiene el proyecto Android ni genera APK.
2. Ejecución offline en el Galaxy S24 Ultra, con medición real de RAM, temperatura y batería.
3. Cifrado de SQLite/archivos con claves protegidas por Android Keystore.
4. Bloqueo biométrico/PIN y pruebas de acceso no autorizado. La API de esta alpha no incorpora autenticación.
5. Desactivar y auditar todo permiso/canal de red en el APK final.
6. Importación/exportación cifrada y recuperación de copias.
7. Mejorar la memoria semántica, la gestión de capítulos históricos y la continuidad en sagas extensas.
8. Generación visual local como módulo opcional, separado de la APK base.

## Garantía de honestidad

Esta alpha restringe las direcciones de los modelos a loopback, pero todavía no demuestra por sí sola que un APK final no filtre datos. Esa garantía exige implementar la app Android, revisar dependencias y permisos, inspeccionar tráfico de red y probar el comportamiento con el dispositivo en modo avión.


## Cambios de Alpha 0.4 (heredados)

- Memoria narrativa estructurada: fichas de personajes, rasgos, objetivos y estado.
- Relaciones persistentes entre personajes.
- Cronología de acontecimientos con importancia y personajes asociados.
- Registro de capítulos y resúmenes canónicos manuales o generados por el orquestador local.
- El canon estructurado se añade al contexto de ambos motores en cada turno.
- Pruebas para personajes, cronología, capítulos y composición del canon.

Consulta `CHANGELOG_0.4.md` para el detalle de esa versión. La Alpha 0.5 sustituye el resumen global por asociación real de mensajes a capítulos nuevos.


## Cambios de Alpha 0.5

- Cada nuevo mensaje queda vinculado al capítulo activo; al crear un capítulo nuevo, pasa a ser el capítulo activo.
- Se puede seleccionar o desactivar el capítulo activo mediante `POST /api/stories/{story_id}/active-chapter`.
- Los resúmenes de capítulo usan exclusivamente los mensajes asociados a ese capítulo, no los últimos 80 mensajes globales.
- Tras cada turno, el orquestador local propone recuerdos nuevos en una segunda pasada. Las propuestas quedan siempre en estado `proposed`; nunca se aprueban automáticamente.
- La pantalla permite aprobar o rechazar cada propuesta y muestra una advertencia si el detector local encuentra una posible contradicción con recuerdos aprobados.
- El contexto narrativo incluye el resumen del capítulo activo y recupera recuerdos aprobados relevantes.
- Migraciones SQLite aditivas para conservar bases de datos de 0.2–0.4. Los mensajes antiguos sin capítulo permanecen sin asignar para evitar atribuciones inventadas.
- Las advertencias de contradicción son heurísticas conservadoras, no una prueba semántica. La decisión final corresponde al usuario.
- Pruebas automatizadas ampliadas: 11 pruebas superadas.

### Limitaciones que siguen pendientes

La versión 0.5 continúa siendo un motor local de desarrollo con interfaz web, no una APK Android. No integra todavía `llama.cpp` dentro de Android, Keystore, cifrado de base de datos, bloqueo biométrico ni auditoría real de tráfico. La generación de recuerdos necesita una llamada adicional al orquestador local después de cada turno; si esa pasada falla, la historia se guarda igualmente y simplemente no se crean propuestas.

## Android Alpha 0.8

Consulta `README_ALPHA_0.8.md` para el importador privado de modelos GGUF y el estado real de integración nativa.


## Android Beta 1.0

La Beta 1.0 incorpora interfaz Android para importar GGUF, asignar modelos al orquestador y al narrador, cargar/descargar los slots y ejecutar una prueba de generación. La fuente upstream de llama.cpp aún debe incorporarse y compilarse en el equipo Android; este paquete no es todavía una APK ni acredita inferencia funcional. Consulta `README_ALPHA_1.0_BETA.md` para el estado y los criterios de salida.


## Runtime Android 1.1

La integración nativa real de llama.cpp se prepara en `README_ALPHA_1.1_RUNTIME.md`.
La compilación Android exige descargar explícitamente la revisión upstream fijada
con `tools/bootstrap_llama_cpp.ps1` (Windows) o `.sh` (Linux/macOS). El CMake ya
no genera un stub si falta el runtime. Hay un workflow de GitHub Actions para
producir una APK debug arm64 instalable. La APK aún debe compilarse y probarse en
un entorno Android SDK/NDK; este ZIP no contiene una APK ya compilada.
