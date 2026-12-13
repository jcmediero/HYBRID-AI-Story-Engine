# Beta 1.0 · guía de prueba

## Preparación
- Abrir `android-app/` en Android Studio.
- Instalar Android SDK Platform 35, Android NDK y CMake 3.22.1.
- Incorporar el repositorio upstream revisado en `app/src/main/cpp/llama.cpp` antes de esperar generación real.
- Compilar `:app:assembleDebug` para `arm64-v8a`.

## Prueba funcional en dispositivo
1. Instalar la APK.
2. Desbloquear la bóveda.
3. Importar un modelo GGUF pequeño y compatible.
4. Asignarlo al narrador y pulsar Cargar.
5. Introducir un prompt corto y ejecutar Generar texto.
6. Repetir con un segundo prompt para verificar el vaciado del contexto.
7. Descargar el narrador y comprobar que la memoria se libera.
8. Opcionalmente cargar un segundo modelo como orquestador. Vigilar RAM y temperatura; no cargar dos modelos grandes simultáneamente.
9. Activar modo avión y repetir la prueba para comprobar que la inferencia no depende de red.

## Criterios para retirar la etiqueta beta
- Build Gradle `assembleRelease` completada y APK firmada.
- Runtime upstream fijado a un commit concreto y compilado para `arm64-v8a`.
- Generación de texto comprobada en dispositivo, incluida una segunda generación en la misma sesión.
- Prueba en modo avión superada.
- Verificación de ausencia de permiso INTERNET en el APK final, no solo en el manifiesto fuente.
- Pruebas de consumo de memoria, temperatura y cierre por presión de RAM.
