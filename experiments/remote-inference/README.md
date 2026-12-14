# HYBRID AI · Experimento de inferencia remota

Este directorio es una prueba aislada. **No forma parte de la APK, no modifica el motor Android y no sustituye el modo offline.** El código de producción actual permanece intacto.

## Objetivo

Medir si trasladar la inferencia a un servidor HTTPS compatible con OpenAI Chat Completions reduce el tiempo hasta el primer token y el tiempo total frente al Narrador local Qwen3 4B.

La prueba permite enrutar por separado:

- `narrator`: generación narrativa.
- `orchestrator`: razonamiento/dirección narrativa.

El servidor mantiene las claves del proveedor fuera del móvil. La futura app solo hablaría con este gateway usando un token de aplicación.

## Qué incluye

- Gateway FastAPI independiente.
- Streaming de tokens para que la interfaz pueda mostrar texto sin esperar a la respuesta completa.
- Métricas `first_token_ms` y `total_ms` al finalizar el stream.
- Catálogo de varios proveedores y selección independiente de modelo para Narrador y Orquestador.\n- Endpoint autenticado `GET /api/providers` para consultar opciones sin exponer claves.\n- Allowlist de modelos por proveedor y rol; el cliente no puede enviar un identificador arbitrario.
- Autenticación bearer entre cliente y gateway.
- HTTPS obligatorio para el proveedor remoto.
- No registra prompts, respuestas ni claves.

## Configuración

Python 3.11+:

```bash
cd experiments/remote-inference
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
```

Completa en `.env`:

- `REMOTE_API_BASE_URL`: raíz HTTPS del proveedor, sin `/chat/completions`.
- `REMOTE_API_KEY`: clave privada del proveedor.
- `REMOTE_NARRATOR_MODEL` y `REMOTE_ORCHESTRATOR_MODEL`: identificadores reales de modelos.
- `APP_ACCESS_TOKEN`: token largo y aleatorio que usará el cliente móvil.

Arranque:

```bash
uvicorn server:app --host 127.0.0.1 --port 8090
```

Para una prueba desde un móvil, el gateway debe desplegarse en un servidor accesible mediante HTTPS. No expongas Uvicorn directamente a Internet: usa un proxy TLS, limita el acceso y configura un token robusto.

## API

`GET /health` comprueba la configuración sin revelar secretos.

`POST /api/generate/stream` devuelve eventos SSE:

- `event: token`: fragmento de texto.
- `event: done`: métricas de primer token y duración total.
- `event: error`: error seguro, sin devolver claves ni cabeceras.

Ejemplo de cuerpo:

```json
{
  "role": "narrator",
  "system": "Eres el Narrador de HYBRID AI.",
  "prompt": "Continúa la escena...",
  "temperature": 0.8,
  "max_tokens": 500
}
```

Cabecera obligatoria: `Authorization: Bearer <APP_ACCESS_TOKEN>`.

## Protocolo de comparación

1. Usar exactamente el mismo prompt y configuración narrativa en local y remoto.
2. Hacer una petición de calentamiento que no cuente en la comparación.
3. Medir al menos 10 turnos por modalidad.
4. Comparar mediana y percentil 90 de tiempo al primer token, tokens/segundo y duración total.
5. Repetir con Narrador remoto + Orquestador local y con ambos remotos.
6. Registrar coste estimado por turno y calidad narrativa.
7. No enviar historias privadas reales durante la primera prueba.

## Cliente Android experimental

Se ha añadido `RemoteNarratorClient.kt` al paquete Android. Envía únicamente peticiones con rol `narrator` al gateway, consume eventos SSE y devuelve cada fragmento mediante un callback. Recoge las métricas de primer token y duración total.

El cliente exige HTTPS y un token de aplicación de al menos 32 caracteres. No contiene ni recibe la clave del proveedor. **Todavía no está conectado a la pantalla de historias ni al selector de motores**: falta diseñar la configuración segura del gateway/token y el enrutamiento del rol Narrador. El Orquestador seguirá usando `NativeLlamaEngine`.

## Dirección de producto\n\nLa propuesta de experiencia inspirada en aplicaciones de roleplay, con personajes, personas, lorebooks, chats grupales, memoria editable y selector de inferencia multi-proveedor, está documentada en `ROLEPLAY_PRODUCT_CONCEPT.md`.\n\n## Límites actuales

- Es un gateway experimental, no una integración Android terminada.
- No incluye despliegue cloud, proveedor, cuenta ni credenciales.
- No incluye fallback automático a local todavía.
- No incluye gestión de pagos, cuotas ni límites por usuario.
- La latencia final dependerá del proveedor, región, modelo, longitud del prompt y conexión.
- El modo offline existente no se toca.
