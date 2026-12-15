# Alpha 1.5.0-alpha.53

- Prevent stale Narrator metrics from appearing in Orchestrator diagnostics when background inference is deferred before native generation.
- Record explicit preflight outcomes for cancellation, thermal deferral, thermal blocking, and inference start, including the engine role and Android thermal status.
- Clarify that Orchestrator deferral follows the preventive thermal policy; it does not by itself mean the device overheated.
- Add JVM regression coverage for role-specific preflight metric labels.
- Preserve all thermal thresholds, thread profiles, inference parameters, KV-cache behavior, and Narrator scheduling.
- Android versionCode: 69.
