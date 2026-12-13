# HYBRID AI Story Engine · Arquitectura híbrida y sistema visual

Estado: decisiones de producto aprobadas; implementación pendiente salvo donde ya exista soporte en la app.

## 1. Dirección del producto

HYBRID AI Story Engine será una aplicación Android local-first con capacidades online opcionales. No se abandona el juego offline. La conexión se utilizará para capacidades que se beneficien de modelos o servicios externos, especialmente generación visual y creación avanzada de personajes.

La aplicación debe seguir siendo útil sin conexión: historias, chat narrativo, memoria, continuidad, personajes guardados y biblioteca local deben poder consultarse y utilizarse offline con los modelos locales disponibles.

La experiencia tendrá dos grandes espacios sobre un mismo núcleo compartido:
- **Story Mode:** rol e historias interactivas, personajes autónomos, decisiones, escenas e imágenes contextuales.
- **Writer Studio:** desarrollo de novelas, capítulos, escenas, personajes, mundos, continuidad y revisión literaria.

No se crearán dos motores independientes. Ambos modos compartirán el motor narrativo, memoria, canon, personajes, biblioteca y sistema visual, con herramientas y espacios de trabajo adaptados a cada actividad.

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

## 5. Character Studio: creación iterativa y personalidad adaptativa

Character Studio debe ser un creador asistido, no un simple formulario. El usuario podrá escribir una descripción libre, completar campos individuales o combinar ambos métodos. La IA podrá convertir esa idea en una ficha estructurada y editable.

### 5.1 Generar, comparar y regenerar

- Generar una o varias propuestas de personaje a partir de la descripción y del contexto de la historia.
- Regenerar alternativas para explorar conceptos diferentes sin tener que empezar desde cero.
- Comparar versiones y seleccionar la favorita como personaje definitivo.
- Regenerar solo una parte: apariencia, personalidad, trasfondo, voz, objetivos, relaciones o historia personal.
- Mantener bloqueados los campos que el usuario ya haya aprobado, para que una regeneración parcial no los cambie.
- Permitir combinar elementos de distintas propuestas y guardar versiones anteriores para recuperarlas.
- La generación de retratos podrá integrarse con Visual Studio, respetando el estilo global y las referencias visuales de la historia.

### 5.2 Personalidad configurable

La ficha permitirá definir, entre otros aspectos:
- Rasgos principales y secundarios, virtudes, defectos y contradicciones.
- Temperamento, humor, valores, principios, miedos y motivaciones.
- Sociabilidad, confianza, afectividad, agresividad, curiosidad, ambición y prudencia.
- Forma de hablar, vocabulario, ritmo, gestos y expresividad.
- Objetivos, límites, secretos, deseos y conflictos internos.

La configuración podrá hacerse con descripciones en lenguaje natural, etiquetas y controles graduables. Se podrán ofrecer arquetipos como punto de partida, pero nunca deberán limitar la personalización.

### 5.3 Adaptación a la trama sin perder identidad

Separar claramente tres capas:
1. **Núcleo canónico:** identidad, rasgos esenciales, valores profundos, pasado y límites definidos por el autor. No se modifica automáticamente.
2. **Estado dinámico:** emociones, confianza, heridas, conocimientos, objetivos inmediatos y relaciones en el momento actual.
3. **Evolución narrativa:** cambios duraderos justificados por acontecimientos, decisiones y experiencias de la historia.

El personaje debe adaptar sus reacciones y prioridades al contexto de la trama, las relaciones y los acontecimientos, sin convertirse en alguien distinto de forma arbitraria. La evolución puede ser gradual y coherente, pero los cambios importantes deben quedar registrados y ser revisables por el usuario.

El usuario podrá elegir el grado de autonomía evolutiva: desde personalidad muy estable hasta evolución más flexible. También podrá aceptar, rechazar o editar propuestas de cambio relevantes.

### 5.4 Guardado y reutilización

- Los personajes aprobados se guardan en la biblioteca local y pueden reutilizarse en distintas historias mediante copias o plantillas.
- Cada historia conserva su propia evolución y estado de los personajes, sin alterar la ficha original reutilizable.
- Las fichas, versiones, relaciones y cambios relevantes estarán disponibles offline una vez guardados.

## 6. Writer Studio

Writer Studio será el espacio de trabajo literario que utiliza el mismo motor narrativo. Debe contemplar:
- Organización por proyectos, libros, partes, capítulos y escenas.
- Fichas de personajes, relaciones, cronología y enciclopedia del mundo.
- Notas de autor, objetivos de cada escena y seguimiento de tramas.
- Revisión de continuidad, contradicciones, cabos sueltos, ritmo y evolución de personajes.
- Control de versiones y cambios del canon.
- Exportación de manuscritos a formatos habituales, como DOCX, EPUB y PDF.

La IA puede proponer, desarrollar, analizar y revisar, pero el escritor conserva la decisión final sobre el texto y el canon.

## 7. Tamaño, rendimiento y almacenamiento

- Mantener la APK base lo más ligera posible.
- Evitar incluir los modelos de texto o imagen dentro del APK si ello provoca un instalador excesivamente grande. Distribuir los modelos locales como paquetes opcionales o permitir su instalación/gestión separada.
- Permitir instalar solo el Narrador o ambos modelos locales, según las capacidades y preferencias del dispositivo.
- Cargar y descargar modelos según la tarea y la memoria disponible; evitar inferencias concurrentes que saturen la RAM.
- Las imágenes se generan online inicialmente, se descargan y se guardan localmente para su consulta offline.
- Informar antes de operaciones que consuman créditos, datos móviles o espacio significativo.

