# Integración local de llama.cpp · 1.1.0-alpha.1

## Runtime fijado

- Upstream: `ggml-org/llama.cpp`
- Release: `v1.1.1`
- Commit: `1579b02545274244eb159d204218d8dfab37baf0`
- JNI bridge: `NativeBridge.kt` + `native-lib.cpp`
- Runtime roles: dos sesiones nativas independientes, Orquestador y Narrador.
- GGUF: importados al almacenamiento privado `context.filesDir/models/`.
- ABI: `arm64-v8a`.

## Preparar el código upstream

Desde la raíz del proyecto:

- Windows: `tools\\bootstrap_llama_cpp.ps1`
- Linux/macOS: `./tools/bootstrap_llama_cpp.sh`

Ambos scripts descargan la revisión fijada y comprueban el SHA completo. No se
usa `master` ni se permite que CMake descargue código en segundo plano.

## Compilación

Abrir `android-app/` en Android Studio con SDK Platform 35, NDK
`27.2.12479018`, CMake `3.22.1`, JDK 17 y Gradle 8.9. Compilar la tarea
`:app:assembleDebug`. La APK instalable queda en
`app/build/outputs/apk/debug/app-debug.apk`.

También existe `.github/workflows/android-apk.yml` para construir y publicar
como artefacto la APK debug arm64 desde GitHub Actions.

## Notas técnicas

El adaptador se basa en la API C de llama.cpp para carga GGUF, contexto,
tokenización, sampler, decode y limpieza de memoria. Las funciones usadas se
contrastaron con el `include/llama.h` del commit fijado. El uso de las funciones
legacy de `llama_batch` puede generar avisos de deprecación; se mantiene en esta
primera integración para minimizar cambios y la CI debe detectar incompatibilidad
real. La migración a `llama_batch_ext` queda como mejora técnica posterior.

La aplicación conserva dos handles separados. Esto permite configurar un modelo
por rol, pero cargar dos modelos grandes a la vez puede superar la RAM disponible.
La UI advierte de ese riesgo; en el primer arranque conviene probar con modelos
pequeños y contextos de 2048-4096 tokens.

## Estado de validación

La revisión upstream está identificada y el flujo de compilación automatizado está
preparado. La compilación Android NDK, la APK final y la inferencia GGUF real aún
no se han ejecutado en este entorno porque no dispone de Android SDK/NDK/Gradle ni
de conectividad Git desde la terminal. No debe interpretarse el código fuente
preparado como una APK ya compilada o como una prueba en dispositivo.
