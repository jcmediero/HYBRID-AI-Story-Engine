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
Pendiente de CI, revisión del diff y verificación del APK/firma persistente.
