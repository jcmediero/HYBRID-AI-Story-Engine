# Alpha68 · Extracción segura de JSON del Orquestador

## Cambios
- Añade un extractor balanceado que localiza un único objeto JSON completo aunque el modelo añada texto introductorio o final.
- Ignora llaves dentro de cadenas JSON y respeta comillas escapadas y barras invertidas.
- Rechaza respuestas truncadas, objetos concatenados y llaves sobrantes fuera del objeto.
- Reutiliza el mismo extractor para memoria canónica, propuestas de personalidad y bloques de memoria segmentada, evitando que cada subsistema interprete de forma distinta la misma salida.
- Mantiene la validación semántica estricta existente de StoryMemory.

## Garantías
- Una respuesta ambigua o incompleta no modifica memoria ni permite avanzar el cursor de recuperación.
- No cambia el prompt ni el modelo del Orquestador.
- No modifica inferencia nativa, KV cache, sampling, hilos, batch/microbatch, cuantización, backend ni política térmica.
- No añade trabajo a la ruta crítica del Narrador.

## Pruebas añadidas
- Texto normal antes/después del JSON.
- Llaves dentro de cadenas y texto escapado.
- JSON truncado.
- Dos objetos concatenados.
- Llaves sobrantes y objetos adicionales en comentarios.

## Validación
- CI run `49848236081` completado con éxito: pruebas JVM, build APK y subida de artifact.
- Artifact ZIP: 30,667,639 bytes; SHA256 `924e5c0240939cfe92a451b3634d4adf7f62a0df4cf339cc6d06409a03e5f135`.
- APK extraída: 30,667,499 bytes; SHA256 `b2c76b72df6854805f5fefd738a028ba731f135a6e02cb635a4ba68bb401547f`.
- ZIP/APK íntegros; siete bibliotecas ARM64 presentes, incluidos backend genérico e I8MM.
- Firma APK v2 inspeccionada manualmente; certificado SHA256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`, coincide con identidad persistente conocida.
- No se dispone de `apksigner`/`aapt` en el entorno: no se afirma verificación criptográfica completa ni lectura independiente del manifest binario. Configuración de Gradle declara package `com.hybridai.storyengine`, versionCode 84 y `1.5.0-alpha.68`.
- PR #87 draft, abierta y sin merge; `main` intacta.
- No validada todavía en dispositivo.
