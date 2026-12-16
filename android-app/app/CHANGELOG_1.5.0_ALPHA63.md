# HYBRID AI Story Engine · Alpha 63

## Continuidad persistente y storyline opcional

- Añade un campo opcional para pegar una storyline o argumento preparado al crear una historia.
- Persiste la storyline en la bóveda cifrada por historia; las historias anteriores se migran con una storyline vacía.
- El Narrador recibe la storyline como guía flexible, nunca como guion obligatorio. No puede forzar decisiones del protagonista ni adelantar giros antes de tiempo.
- El Orquestador recibe una referencia breve a la storyline para mantener las tramas pendientes y su continuidad.
- Extrae la selección de conocimiento del Orquestador a un puente local, ligero y síncrono para el Narrador. No requiere otra inferencia ni espera al Orquestador.
- Si no se encuentra un bloque específico, el Narrador recibe un resumen general acotado, sin inyectar indiscriminadamente secretos o fichas de personajes.
- Mantiene las reglas v5 de acciones transitorias: los abrazos, contactos y gestos no deben repetirse indefinidamente ni requerir siempre una orden literal para evolucionar.
- Incluye recuperación de memoria pendiente al reabrir historias o cargar el Orquestador, usando el historial y el cursor persistidos.
- Confirma en disco las respuestas terminadas del Narrador antes de liberar el turno.
- Lee los documentos de conocimiento de cada historia como una instantánea coherente.

## Rendimiento y compatibilidad

- No modifica el modelo, cuantización, sampling, KV cache, batch/microbatch, perfiles de hilos ni umbrales térmicos.
- La storyline solo añade contexto cuando el usuario la proporciona.
- El puente Narrador-Orquestador usa recuperación léxica local y memoria ya cargada; no añade llamadas de inferencia.
- La variante ARM I8MM experimental y su fallback ARMv8 básico se mantienen desde Alpha61.

## Validación pendiente

- Compilación y pruebas JVM en GitHub Actions.
- Inspección de ambas bibliotecas CPU ARM en la APK, tamaño, manifest y firma.
- Prueba manual agrupada en Samsung S24 Ultra: persistencia tras cerrar/abrir, recuperación pendiente, storyline opcional y continuidad de acciones.
