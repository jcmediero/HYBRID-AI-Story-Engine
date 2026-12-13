# HYBRID AI Story Engine · Arquitectura híbrida y sistema visual

Estado: decisiones de producto aprobadas; implementación pendiente salvo donde ya exista soporte en la app.

## 1. Dirección del producto

HYBRID AI Story Engine será una aplicación Android local-first con capacidades online opcionales. No se abandona el juego offline. La conexión se utilizará para capacidades que se beneficien de modelos o servicios externos, especialmente generación visual y creación avanzada de personajes.

La aplicación debe seguir siendo útil sin conexión: historias, chat narrativo, memoria, continuidad, personajes guardados y biblioteca local deben poder consultarse y utilizarse offline con los modelos locales disponibles.

## 2. Motores desacoplados

Separar mediante interfaces los siguientes subsistemas para permitir cambiar modelos y proveedores sin rehacer la aplicación:

- Motor narrativo local: Narrador y Orquestador GGUF independientes.
- Gestor de memoria, canon, personajes, relaciones, cronología, capítulos e historial.
- Character Studio: creación y edición de personajes con asistencia de IA local u online.
- Visual Studio / Scene Visual Generator: prompts, referencias, generación y archivo de imágenes.
- Capa de proveedores IA: adaptadores intercambiables para servicios de texto e imagen.

La app base no debe incluir obligatoriamente pesos de modelos generativos de imagen. Los proveedores de imagen serán opcionales y configurables. La generación local de imágenes podrá estudiarse como módulo futuro independiente.

## 3. Generación visual dentro del chat

Decisión aprobada por el usuario:

- Modo de generación: **ambos**. El usuario puede solicitar una imagen manualmente desde cualquier punto de la conversación; además, el sistema puede detectar momentos visualmente relevantes y proponer una ilustración.
- Política de intervención automática: **manual / requiere aprobación**. Las sugerencias automáticas nunca deben generar imágenes por sí solas. El usuario debe aceptar expresamente cada propuesta antes de iniciar la generación.
- Debe existir una acción contextual para ilustrar una escena o momento concreto sin abandonar el chat.
- La imagen generada se muestra dentro de la conversación y queda vinculada al mensaje, escena, capítulo e historia correspondientes.
- No se deben generar imágenes automáticamente ni consumir créditos/recursos sin aprobación expresa del usuario.

Flujo previsto:
1. El usuario pulsa “Generar imagen” en el chat o el detector de escenas presenta una sugerencia.
2. El sistema reúne contexto relevante: descripción de escena, personajes presentes, apariencia canónica, vestuario, expresiones, ubicación, acción y estilo visual global.
3. El usuario puede revisar/ajustar el prompt y confirmar.
4. El proveedor seleccionado genera la imagen.
5. La imagen, prompt, proveedor/modelo, referencias y vínculo con la escena se archivan en la biblioteca local de la historia.

## 4. Requisitos del Visual Studio

Se mantienen los requisitos previamente acordados:

- Un único estilo visual global por historia, modificable por el usuario.
- Selección de modelo/proveedor de imagen manual o selección automática según el estilo solicitado.
- Consistencia visual configurable entre preservación estricta de identidad y variación artística flexible, mediante un control deslizante.
- Referencias visuales persistentes por personaje y posibilidad de cambios dinámicos controlados.
- Reutilización de referencias y descripciones canónicas para conservar identidad, rostro, rasgos, vestuario y otros atributos reconocibles.
- Galería de imágenes por historia, capítulo, personaje y escena; cada elemento conserva su contexto y prompt.

## 5. Character Studio

La creación avanzada de personajes podrá utilizar IA online opcional y, cuando sea viable, el modelo local. Debe permitir construir y editar nombre, descripción física, personalidad, voz, objetivos, trasfondo, relaciones, límites narrativos y mensaje/escenario inicial. Los resultados se guardan localmente y deben poder utilizarse offline después de su creación.

Los personajes deben poder evolucionar durante las historias sin sobrescribir accidentalmente sus rasgos canónicos; los cambios relevantes se registrarán como estado, recuerdos o eventos.

## 6. Tamaño, rendimiento y almacenamiento

- Mantener la APK base lo más ligera posible.
- Evitar incluir los modelos de texto o imagen dentro del APK si ello provoca un instalador excesivamente grande. Distribuir los modelos locales como paquetes opcionales o permitir su instalación/gestión separada.
- Permitir instalar solo el Narrador o ambos modelos locales, según las capacidades y preferencias del dispositivo.
- Cargar y descargar modelos según la tarea y la memoria disponible; evitar inferencias concurrentes que saturen la RAM.
- Las imágenes se generan online inicialmente, se descargan y se guardan localmente para su consulta offline.
- Informar antes de operaciones que consuman créditos, datos móviles o espacio significativo.

## 7. Privacidad y comportamiento sin conexión

- El modo offline no debe realizar llamadas de red ni enviar contenido de historias.
- Las funciones online deben estar claramente identificadas y activarse solo cuando el usuario las invoque o apruebe.
- Antes de enviar contexto a un proveedor externo, informar de qué contenido se compartirá y permitir controlar el contexto enviado.
- Las historias, memorias, fichas y galerías se conservan localmente, con los mecanismos de protección y cifrado propios de la aplicación.
- Si no hay conexión o falla un proveedor, la historia debe seguir disponible y el chat local no debe quedar bloqueado.

## 8. Prioridad de implementación

1. Mantener estable el chat narrativo local, la memoria y la continuidad.
2. Diseñar interfaces desacopladas para proveedores de texto e imagen, sin acoplar la lógica narrativa a un proveedor concreto.
3. Implementar Character Studio y el modelo de datos de personajes.
4. Implementar Visual Studio, referencias visuales y estilo global por historia.
5. Añadir la acción “Generar imagen” en cualquier punto del chat.
6. Añadir detección de momentos visuales y sugerencias que siempre requieran aprobación manual.
7. Añadir galería local y pruebas de continuidad visual, privacidad, modo avión y recuperación ante fallos.

## 9. Criterios de aceptación del flujo visual

- Se puede solicitar manualmente una imagen desde cualquier punto del chat.
- Una sugerencia automática no genera nada hasta que el usuario la acepta.
- La imagen se asocia a la escena y aparece en el historial.
- El estilo global y las referencias canónicas se incluyen en el contexto de generación.
- El usuario puede elegir proveedor/modelo o delegar la selección al sistema.
- La conversación y el historial siguen funcionando offline; la generación online se indica como no disponible sin conexión.
- Un fallo del proveedor de imágenes no interrumpe ni altera el turno narrativo.
