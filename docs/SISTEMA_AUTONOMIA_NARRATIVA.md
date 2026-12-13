# HYBRID AI Story Engine · Sistema de autonomía narrativa

Estado: decisión de producto aprobada; implementación pendiente.

## Objetivo

La autonomía de la IA debe ser configurable por el usuario en cada historia o partida. No será un ajuste global obligatorio ni un comportamiento fijo de la aplicación. Cada historia guardará su propia configuración y podrá modificarse en cualquier momento, incluso con una aventura ya empezada.

## Controles por historia

### 1. Modo narrativo

Ofrecer tres preajustes editables:

- **Interactivo:** el Narrador presenta la situación y espera las decisiones del usuario con mayor frecuencia. Los personajes no jugadores siguen teniendo iniciativa, pero la historia deja más espacio a la intervención del jugador.
- **Equilibrado:** la historia avanza por iniciativa del Narrador y de los personajes, alternando escenas desarrolladas con oportunidades claras para intervenir. Debe ser el valor predeterminado recomendado.
- **Autónomo:** el mundo y los personajes pueden iniciar y desarrollar escenas, conversaciones, conflictos y acontecimientos sin necesitar una instrucción en cada paso. El sistema debe seguir dejando al usuario intervenir cuando quiera.

Los preajustes son puntos de partida, no perfiles rígidos.

### 2. Nivel de iniciativa

Añadir un control graduable de autonomía (0–100 %) para ajustar cuánto contenido y cuánta iniciativa aporta la IA:

- Valores bajos: respuestas más reactivas, turnos más breves y pausas frecuentes para pedir decisiones.
- Valores medios: iniciativa compartida, escenas con desarrollo moderado y pausas naturales.
- Valores altos: más iniciativa de personajes no jugadores, acontecimientos y progresión autónoma de escenas.

El porcentaje debe traducirse a instrucciones y límites concretos del motor, no quedarse en un número decorativo.

### 3. Autonomía separada por ámbito

Permitir ajustar por separado, al menos:

- **Narrador:** cuánto puede hacer avanzar escenas, introducir acontecimientos y resolver transiciones.
- **Personajes no jugadores:** cuánto pueden iniciar conversaciones, actuar por objetivos propios, relacionarse entre sí y tomar decisiones.
- **Mundo:** cuánto pueden evolucionar las circunstancias, facciones, lugares y tramas fuera de la presencia directa del protagonista.
- **Ritmo de intervención:** con qué frecuencia la IA debe detenerse y ofrecer al usuario una oportunidad de actuar.

Estos controles pueden presentarse en un panel avanzado para no recargar la configuración inicial.

## Límites de control del usuario

- La IA nunca decide por el personaje del usuario sus acciones voluntarias, palabras, pensamientos, sentimientos ni decisiones importantes.
- El usuario puede interrumpir una escena autónoma, responder o tomar el control en cualquier momento.
- Los personajes no jugadores pueden tener iniciativa, pero deben respetar su personalidad, conocimientos, motivaciones, límites y continuidad.
- Los acontecimientos importantes que alteren sustancialmente el canon deben registrarse y, si así lo configura el usuario, solicitar confirmación.
- La autonomía no autoriza a saltarse límites de contenido, privacidad, costes ni aprobaciones de generación visual.
- El modo autónomo no debe iniciar llamadas a servicios externos ni generar imágenes de pago sin aprobación expresa.

## Persistencia y alcance

- La configuración se guarda dentro de cada historia/partida.
- Crear una historia nueva permite elegir una configuración distinta.
- Cambiar la configuración de una historia no modifica las demás.
- El usuario puede ajustar los controles durante la partida sin reiniciar ni perder el contexto.
- Debe existir una acción para restaurar los valores recomendados.
- En Writer Studio, ofrecer una configuración equivalente adaptada al trabajo literario: iniciativa para sugerir/desarrollar escenas, proponer acciones de personajes y detectar evolución del mundo, manteniendo siempre la autoría y aprobación final del escritor.

## Comportamiento técnico esperado

El motor debe convertir los ajustes en instrucciones diferenciadas para Narrador y Orquestador. La memoria y el estado de la historia deben permitir que el sistema distinga entre:

1. Acciones y decisiones del personaje del usuario, que solo controla el usuario.
2. Acciones de personajes no jugadores, que pueden ser autónomas según la configuración.
3. Evolución del mundo y acontecimientos fuera de escena, sujetos al nivel de autonomía.
4. Cambios del canon y consecuencias duraderas, que deben registrarse y respetar las reglas de aprobación.

El sistema debe evitar bucles de conversación autónoma interminables. La ejecución autónoma debe avanzar en unidades acotadas (por ejemplo, una escena o un número limitado de intercambios), comprobar si corresponde devolver el turno al usuario y permitir detenerse de inmediato. Los límites de longitud, tiempo, batería y memoria del dispositivo deben respetarse.

## Criterios de aceptación

- Cada historia dispone de sus propios ajustes de autonomía.
- Se puede seleccionar Interactivo, Equilibrado o Autónomo y modificar el nivel graduable.
- Los controles avanzados permiten ajustar Narrador, personajes no jugadores, mundo y frecuencia de pausas.
- La configuración persiste al cerrar y volver a abrir la aplicación.
- Los cambios se aplican sin reiniciar la historia.
- La IA nunca toma el control del personaje del usuario.
- El modo autónomo progresa en unidades limitadas y devuelve el control de forma natural.
- No se realizan llamadas online, gastos ni generación de imágenes sin la aprobación correspondiente.
- Writer Studio reutiliza el principio de autonomía configurable sin quitar al autor el control del manuscrito y del canon.
