# Alpha 48

## Correcciones
- Corrige el separador de línea del informe de progresión: ahora se exporta como salto real y no como los caracteres literales `\\n`.

## Rendimiento de la pantalla de historias
- Evita descifrar todos los mensajes de cada historia durante cada recomposición de Compose.
- Calcula el contador de mensajes en segundo plano cuando cambia la lista de historias.
- Mantiene el contador en memoria al guardar nuevos mensajes y al eliminar una historia.

## Alcance
- No cambia el motor de inferencia, los prompts, el muestreo, la caché KV, los modelos, los hilos, el batch ni la protección térmica.
- No altera el contenido de las conversaciones ni el formato cifrado de la bóveda.
