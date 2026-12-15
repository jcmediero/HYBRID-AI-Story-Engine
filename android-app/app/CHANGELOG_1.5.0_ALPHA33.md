# Alpha 49

## Eficiencia y progresión del Narrador
- Convierte las instrucciones de progresión y antirrepetición en directivas permanentes y concisas.
- Separa la última intervención del jugador del contexto histórico para que el Narrador identifique con claridad qué debe responder.
- Evita volver a incluir la intervención actual dentro del extracto de historial.
- Reduce el contexto conversacional reciente de hasta 10 mensajes/2.400 caracteres a un máximo de 8 mensajes previos/1.800 caracteres, conservando la intervención actual por separado.
- Mantiene las instrucciones meta entre paréntesis en su sección prioritaria y evita tratarlas como diálogo.

## Diagnóstico
- Amplía la auditoría para identificar por separado el contexto histórico y la última intervención del jugador.
- No almacena el contenido privado del prompt ni añade texto de la historia al informe.

## Alcance y seguridad
- No modifica modelos GGUF, cuantización, plantilla nativa de chat, muestreo, temperatura, Top-K, Top-P, KV, tamaño de contexto, hilos, batch, micro-batch ni protección térmica.
- No añade regeneración automática ni una segunda pasada del modelo.
- El Orquestador conserva su política de ejecución actual.
- Objetivo: reducir tokens de contexto redundantes y mejorar la calidad de continuación sin aumentar consumo de inferencia.
