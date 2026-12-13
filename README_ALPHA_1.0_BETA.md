# HYBRID AI Story Engine · Beta 1.0.0-beta.1

## Objetivo de esta beta

La Beta 1.0 reúne en una sola aplicación Android la bóveda de historias, la biblioteca privada de GGUF y los controles para asignar/cargar un modelo como orquestador y otro como narrador. Incluye una pantalla de prueba para enviar un prompt al narrador y mostrar el texto generado si el runtime nativo está integrado.

## Novedades

- Interfaz Android para importar GGUF, seleccionar un modelo para cada rol, cargarlo y descargarlo de memoria.
- Prueba manual de generación local desde la propia aplicación.
- El motor Kotlin valida que los modelos estén dentro de `filesDir/models`; no acepta rutas arbitrarias.
- El puente JNI limpia la memoria de contexto entre solicitudes y comprueba límites de contexto y lote antes de decodificar.
- Se mantiene una única operación de inferencia a la vez para evitar competencia de RAM entre ambos motores.
- Versión Android `1.0.0-beta.1`, ABI `arm64-v8a`.
- Se mantiene el manifiesto sin permiso `INTERNET` y `allowBackup=false`.

## Estado real de esta entrega

**Es una beta de código fuente, no una APK final.** Este entorno no dispone de Android SDK, Android NDK ni Gradle, y no puede acceder a GitHub para obtener el código upstream. Por tanto:

- La biblioteca JNI de diagnóstico sí se ha compilado en Linux con CMake.
- El código JNI para la API C de llama.cpp se ha actualizado con las funciones presentes en el encabezado upstream consultado, pero no se ha compilado contra una revisión upstream concreta.
- El ZIP no incluye `llama.cpp/`. CMake compila el stub diagnóstico si esa carpeta no está presente; en ese caso la app rechazará la carga y no generará texto.
- No se ha compilado una APK ni probado en el Samsung Galaxy S24 Ultra.

No se debe presentar esta entrega como inferencia local ya operativa.

## Incorporación de llama.cpp para una build funcional

1. En un equipo con Android Studio, Android SDK y NDK, obtén el repositorio oficial `https://github.com/ggml-org/llama.cpp`.
2. Fija y registra un commit concreto, conserva `LICENSE` y avisos upstream.
3. Copia el repositorio a `android-app/app/src/main/cpp/llama.cpp`.
4. Revisa las firmas de API del puente `native-lib.cpp` contra ese commit.
5. Abre `android-app/` en Android Studio, instala NDK y CMake desde SDK Manager y compila `assembleDebug` para `arm64-v8a`.
6. Instala la APK en un dispositivo real, importa un GGUF pequeño y comprueba carga, generación repetida, descarga y recuperación tras cerrar la app.

La guía oficial de llama.cpp recomienda para Android `arm64-v8a`, `ANDROID_PLATFORM=android-28`, `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`, `GGML_LLAMAFILE=OFF` y `LLAMA_OPENSSL=OFF`. El proyecto ya desactiva estas opciones en CMake. No se fuerza un `-march` global.

## Privacidad y límites

- La aplicación no declara permiso `INTERNET`; no se implementa telemetría ni API remota.
- Los GGUF importados y las historias permanecen en almacenamiento privado de la app.
- `allowBackup=false` evita el backup automático estándar de Android.
- La importación calcula SHA-256 y comprueba la cabecera GGUF, pero no valida toda la estructura del modelo antes de cargarlo.
- La pantalla biométrica es un bloqueo de interfaz; no debe interpretarse como una autorización criptográfica biométrica para la clave de la bóveda.
- La resolución de dependencias Gradle durante la compilación puede requerir conexión en el equipo de desarrollo. Eso no añade permiso de red a la aplicación instalada.

## Verificación realizada en este entorno

- Tests backend: 11/11.
- Tests de contrato de la beta Android: añadidos en esta versión.
- C++ JNI de diagnóstico: compilación CMake Linux completada.
- Build Android/Gradle/APK: no disponible en este entorno.
- Inferencia llama.cpp: pendiente de incorporar upstream y probar en Android.
