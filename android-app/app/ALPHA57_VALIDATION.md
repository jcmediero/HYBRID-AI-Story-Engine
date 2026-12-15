# Alpha57 · Validación automatizada

La suite JVM debe verificar:

- La personalidad canónica y la evolución narrativa se conservan en colecciones separadas.
- Una propuesta de evolución no llega al prompt del Narrador antes de su aprobación.
- Solo una identidad secundaria confirmada puede recibir una propuesta.
- La aprobación vuelve a comprobar la certeza de identidad.
- Los cambios aprobados se muestran como evolución contextual y no sustituyen el núcleo canónico.
- Las propuestas rechazadas se conservan para auditoría, pero no se envían al Narrador.
- La evolución sobrevive a serialización y recarga JSON.
- El Orquestador solo puede crear propuestas con personajes confirmados y evidencia explícita.
- La interfaz permite aprobar, rechazar y revertir cambios sin alterar el núcleo canónico.
- Las memorias de personalidad de versión 1 siguen cargándose como núcleo canónico.

Las propuestas automáticas siempre quedan pendientes de aprobación. La interfaz de revisión es la única vía disponible para activarlas o revertirlas.
