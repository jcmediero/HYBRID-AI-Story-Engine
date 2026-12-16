# HYBRID AI Story Engine · Alpha 64

## Corrección de carga de modelos

- Habilita el empaquetado JNI legacy para extraer las bibliotecas nativas a `nativeLibraryDir`. El cargador dinámico de GGML necesita enumerar esa carpeta para localizar la variante CPU ARM compatible.
- Mantiene la variante ARMv8 genérica y la variante I8MM con selección en tiempo de ejecución. No fuerza instrucciones avanzadas en dispositivos incompatibles.
- La carga de modelos utiliza el ámbito de ciclo de vida de la Activity, no el ámbito efímero de Compose.
- Reserva el estado de carga de forma síncrona para impedir dobles pulsaciones y carreras entre las dos cargas.
- Añade limpieza garantizada del estado visual mediante `finally`, también si la carga falla o se cancela.
- Muestra el rol que se está cargando en el propio botón.
- Propaga correctamente la cancelación de coroutines en el motor en lugar de convertirla en un error ordinario.

## Límites de rendimiento

- No cambia cuantización, modelo, KV cache, sampling, hilos, batch/microbatch, umbrales térmicos ni lógica de generación.
- No cambia el scheduling del Orquestador ni el orden de prioridad del Narrador.
