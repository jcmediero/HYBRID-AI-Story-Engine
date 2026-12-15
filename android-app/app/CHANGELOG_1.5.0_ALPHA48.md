# HYBRID AI Story Engine · Alpha 1.5.0-alpha.48

## Alpha62 · Scene-scoped character memory

- Character memory blocks with a named owner are now injected only when that character is explicitly present in the current scene text.
- A scene without an identified character no longer receives every named character profile by default.
- Owner-less generic character context remains eligible for retrieval.
- Secret, relationship, and knowledge blocks continue to require a matching explicitly identified reader in `known_by`, even when the subject/owner is not present in the scene.
- Removed an owner-based ranking penalty from relationship blocks: once `known_by` authorizes the current reader, the off-scene subject must not suppress retrieval.
- Added regression coverage for scenes without named characters and for explicitly mentioned character profiles.
- No changes to Narrator inference, prompt length targets, sampling, KV cache, quantization, native runtime, or Orchestrator scheduling.

## Validation

- JVM regression suite and Android ARM64 build are required for this revision.
- Device-level narrative quality, TTFT, thermal behaviour, and continuity validation remain pending.
