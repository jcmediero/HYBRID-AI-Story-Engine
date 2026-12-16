# Alpha 1.5.0-alpha.54

- Carry request-scoped diagnostic snapshots in cancellation, thermal-block, and background-deferral exceptions.
- Prevent a later engine request from overwriting the Orchestrator's metrics before its catch handler records the result.
- Return an immutable `EngineGenerationResult` containing text and diagnostics before releasing the engine mutex; keep the legacy text-only API compatible.
- Preserve request-scoped snapshots for cancellation, thermal blocks, generation limits, and native inference errors.
- Remove shared-metric reads from MainActivity success and error reporting paths.
- Add regression tests for exception snapshots, result snapshots, canonical names, player agency, physical continuity, gradual reveals, and non-repetitive NPC dialogue.
- Preserve Narrator/Orchestrator scheduling, thermal thresholds, thread profiles, inference parameters, and KV-cache behavior.
- Version the compact permanent Narrator contract as v3, adding canonical names, physical-state continuity, gradual reveals, and forward-moving NPC dialogue without adding history or memory payload.
- Android versionCode: 70.
