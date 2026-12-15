# HYBRID AI Story Engine — Dirección de producto y hoja de ruta

**Estado:** propuesta de producto aprobada para orientar el desarrollo.  
**Base técnica de referencia:** Android local-first, Kotlin/Compose, llama.cpp por JNI y almacenamiento cifrado con Android Keystore.  
**Regla de entrega:** todo cambio se desarrolla en una rama experimental y PR draft; no se fusiona en `main` sin autorización explícita.

## 1. Visión

HYBRID AI Story Engine será un espacio narrativo para crear y vivir historias largas con personajes consistentes, memoria revisable y control creativo del usuario. No debe limitarse a responder mensajes: debe ayudar a sostener un mundo ficticio que conserva su historia, relaciones, reglas y consecuencias.

La ventaja buscada es combinar:
- Experiencia de roleplay inmersiva y continua.
- Memoria y canon estructurados que el usuario puede inspeccionar y corregir.
- Personajes con identidad estable y evolución motivada por acontecimientos.
- Ejecución local y privada como camino principal.
- Herramientas visuales y de escritura integradas sin obligar a usar servicios externos.

## 2. Principios no negociables

1. **Local-first real.** La historia, el chat, el canon y los personajes deben seguir funcionando sin conexión.
2. **Sin APIs de texto de pago obligatorias.** No diseñar el producto alrededor de costes recurrentes por mensaje.
3. **Privacidad por defecto.** El contenido narrativo no sale del dispositivo salvo una acción online explícita, informada y aprobada.
4. **Control del autor/jugador.** La IA propone; el usuario conserva la última palabra sobre canon, evolución importante y generación visual.
5. **Calidad antes que cantidad.** No añadir módulos grandes mientras el chat central, la memoria y la continuidad no sean fiables.
6. **APK ligera.** Los modelos GGUF y recursos visuales pesados se descargan o importan como recursos opcionales, nunca se incrustan en el instalador base.
7. **Rendimiento sostenible.** Optimizar TTFT y fluidez sin perseguir velocidad a costa de temperatura, batería, estabilidad o calidad.
8. **Arquitectura modular.** Compartir motor, memoria, canon y biblioteca entre Story Mode y Writer Studio.
9. **Transparencia.** Distinguir funciones implementadas, experimentales y planificadas. No presentar documentación como funcionalidad ya disponible.

## 3. Producto por etapas

### Etapa 0 — Fiabilidad del motor local (actual)

Objetivo: hacer que el núcleo Android sea estable, medible y sostenible.

Trabajo:
- Mantener Narrador local como ruta principal de cada turno.
- Mantener la caché KV y verificar su reutilización con diagnósticos.
- Medir por separado TTFT, prefill, generación, tokens nuevos, tokens reutilizados y tiempos de carga.
- Investigar el reparto real de tensores entre CPU y CPU_KLEIDIAI antes de cambiar cuantización, backend o parámetros.
- Conservar perfiles térmicos conservadores y protección térmica.
- Evitar cargar dos modelos simultáneamente si el dispositivo no dispone de memoria suficiente.
- Crear pruebas repetibles con prompts de longitud controlada y primer/segundo turno en la misma historia.

Criterios de salida:
- Sin cierres inesperados ni corrupción de historial.
- Caché KV validada en turnos consecutivos.
- TTFT y velocidad medidos con prompts comparables.
- Temperatura y consumo aceptables durante sesiones repetidas.
- El modo avión no rompe las funciones narrativas.

### Etapa 1 — Story Mode sólido (primera prioridad de producto)

Objetivo: convertir el chat actual en una experiencia narrativa persistente.

Trabajo:
- Separar claramente historia, mensajes, canon, memoria y estado de escena.
- Continuidad fiable al reabrir una historia y después de muchos turnos.
- Controles claros para continuar, regenerar, editar y eliminar intervenciones.
- Respetar la agencia del protagonista: no escribir decisiones, pensamientos ni diálogo del personaje controlado por el usuario.
- Mantener voces diferenciadas y evitar repeticiones/resúmenes innecesarios.
- Preparar historias largas mediante resúmenes por capítulo y recuperación selectiva de contexto.

Criterios de salida:
- Una historia de 100+ mensajes puede retomarse sin perder hechos importantes.
- El Narrador distingue lo que sabe cada personaje.
- Borrar o regenerar mensajes no deja recuerdos huérfanos.
- El usuario puede inspeccionar y corregir los datos persistentes.

