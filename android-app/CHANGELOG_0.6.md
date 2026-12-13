# Alpha 0.6

## Primer esqueleto Android nativo
- Proyecto Android Studio en Kotlin y Jetpack Compose.
- Pantalla de bloqueo con BiometricPrompt y credencial del dispositivo.
- Bóveda de historias local cifrada mediante AES-256-GCM; clave gestionada por Android Keystore.
- Almacenamiento en directorio privado de la aplicación.
- `allowBackup=false` y manifiesto sin permiso `INTERNET`.
- Contrato de integración `LocalModelEngine` preparado para dos roles: orquestador y narrador.
- Conservado el motor Python/web Alpha 0.5 como referencia funcional y suite de pruebas.

## Lo que todavía no está implementado
- Enlace JNI/NDK con llama.cpp y carga de modelos GGUF.
- Migración completa del esquema narrativo 0.5 (capítulos, canon, memoria y cronología) a almacenamiento Android cifrado.
- Interfaz Android de chat, capítulos y revisión de recuerdos.
- Compilación y pruebas en dispositivo físico.

Esta entrega es código fuente Android inicial, no un APK instalable. No se declara completada la inferencia offline hasta integrar y probar llama.cpp en el dispositivo.
