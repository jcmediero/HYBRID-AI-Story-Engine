# HYBRID AI Story Engine · Alpha 1.5.0-alpha.47

## Alpha61 persistence hardening

- Message deletion and undo now persist edited history, all four derived memory documents, the new memory-update generation, pending marker, and recovery cursor reset in one SharedPreferences transaction.
- If synchronous disk confirmation fails, the same complete transaction is retried asynchronously. The UI remains aligned with SharedPreferences' in-memory transaction and warns that durable storage was not confirmed.
- Follow-up compile fix: apply the asynchronous retry to the SharedPreferences editor after populating it.
- Memory reconstruction runs on Dispatchers.Default and synchronous encrypted persistence runs on Dispatchers.IO, not the UI thread.
- History edits are rejected while Narrator or Orchestrator work is active. New turns, regeneration, and navigation are guarded while a history transaction is running.
- Narrator inference, native engine parameters, sampling, KV cache, quantization, and prompt generation remain unchanged.

## Validation

- Automated JVM tests and installable APK build are required for this revision.
- Device-level thermal, responsiveness, and end-to-end delete/undo validation remain pending.
