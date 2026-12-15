# HYBRID AI Story Engine · Alpha 1.5.0-alpha.50

## Alpha64 · Legacy relationship visibility and scene-boundary safety

- Legacy relationship records now carry an explicit migration marker instead of being treated as new private records with an empty reader list.
- A migrated legacy relationship is eligible only when a known character is explicitly present in the current scene and that same character is named in the relationship text.
- New relationship, secret, and knowledge blocks with empty `known_by` remain private and are not injected.
- The legacy marker survives JSON serialization and reloads.
- Oversized player actions now preserve their opening text when bounded, retaining the subject and initial action rather than only the trailing fragment.
- Added regression tests for legacy migration, unrelated characters, missing participant names, new private blocks, JSON round-trips, and oversized scene actions.
- No changes to Narrator inference, sampling, KV cache, quantization, native runtime, Orchestrator scheduling, or thermal policy.

## Validation

- JVM regression suite and ARM64 APK build required.
- Device validation pending.
- Persistent APK signing must match the validated Alpha47 certificate before installation is recommended.