## 8. Privacidad y comportamiento sin conexión

- El modo offline no debe realizar llamadas de red ni enviar contenido de historias.
- Las funciones online deben estar claramente identificadas y activarse solo cuando el usuario las invoque o apruebe.
- Antes de enviar contexto a un proveedor externo, informar de qué contenido se compartirá y permitir controlar el contexto enviado.
- Las historias, memorias, fichas y galerías se conservan localmente, con los mecanismos de protección y cifrado propios de la aplicación.
- Si no hay conexión o falla un proveedor, la historia debe seguir disponible y el chat local no debe quedar bloqueado.

## 9. Prioridad de implementación

1. Mantener estable el chat narrativo local, la memoria y la continuidad.
2. Diseñar interfaces desacopladas para proveedores de texto e imagen, sin acoplar la lógica narrativa a un proveedor concreto.
3. Consolidar el modelo de datos de personajes con núcleo canónico, estado dinámico y evolución.
4. Implementar Character Studio: generación, variantes, comparación, regeneración parcial y personalidad configurable.
5. Implementar Visual Studio, referencias visuales y estilo global por historia.
6. Añadir la acción “Generar imagen” en cualquier punto del chat.
7. Añadir detección de momentos visuales y sugerencias que siempre requieran aprobación manual.
8. Desarrollar Writer Studio sobre los componentes compartidos.
9. Añadir galería local y pruebas de continuidad visual, privacidad, modo avión y recuperación ante fallos.

## 10. Criterios de aceptación del flujo visual

- Se puede solicitar manualmente una imagen desde cualquier punto del chat.
- Una sugerencia automática no genera nada hasta que el usuario la acepta.
- La imagen se asocia a la escena y aparece en el historial.
- El estilo global y las referencias canónicas se incluyen en el contexto de generación.
- El usuario puede elegir proveedor/modelo o delegar la selección al sistema.
- La conversación y el historial siguen funcionando offline; la generación online se indica como no disponible sin conexión.
- Un fallo del proveedor de imágenes no interrumpe ni altera el turno narrativo.

## 11. Criterios de aceptación del Character Studio

- Se puede crear un personaje a partir de texto libre y obtener una ficha editable.
- Se pueden generar y comparar alternativas, elegir una y conservar versiones anteriores.
- Se puede regenerar un campo sin modificar los campos bloqueados.
- La personalidad se puede configurar con texto y controles graduables.
- El núcleo canónico no se altera por la evolución automática de la trama.
- El estado dinámico y los cambios duraderos quedan registrados por separado.
- El usuario puede revisar y controlar el grado de evolución del personaje.
- Los personajes guardados pueden reutilizarse offline y cada historia mantiene su propia evolución.


## 12. Configuración de contenido narrativo adulto

Decisión de producto aprobada: cada historia tendrá controles de contenido independientes, configurables al crearla y modificables durante la partida. Estos controles afectan a las instrucciones narrativas y a la selección del modelo, pero no garantizan por sí solos que un modelo sea capaz de producir todos los niveles de detalle solicitados.

### 12.1 Controles por historia

- **Escenas sexuales:** desactivadas; romance/sensualidad sin descripción gráfica; o activadas para ficción sexual explícita entre personajes adultos y con consentimiento.
- **Violencia narrativa:** suave; intensa; o gráfica/ explícita, dentro del contexto de ficción.
- **Selección del Narrador:** automática según los ajustes de la historia y los modelos instalados, o manual por parte del usuario.
- **Modelo adulto opcional:** se ofrece como paquete separado y descargable, nunca incluido obligatoriamente en la APK base. La app muestra compatibilidad, tamaño, requisitos y limitaciones conocidas antes de instalarlo.
- Los ajustes se guardan en la configuración de cada historia y no cambian otras historias.

### 12.2 Comportamiento del motor

- Si el usuario activa contenido adulto y el Narrador actual no es compatible o no ofrece resultados adecuados, el sistema puede recomendar un modelo alternativo, pero no descargarlo ni cambiarlo sin autorización.
- Si el modelo alternativo no está instalado, se informa claramente y se permite continuar con el modelo disponible o cancelar.
- El Orquestador, la memoria y la continuidad permanecen independientes del Narrador seleccionado.
- Los cambios de modelo se realizan entre turnos, evitando sustituir el modelo durante una generación.
- Los controles de contenido nunca permiten representar como adultos a personajes menores; el contenido sexual se limita a personajes adultos y situaciones consensuadas.
- La selección del modelo y los ajustes de contenido no deben enviar historias a servicios externos. Cualquier proveedor online requerirá una acción explícita y un aviso del contexto que se compartirá.

### 12.3 Criterios de aceptación

- Cada historia conserva sus propios ajustes de contenido.
- El usuario puede cambiar los controles en cualquier momento.
- El modelo adulto es opcional, independiente y no aumenta el tamaño inicial de la APK.
- El sistema no descarga modelos, consume créditos ni cambia de proveedor sin consentimiento.
- Si no existe un modelo compatible instalado, la aplicación explica la limitación sin bloquear el resto de la historia.
