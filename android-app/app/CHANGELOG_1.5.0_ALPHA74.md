# HYBRID AI Story Engine · Alpha74

## Estilos de narración configurables por historia

### Cambios
- Añade seis perfiles compactos: Equilibrado, Fantasía épica, Fantasía oscura, Terror, Cercano y amable, y Cinematográfico.
- Permite seleccionar el perfil al crear una historia y cambiarlo desde el chat de una historia activa.
- Guarda el identificador del perfil dentro del registro cifrado de cada historia.
- Las historias antiguas y los identificadores desconocidos utilizan Equilibrado sin migraciones destructivas.
- El Narrador recibe únicamente la instrucción breve del perfil seleccionado; el perfil equilibrado no añade texto al prompt.
- El selector muestra una descripción corta de cada estilo.

### Jerarquía y rendimiento
- Los perfiles son orientación estilística, nunca reemplazan NarratorCoreRules v5, la agencia del jugador, el canon ni las reglas de continuidad.
- El texto de estilo se añade al system prompt estable de la historia, no a cada mensaje de turno.
- No se añaden llamadas de modelo, análisis, tareas en segundo plano ni trabajo del Orquestador.
- No cambia el backend nativo, cuantización, sampling, KV cache, número de hilos ni política térmica.
- El selector del chat queda deshabilitado mientras el Narrador está generando para evitar cambios a mitad de turno. El perfil nuevo se aplica desde la siguiente respuesta.
- Los perfiles iniciales son presets; el ajuste libre de tono/intensidad queda para una fase posterior.

### Pruebas
- Pruebas JVM para fallback de historias antiguas/desconocidas, claves únicas, tamaño compacto y distinción entre terror y fantasía oscura.
- CI y revisión de APK pendientes. No validado en dispositivo.
