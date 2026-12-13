# Incorporar llama.cpp sin descargas durante el build

El código upstream no se incluye en este paquete. Coloca una copia oficial fijada a un commit revisado en esta carpeta con el nombre `llama.cpp/`.

No uses `FetchContent`, Gradle download tasks ni scripts que descarguen código en la compilación. Conserva los archivos LICENSE y avisos upstream.

CMake detecta automáticamente `llama.cpp/CMakeLists.txt`, ejecuta `add_subdirectory` y enlaza el target `llama`. Si la carpeta no existe, compila el stub diagnóstico.

Configuración de referencia oficial para Android arm64-v8a: `ANDROID_PLATFORM=android-28`, `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`, `GGML_LLAMAFILE=OFF`, `LLAMA_OPENSSL=OFF`. No fuerces `-march` global: deja que llama.cpp detecte las capacidades compatibles en runtime.

Antes de distribuir, fija la revisión exacta de llama.cpp y prueba las firmas de API del puente JNI contra esa revisión. El upstream evoluciona y el adaptador puede necesitar ajustes.
