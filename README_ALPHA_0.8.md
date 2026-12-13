# HYBRID AI Story Engine · Alpha 0.8

La 0.8 añade el flujo de importación y catálogo local de modelos GGUF en Android.

## Novedades
- Selector de documentos Android (Storage Access Framework), sin permiso de almacenamiento general.
- Copia del GGUF seleccionado al directorio privado `filesDir/models/`.
- Comprobación de extensión y cabecera mágica `GGUF` antes de aceptar el archivo.
- Nombres saneados y resolución de colisiones sin sobrescribir modelos existentes.
- Catálogo local con tamaño y huella SHA-256 para comprobar la identidad del archivo importado.
- Operaciones de importación y listado fuera del hilo principal.
- Exclusión mutua de carga, generación y descarga dentro del gestor Kotlin de modelos.
- Se conserva el stub nativo de la 0.7: no hay inferencia real hasta integrar llama.cpp.

## Privacidad
Los modelos importados se copian al almacenamiento privado de la app. El selector de documentos concede acceso temporal al archivo elegido; la aplicación no necesita permiso INTERNET ni permiso general de almacenamiento. La huella SHA-256 se calcula localmente.

## Límites conocidos
- No se ha integrado el runtime upstream de llama.cpp ni se genera texto todavía.
- No se ha compilado ni instalado un APK en un dispositivo real en este entorno.
- La cabecera GGUF valida el formato superficial, no la integridad semántica ni la compatibilidad del modelo.
- La huella se calcula para identificar el archivo, no constituye una firma de confianza.
- La interfaz todavía no asigna modelos a los roles ni ofrece chat/inferencia.

Consulta `android-app/ALPHA_0.8_MODEL_IMPORT.md`.
