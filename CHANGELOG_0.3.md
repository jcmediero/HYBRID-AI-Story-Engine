# Alpha 0.3

## Corregido
- El turno del usuario ya no se inserta antes de llamar a los motores.
- El turno del usuario y la respuesta se persisten juntos tras una generación correcta.
- Se evita duplicar la intervención actual dentro del historial enviado al razonador y narrador.
- Se valida la existencia de la historia al crear recuerdos.
- Se endurecen límites de longitud y validación de importancia de recuerdos.
- Se actualiza la identificación de versión a 0.3.0-local.
- Se sustituye el evento de inicio obsoleto de FastAPI por su ciclo de vida actual.

## Verificación
- `python -m py_compile app/main.py`: correcto.
- `PYTHONPATH=. pytest -q`: 5 pruebas superadas.

## Pendiente
- APK Android nativa, integración NDK/JNI de llama.cpp, cifrado en reposo, autenticación y auditoría de red en dispositivo.
