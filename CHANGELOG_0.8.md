# Changelog Alpha 0.8

- Añadido catálogo e importador privado de modelos GGUF para Android.
- Añadida validación básica de cabecera GGUF, nombres seguros, prevención de sobrescritura y SHA-256.
- Movidas importación y lectura de catálogo fuera del hilo UI.
- Serializadas las operaciones suspendidas del gestor Kotlin de modelos con Mutex.
- Actualizadas etiquetas de versión y documentación.
- No se afirma integración de llama.cpp: el backend C++ continúa siendo un stub explícito.