### Etapa 2 — Memoria narrativa y canon fiable

La memoria debe dividirse en capas, no depender de un único resumen de texto:

1. **Memoria inmediata:** últimos mensajes y estado de la escena actual.
2. **Memoria episódica:** acontecimientos concretos, con capítulo, momento, participantes y consecuencias.
3. **Memoria semántica:** identidades, rasgos, relaciones, lugares, reglas del mundo y conocimientos.
4. **Canon confirmado:** hechos aprobados o establecidos explícitamente por el usuario.
5. **Tramas abiertas:** promesas, misterios, conflictos y preguntas sin resolver.

Cada dato persistente debe poder registrar:
- Identificador estable.
- Tipo y contenido atómico.
- Personajes y entidades relacionadas.
- Procedencia: usuario, diálogo, inferencia del modelo o edición manual.
- Estado: propuesto, confirmado, rechazado o sustituido.
- Confianza y fecha/turno de origen.
- Capítulo o escena de referencia.

Reglas:
- Una inferencia no se convierte silenciosamente en canon.
- Las propuestas del Orquestador requieren revisión cuando afecten a hechos relevantes.
- Las contradicciones se señalan con evidencias, no se resuelven inventando.
- Al borrar mensajes, se invalidan o reconstruyen los recuerdos derivados.
- La recuperación debe seleccionar datos pertinentes para la escena, evitando inyectar toda la memoria en cada prompt.

### Etapa 3 — Personajes vivos y Character Studio

Cada personaje tendrá tres capas distintas:

**Núcleo canónico**
- Identidad, apariencia, historia personal, valores, límites, rasgos estables, voz y conocimientos de base.
- No se modifica automáticamente.

**Estado dinámico**
- Emoción actual, confianza, relación con otros, objetivos inmediatos, heridas, ubicación y conocimientos adquiridos.
- Puede cambiar durante la historia, con evidencia narrativa.

**Evolución**
- Cambios duraderos motivados por experiencias y decisiones.
- Cada cambio importante registra acontecimiento de origen y puede revisarse, editarse, aceptar o revertirse.

Character Studio permitirá:
- Crear desde texto libre o ficha guiada.
- Generar y comparar alternativas.
- Regenerar campos concretos sin tocar campos bloqueados.
- Configurar personalidad, voz, objetivos, motivaciones, miedos y contradicciones.
- Guardar versiones y reutilizar plantillas.
- Ajustar la autonomía evolutiva sin perder el núcleo canónico.

Los personajes secundarios deben tener objetivos y conocimientos propios; no deben limitarse a estar de acuerdo con el protagonista.

### Etapa 4 — Orquestador bajo demanda

El Orquestador no debe intervenir obligatoriamente en cada mensaje.

Se invocará cuando exista una razón clara:
- Acontecimiento importante.
- Cambio de relación o estado persistente.
- Nuevo dato de canon.
- Cierre o apertura de trama.
- Cambio de capítulo.
- Revisión solicitada por el usuario.
- Detección de contradicción o necesidad de consolidar recuerdos.

El Narrador debe responder primero siempre que sea posible. La actualización de memoria será asíncrona respecto a la experiencia visible, con recuperación ante fallos y sin bloquear la conversación. Si el Orquestador no está cargado, el chat básico seguirá funcionando.

### Etapa 5 — Visual Style Studio

Objetivo: que cada historia tenga una identidad visual coherente.

Requisitos:
- Un estilo global por historia.
- Selección manual de proveedor/modelo o selección automática según el estilo.
- Control de consistencia entre preservación estricta de identidad y variación artística.
- Referencias visuales persistentes por personaje.
- Galería organizada por historia, capítulo, personaje y escena.
- Metadatos de prompt, modelo/proveedor y referencias usados.

En el chat:
- El usuario puede pedir una imagen en cualquier momento.
- El sistema puede sugerir momentos visualmente relevantes.
- Ninguna sugerencia genera una imagen sin aprobación expresa.
- El prompt es revisable antes de consumir recursos.
- Las imágenes se vinculan al mensaje, escena, capítulo e historia.

No incluir modelos de imagen pesados en la APK. Los proveedores serán opcionales; el chat narrativo debe funcionar sin ellos.

### Etapa 6 — Writer Studio

