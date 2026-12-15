# HYBRID AI Story Engine · Alpha 1.5.0-alpha.40

## Alpha55 · Precisión de recuperación de memoria segmentada

- La búsqueda léxica examina hasta 12.000 caracteres de cada bloque, en lugar de limitarse a los primeros 1.800. Los datos relevantes que aparecen más adelante en recuerdos extensos pueden recuperarse.
- Las señales del protagonista se comparan como palabras completas mediante límites Unicode. Evita que una palabra como «apoyo» active accidentalmente la pista «yo», sin perder pistas cortas como «yo» o «mi».
- La detección de nombres y propietarios usa límites Unicode de palabra y comparación sin distinguir mayúsculas/minúsculas.
- Si un bloque no cabe en el presupuesto restante, se omite y se siguen evaluando bloques posteriores más pequeños que sí pueden caber.
- La migración de la memoria antigua conserva la certeza original: las incógnitas siguen siendo desconocidas y las hipótesis siguen sin confirmar incluso después de guardar y recargar.
- Cuando una escena nombra personajes, los bloques privados de fichas y relaciones de otros personajes quedan excluidos de la recuperación. Si aparecen varios personajes, se pueden recuperar sus respectivos bloques.
- Se incorporan ocho pruebas JVM de regresión para recuperación, selección, aislamiento de propietarios y preservación de certeza.
- GitHub Actions ejecuta las pruebas JVM antes de compilar la APK.

## Alcance

No se modifican modelos GGUF, cuantización, prompts del Narrador, sampling, contexto nativo, KV cache, hilos, batch ni política térmica. El cambio se limita a la selección local de bloques de memoria y su validación automatizada.

## Validación pendiente

- Pruebas JVM y compilación Android en GitHub Actions, incluida la corrección de un fallo detectado en la primera ejecución.
- Revisión de selección de bloques en historias largas en dispositivo.
- La validación de rendimiento y temperatura sigue reservada para una prueba real cuando sea necesaria.
