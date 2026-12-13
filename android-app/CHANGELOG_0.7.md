# HYBRID AI Story Engine · Alpha 0.7

## Cambios
- Añadido proyecto CMake y biblioteca JNI `hybrid_inference` compilable como parte de la app Android.
- Añadido `NativeBridge`, frontera Kotlin/JNI para cargar, generar y liberar modelos.
- Añadida gestión separada de dos ranuras de modelos: `ORCHESTRATOR` y `NARRATOR`.
- Añadida validación de nombres `.gguf` y restricción de carga a la carpeta privada `filesDir/models`.
- Añadidos límites defensivos para contexto, hilos, capas GPU y tokens.
- Añadida dependencia de coroutines Android para ejecutar carga e inferencia fuera del hilo UI.
- Se mantiene la política sin red: no se añade permiso `INTERNET` ni descarga automática de modelos.

## Limitación deliberada
Esta versión incluye un puente JNI nativo real y un backend C++ de diagnóstico, pero **no incluye todavía el código fuente de llama.cpp**. Por tanto, la biblioteca se puede compilar como stub, pero la carga de GGUF y la generación devuelven un error explícito. No hay inferencia funcional todavía y no existe fallback remoto.

## Próximo paso técnico
Incorporar una versión fijada de llama.cpp dentro del repositorio, conectar su API al puente JNI, compilar para las ABI Android necesarias y probar carga/generación con GGUF pequeños y medianos en un dispositivo real.
