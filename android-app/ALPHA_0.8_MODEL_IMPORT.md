# Alpha 0.8 · Importación local de modelos

## Flujo
1. El usuario pulsa **Importar modelo GGUF**.
2. Android abre el selector de documentos del sistema.
3. Se copia el archivo seleccionado a `filesDir/models/`.
4. Se valida extensión, tamaño mínimo y los cuatro bytes de cabecera `GGUF`.
5. Se conserva el original seleccionado sin sobrescribir modelos previos; si el nombre existe se añade un sufijo.
6. Se muestra nombre, tamaño y prefijo de SHA-256.

## Seguridad y privacidad
- No se solicitan permisos de almacenamiento externo.
- No se solicita ni se declara `android.permission.INTERNET`.
- La lectura del archivo de origen se limita al URI entregado por el selector del sistema.
- Los bytes del modelo quedan en almacenamiento privado de la aplicación.
- El archivo temporal se elimina al terminar la importación, también si se produce un error.

## Próximo paso técnico
La 0.9 debe incorporar una versión fijada de llama.cpp como fuente local revisada, conectar `llama_model`/`llama_context` al puente JNI, y validar carga, generación y liberación en `arm64-v8a`. No se debe descargar código de dependencias durante la compilación ni añadir un fallback de red.