Se construirá sobre los mismos servicios compartidos de Story Mode:
- Proyectos, libros, partes, capítulos y escenas.
- Personajes, relaciones, cronología, mundo y notas.
- Objetivos por escena y seguimiento de tramas.
- Revisión de continuidad, contradicciones, ritmo y evolución.
- Versiones recuperables.
- Exportación DOCX, EPUB y PDF.

Writer Studio llegará después de demostrar que el motor narrativo y la memoria son sólidos.

## 4. Arquitectura objetivo

Separar responsabilidades en módulos pequeños y testeables:

- **Narrative Engine:** construcción de prompts, turnos, streaming y reglas narrativas.
- **Model Runtime:** carga, descarga, perfiles térmicos, JNI, cancelación y métricas.
- **Story Repository:** historias, mensajes, escenas y capítulos.
- **Memory Engine:** extracción, validación, indexación y recuperación de recuerdos.
- **Canon Service:** hechos confirmados, propuestas, procedencia y conflictos.
- **Character Engine:** ficha canónica, estado dinámico, relaciones y evolución.
- **Orchestration Policy:** decide cuándo necesita intervenir el Orquestador.
- **Visual Provider Interface:** adaptadores opcionales para proveedores de imagen.
- **Library:** personajes reutilizables, referencias, imágenes y recursos.
- **Privacy Layer:** cifrado, exportación, permisos y control explícito de operaciones online.

Story Mode y Writer Studio consumirán estos servicios compartidos. La interfaz no debe contener reglas de memoria o canon que deban duplicarse en otros espacios.

## 5. Experiencia y rendimiento

- Priorizar que el usuario vea pronto el primer texto, no solo aumentar tokens por segundo.
- Reducir el tamaño del prompt mediante memoria selectiva, no eliminando instrucciones esenciales.
- Conservar KV reuse cuando el prefijo sea idéntico.
- No ejecutar Narrador y Orquestador en paralelo por defecto.
- No cambiar hilos, batch, microbatch, cuantización o backend sin pruebas comparables.
- Ofrecer generación cancelable y guardar texto parcial de forma segura.
- Mostrar estados comprensibles, sin exponer diagnósticos técnicos al usuario final.
- Probar sesiones de varios turnos, no solo una generación aislada.

## 6. Privacidad y seguridad

- Historias y memorias cifradas localmente.
- Revisar ciclo completo de claves, restauración, copias, exportación y borrado.
- Biometría como control de acceso de interfaz, sin confundirla con el propio cifrado.
- No solicitar permiso de Internet en la app base si no es necesario.
- Las funciones online deben estar separadas y claramente señaladas.
- Antes de enviar contexto a un proveedor externo, indicar qué contenido se comparte y permitir limitarlo.
- Probar en modo avión y comprobar que no se filtra contenido narrativo.

## 7. Validación con usuarios

Antes de ampliar el alcance:
- Probar con 20–30 aficionados al roleplay y escritura interactiva.
- Observar sesiones reales sin explicar previamente la arquitectura.
- Evaluar continuidad en historias largas, personalidad de secundarios, control del protagonista y facilidad de uso.
- Registrar TTFT, estabilidad, temperatura, batería, fallos de memoria y correcciones manuales.
- Comparar la experiencia con alternativas locales y servicios de roleplay existentes.
- Priorizar problemas observados, no funciones que parezcan atractivas en una lista.

## 8. Qué no hacer todavía

- No convertir el producto en una plataforma dependiente de APIs de texto de pago.
- No cargar siempre ambos modelos si el coste de RAM es alto.
- No añadir Writer Studio completo antes de resolver continuidad.
- No generar imágenes automáticamente ni consumir créditos sin aprobación.
- No incrustar modelos grandes en el APK.
- No introducir agentes autónomos complejos antes de tener memoria y canon fiables.
- No optimizar benchmarks sacrificando la experiencia térmica.
- No marcar una función como terminada solo porque exista un documento o una maqueta.

## 9. Estado real y seguimiento

Cada hito debe etiquetarse como:
- **Implementado:** existe en el código y ha pasado pruebas.
- **Experimental:** existe en una rama/PR y requiere validación.
- **Planificado:** aprobado como dirección, todavía no implementado.
- **Bloqueado:** depende de una decisión, recurso o prueba pendiente.

La hoja de ruta se actualizará tras cada prueba del usuario. Las decisiones de producto no autorizan por sí solas a fusionar cambios en `main`.
