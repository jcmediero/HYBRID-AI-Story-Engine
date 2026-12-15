# Alpha55 · Validación automatizada

La suite `:app:testDebugUnitTest` cubre:

- Señales de primera persona por palabra completa, incluidas las formas cortas «yo» y «mi».
- Ausencia de coincidencias parciales accidentales, como «apoyo» activando «yo».
- Recuperación de datos situados después de los primeros 1.800 caracteres de un bloque largo.
- Selección de bloques compactos posteriores cuando un bloque intermedio no cabe en el presupuesto restante.
- Comparación de nombres y propietarios sin distinguir mayúsculas/minúsculas.

La compilación de APK se ejecuta después de las pruebas JVM. No se necesita una prueba manual para aceptar estos cambios de selección léxica; la validación en dispositivo se agrupará con la siguiente revisión general de memoria y continuidad.
