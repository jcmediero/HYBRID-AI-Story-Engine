# Alpha 1.5.0-alpha.55

- Keep the native Narrator and Orchestrator engine instance at application-process scope instead of closing both model handles when the Compose home screen leaves composition.
- Expose thread-safe model-residency state so the UI can distinguish a loaded model from a model that must be reloaded after Android recreates the process.
- Add independent manual disconnect controls for Narrator and Orchestrator in the story screen and model settings. Disconnecting releases only that model's native memory; GGUF files, stories, messages, memories, and activity history remain intact.
- Persist an encrypted, bounded per-story activity log with timestamps and separate Narrator/Orchestrator lifecycle and generation outcomes. Display and copy the activity history from the diagnostics dialog.
- Run activity-log persistence outside the generation-critical UI path and independently of the Compose screen lifecycle.
- Android versionCode: 71.
- Android versionName: 1.5.0-alpha.55.
- No changes to native inference, KV cache, sampling, quantization, thermal thresholds, or thread profiles.
