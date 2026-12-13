# HYBRID AI Story Engine · Alpha 0.7

La 0.7 prepara la capa nativa Android para la futura inferencia local con llama.cpp.

Incluye:
- Kotlin/JNI bridge y target CMake.
- Dos ranuras de modelo separadas: orquestador y narrador.
- Validación de archivos GGUF dentro del almacenamiento privado de la app.
- Parámetros básicos con límites defensivos.
- Sin permiso Android `INTERNET` y sin fallback cloud.

**Importante:** llama.cpp aún no está incorporado. El backend C++ es un stub compilable que falla de forma explícita al intentar cargar/generar. Esta entrega es código fuente, no APK validada.

Consulta `android-app/CHANGELOG_0.7.md` y `android-app/LLAMA_CPP_INTEGRATION.md`.
