# Alpha 40: experimento de cuantización del Orquestador

- Añade una descarga opcional de Qwen3-1.7B en formato Q4_0, separada del Q4_K_M original.
- La alternativa Q4_0 se ofrece únicamente como experimento para comprobar la selección de kernels ARM/I8MM en el Snapdragon 8 Gen 3.
- El Q4_K_M sigue siendo la selección preferida al iniciar si ambos archivos están instalados.
- Descargar la alternativa no modifica el Narrador ni los parámetros de inferencia. El usuario debe seleccionar y cargar el Q4_0 en el slot Orquestador.
- No se cambia la configuración de hilos, batch, microbatch, caché KV, sampling ni temperatura.
- La cuantización Q4_0 es un formato clásico y puede reducir la calidad; comparar también la calidad de las propuestas de memoria y continuidad.

## Validación pendiente

Compilar APK arm64, descargar Q4_0 desde la opción de la app, cargarlo únicamente en Orquestador y revisar nativeModelInfo más los logs de KleidiAI. Comparar con Q4_K_M usando el mismo prompt y perfil térmico, sin Orquestador durante las pruebas del Narrador.
