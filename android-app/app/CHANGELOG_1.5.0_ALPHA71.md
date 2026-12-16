# HYBRID AI Story Engine · Alpha71

Version: `1.5.0-alpha.71` · versionCode `87`

## Memory recovery integrity

- Detects duplicate, missing, non-positive or out-of-order persisted message sequence numbers before Orchestrator recovery consumes the history.
- When sequence chronology is ambiguous, rebuilds sequence identities from the stored message order rather than allowing the recovery planner to sort messages into a potentially incorrect chronology.
- A repair invalidates any in-flight memory ticket, marks memory recovery pending and resets the recovery cursor so the canonical history is replayed.
- Preserves valid sparse monotonic sequence numbers and keeps the sequence counter monotonic to avoid reusing identities.
- Adds focused JVM tests for duplicate/out-of-order sequences, legacy schema migration, missing IDs, invalid counters and valid histories.

## Preserved constraints

- No changes to Narrator prompt, sampling, KV cache, quantization, native backend or thread configuration.
- No new inference or polling. The repair runs only when persisted message history is read and inspected.
- Narrator-first execution and asynchronous Orchestrator recovery remain unchanged.

## Validation

- CI run #806 passed: JVM regression tests, Android build and artifact upload.
- APK verified: 30,685,899 bytes; SHA-256 `40c5ec00f0fc9ab118fd89344ab19182672da36f3b484169917eeda21a827ce4`.
- ZIP integrity, manifest/versionCode 87, six DEX files, seven ARM64 libraries and APK v2 certificate continuity verified.
- No device-level performance or thermal claims are made for this change.
