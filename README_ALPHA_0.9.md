# HYBRID AI Story Engine · Alpha 0.9

## Objetivo
Primera implementación del adaptador C++/JNI para llama.cpp, manteniendo un modo de diagnóstico cuando el código upstream no está presente. No se descarga ninguna dependencia durante la compilación.

## Cambios
- Adaptador JNI implementado para crear una sesión, tokenizar un prompt, decodificar tokens, muestrear salida y liberar la sesión usando la API C de llama.cpp.
- CMake detecta `android-app/app/src/main/cpp/llama.cpp`; si no existe, compila un stub que informa claramente de la ausencia del runtime.
- Configuración Android restringida a `arm64-v8a`, objetivo del dispositivo Samsung Galaxy S24 Ultra.
- Opciones CMake desactivan OpenMP, llamafile, OpenSSL, tests y ejemplos upstream para mantener el build Android compacto y sin dependencias de red.
- Versionado Android actualizado a 0.9.0-alpha.

## Integración upstream requerida
Por razones de reproducibilidad/licencia y porque este entorno no puede descargar ni compilar el repositorio upstream, el código de llama.cpp no se incluye en este ZIP. Para habilitar la inferencia:

1. Obtén una copia oficial y revisada de https://github.com/ggml-org/llama.cpp en un equipo de desarrollo.
2. Fija un commit concreto y conserva su licencia y avisos.
3. Coloca el repositorio en `android-app/app/src/main/cpp/llama.cpp`.
4. Sincroniza/compila con Android NDK y CMake instalados localmente. CMake no ejecuta FetchContent ni descarga nada.
5. Ejecuta una prueba de carga, generación y descarga con un GGUF pequeño en un dispositivo arm64 real.

Las opciones Android siguen la guía oficial de compilación Android de llama.cpp: `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`, `GGML_LLAMAFILE=OFF` y `LLAMA_OPENSSL=OFF`. Véase https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md.

## Estado honesto
- La implementación JNI con API llama.cpp está escrita, pero no se ha compilado contra una revisión upstream concreta en este entorno.
- El ZIP no contiene el repositorio llama.cpp, por lo que su build predeterminado sigue siendo el stub y no genera texto.
- No se ha generado ni instalado un APK.
- No se ha medido rendimiento, temperatura o memoria en el Galaxy S24 Ultra.
- El bloqueo global serializa operaciones de inferencia; es deliberado para reducir presión de RAM y evitar uso simultáneo accidental. Los dos modelos pueden mantenerse cargados en slots separados, pero la generación se serializa.

## Privacidad
No se añade permiso `INTERNET`. La compilación no descarga dependencias nativas. Para mantener una compilación completamente offline, Android Gradle Plugin, SDK, NDK, CMake y dependencias Maven deben estar ya disponibles en caché/localmente.
