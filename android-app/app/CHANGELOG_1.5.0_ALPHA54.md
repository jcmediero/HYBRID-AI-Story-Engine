# Alpha 1.5.0-alpha.54

- Carry request-scoped diagnostic snapshots in cancellation, thermal-block, and background-deferral exceptions.
- Prevent a later engine request from overwriting the Orchestrator's metrics before its catch handler records the result.
- Add regression tests proving exception diagnostics remain attached to their originating request.
- Preserve Narrator/Orchestrator scheduling, thermal thresholds, thread profiles, inference parameters, and KV-cache behavior.
- Android versionCode: 70.
