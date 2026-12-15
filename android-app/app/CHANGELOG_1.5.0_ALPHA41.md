# HYBRID AI Story Engine · Alpha 1.5.0-alpha.41

## Alpha56 · Límites de conocimiento e identidad

- Se añade el campo opcional `known_by` a cada bloque de memoria segmentada. El dato queda vinculado a los personajes que realmente lo conocen.
- Los bloques de relación, secretos y conocimiento privado solo se recuperan cuando la escena menciona a un personaje incluido en `known_by`. Un propietario no se considera automáticamente conocedor de un secreto.
- Los bloques de personaje mantienen el aislamiento por propietario. Los hechos generales del mundo siguen disponibles como contexto compartido.
- El Orquestador recibe un esquema explícito para separar sujeto (`owner`) y conocimiento (`known_by`), y para dejar la lista vacía cuando no exista evidencia sobre quién conoce el dato.
- La memoria de identidades presenta por separado los datos confirmados y las posibilidades no confirmadas. Las hipótesis ya no se ofrecen como alias utilizables por el Narrador.
- Las instrucciones persistentes de personalidad solo pueden dirigirse a identidades confirmadas.
- Se añade cobertura JVM para aislamiento de conocimiento, persistencia JSON y protección frente a identidades probables.
- Se incorpora una implementación JSON real al classpath de tests JVM para evitar el stub de Android que provocó el fallo de la prueba de serialización en Alpha55.

## Alcance

No se modifican modelos GGUF, cuantización, inferencia nativa, sampling, contexto, KV cache, hilos, batch ni política térmica. El cambio se limita a memoria, continuidad e identidad.

## Validación pendiente

- Suite JVM y compilación Android en GitHub Actions.
- Revisión automatizada de compatibilidad JSON y de los bloques antiguos sin `known_by`.
- No se solicita prueba manual hasta disponer de una compilación validada.
