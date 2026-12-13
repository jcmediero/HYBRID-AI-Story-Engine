# Alpha 0.6 · comprobaciones de privacidad

- El AndroidManifest no declara `android.permission.INTERNET`.
- No se declaran permisos de red, almacenamiento externo, contactos, ubicación ni micrófono.
- `allowBackup=false` evita que el sistema incluya los datos privados en copias automáticas estándar.
- Las historias del prototipo Android se guardan en `filesDir`, cifradas con AES-256-GCM.
- La clave AES se genera y permanece en Android Keystore.
- El acceso a la interfaz está protegido por BiometricPrompt (biometría fuerte o credencial del dispositivo).
- El contrato `NativeLlamaEngine` no contiene cliente HTTP ni fallback remoto.

## Alcance de la garantía

La ausencia del permiso INTERNET impide a esta app abrir conexiones de red convencionales en Android. Aun así, la privacidad de una versión distribuible requiere compilar el APK, revisar el manifiesto fusionado y todas las dependencias, inspeccionar el binario y probarlo en un dispositivo. Este prototipo no contiene aún llama.cpp ni genera narración.
