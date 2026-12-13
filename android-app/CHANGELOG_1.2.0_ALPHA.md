# HYBRID AI Story Engine 1.2.0 Alpha

## Interactive storytelling

- Stories can now be opened into a dedicated conversation screen.
- User turns and Narrator replies are persisted per story.
- The Orchestrator can prepare continuity notes from the premise and recent conversation before the Narrator writes.
- The Narrator generates the scene locally through the existing llama.cpp runtime.
- Added Continue and Regenerate actions for the latest turn.
- Conversation messages are encrypted with AES-GCM using the existing Android Keystore key.
- Existing story records are migrated with stable IDs, preserving their title and premise.
- Kept the app arm64-only and offline-first. No Internet permission or remote inference service is added.

## Notes

This is an alpha implementation. Runtime performance, memory pressure with two loaded GGUF models, and model-specific prompt formatting still need device testing on supported Android hardware. The build artifact is produced by the Android APK GitHub Actions workflow.
