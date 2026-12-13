# Android setup · 1.1.0-alpha.1

## Requisitos

- Android Studio.
- Android SDK Platform 35 y Build Tools 35.0.0.
- Android NDK `27.2.12479018`.
- CMake `3.22.1`.
- JDK 17 y Gradle 8.9.
- Git y conexión a Internet durante la preparación/compilación.

## Preparar runtime

Desde la raíz del proyecto ejecuta:

```powershell
.\tools\bootstrap_llama_cpp.ps1
```

En Linux/macOS:

```bash
./tools/bootstrap_llama_cpp.sh
```

El script incorpora la revisión exacta de llama.cpp v1.1.1 (`1579b02545274244eb159d204218d8dfab37baf0`).

## Generar APK

1. Abre `android-app/` en Android Studio.
2. Espera a que termine Gradle Sync.
3. Ejecuta `:app:assembleDebug`.
4. APK: `app/build/outputs/apk/debug/app-debug.apk`.

El workflow `.github/workflows/android-apk.yml` automatiza estos pasos y publica
la APK debug arm64 como artefacto descargable en la ejecución de GitHub Actions.

La aplicación no declara permiso `INTERNET`. La conexión se necesita únicamente
durante la preparación del código upstream y la resolución de dependencias de
compilación. El runtime y los modelos importados funcionan localmente.

La compilación real debe completarse en un entorno Android SDK/NDK. Después hay
que instalar la APK y validar carga de GGUF, generación, RAM, temperatura y
funcionamiento de ambos roles en el teléfono de destino.
