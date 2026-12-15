# HYBRID AI Story Engine · Alpha 1.5.0-alpha.49

## Alpha63 · Active-scene memory context

- Memory retrieval now uses the current player action plus only the immediately preceding Narrator response.
- Older chat turns remain available to the Narrator as conversation history but no longer make characters from earlier scenes appear present for segmented-memory retrieval.
- The current player action receives priority within the bounded 5,000-character lookup context.
- Added pure JVM tests for active-scene context composition, current-action priority, empty actions, and invalid budgets.
- No changes to Narrator inference, prompt generation targets, sampling, KV cache, quantization, native runtime, Orchestrator scheduling, or thermal policy.

## Validation

- JVM regression suite and ARM64 APK build required.
- Device validation remains pending.
- Persistent signing must be confirmed before distributing an update APK; do not uninstall the existing app to install an artifact signed with a different key.
