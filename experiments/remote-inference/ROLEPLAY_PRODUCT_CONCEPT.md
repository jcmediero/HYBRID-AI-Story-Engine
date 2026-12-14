# HYBRID AI · Concepto de experiencia de roleplay

Documento de producto para orientar el experimento. Inspiración funcional: plataformas de roleplay con personajes, modelos intercambiables y herramientas de continuidad. No pretende copiar marca, interfaz ni contenido propietario de SpicyChat.

## Principios

1. La historia y sus datos pertenecen al usuario.
2. El usuario elige cómo se genera: modelo local, proveedor remoto o selección automática.
3. Cambiar de modelo no debe borrar la conversación ni romper la continuidad.
4. La generación debe mostrarse en streaming desde el primer fragmento.
5. El modo offline debe seguir disponible como motor alternativo.
6. Coste, privacidad, límites y ubicación de procesamiento deben ser visibles.

## Experiencia objetivo

### Personajes
- Catálogo de personajes propios y, si se desarrolla más adelante, biblioteca comunitaria.
- Crear y editar nombre, avatar, descripción, personalidad, escenario, saludo inicial, etiquetas y ejemplos de diálogo.
- Importación/exportación de formatos de tarjetas de personaje compatibles, con validación y vista previa.
- Personas del jugador separadas de los personajes narrativos.

### Mundos e historias
- Premisa, protagonista, trasfondo y reglas de mundo.
- Lorebook / códice con entradas activadas por palabras clave o contexto.
- Memoria editable: hechos canónicos, personajes, relaciones, lugares y tramas pendientes.
- Historial y resúmenes para historias largas.
- Chat grupal con varios personajes y selección manual o automática del siguiente interlocutor.

### Selector de inferencia
- Modo local: modelos GGUF instalados en el dispositivo.
- Proveedores remotos: OpenRouter como agregador inicial; proveedores directos compatibles como Together AI y Fireworks AI; endpoint propio compatible con OpenAI.
- Selección independiente de proveedor y modelo para Narrador y Orquestador.
- Perfil automático: escoger un modelo según velocidad, calidad, coste y longitud del contexto.
- Ajustes por conversación: temperatura, límite de salida, contexto disponible y parámetros soportados por cada modelo.
- Streaming, métricas de primer token, velocidad de salida y coste estimado.
- Fallback local si falla la red, siempre que el modelo local esté instalado.

### Privacidad y control
- Aviso claro antes de enviar una historia a un servicio remoto.
- Las claves de proveedor solo se guardan en el servidor/gateway, nunca en el APK.
- Mostrar proveedor, modelo y modalidad activa en cada conversación.
- No registrar prompts ni respuestas en el gateway por defecto.
- Configurar presupuesto máximo y avisos de consumo antes de activar proveedores de pago.
- El usuario puede mantener una historia exclusivamente local.

## Arquitectura técnica propuesta

La app habla con una interfaz común de generación. Un adaptador local conecta con `NativeLlamaEngine`; un adaptador remoto conecta con el gateway. El gateway mantiene un catálogo permitido de proveedores y modelos, valida cada selección y nunca devuelve claves privadas.

El formato compatible con OpenAI Chat Completions sirve como primera interfaz común, pero los adaptadores deben declarar capacidades: streaming, JSON estructurado, contexto máximo, herramientas, visión y parámetros disponibles. No todos los modelos soportan lo mismo.

## Fases

1. **Prueba remota aislada:** medir Narrador remoto con Orquestador local.
2. **Catálogo multi-proveedor:** listar proveedores y modelos configurados, validar selección por rol.
3. **Integración Android opt-in:** pantalla experimental de proveedor/modelo y streaming; sin retirar el modo local.
4. **Fallback:** si falla la conexión, ofrecer continuar en local sin perder el turno.
5. **Herramientas de roleplay:** personajes, personas, lorebook, chat grupal y memoria editable, priorizadas tras validar rendimiento.
6. **Selección automática:** recomendar ruta según calidad, TTFT, coste, contexto y disponibilidad medidos.

## Fuera de alcance de esta prueba

- No se conecta a la API privada de SpicyChat. No se ha identificado una API pública de desarrollador documentada que debamos depender de ella.
- No se copian modelos, personajes ni contenido de terceros.
- No se cambia ni se elimina el motor local.
- No se activa generación remota por defecto.
