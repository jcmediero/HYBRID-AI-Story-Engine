# Alpha56 · Validación automatizada

La suite `:app:testDebugUnitTest` debe verificar:

- Que un secreto solo se recupera para personajes incluidos en `known_by`.
- Que una relación compartida puede recuperarse para cualquiera de los personajes que la conocen.
- Que `known_by` sobrevive a serialización y recarga JSON.
- Que las identidades probables no se presentan como alias o relaciones confirmadas.
- Que las instrucciones de personalidad no se aplican a identidades no confirmadas.
- Que la migración de incógnitas e hipótesis de Alpha55 conserva su certeza.

La primera ejecución de Alpha55 falló en `legacyMigrationKeepsUnknownsAndHypothesesUnconfirmedAcrossReloads`: los tests JVM estaban usando el stub Android de `org.json`, que lanza `RuntimeException` al serializar. Alpha56 incorpora `org.json:json` como dependencia exclusiva de test.

La APK solo se compilará después de que la suite JVM termine correctamente. No se requiere prueba manual para aceptar estas garantías estructurales.
