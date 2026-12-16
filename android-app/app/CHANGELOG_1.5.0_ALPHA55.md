# Alpha 1.5.0-alpha.55

- Keep the native Narrator and Orchestrator engine instance at application-process scope instead of closing both model handles when the Compose home screen leaves composition.
- Expose thread-safe model-residency state so the UI can distinguish a loaded model from a model that must be reloaded after Android recreates the process.
- Add independent manual disconnect controls for Narrator and Orchestrator in the story screen and model settings. Disconnecting releases only that model's native memory; GGUF files, stories, messages, memories, and activity history remain intact.
- Persist an encrypted, bounded per-story activity log with timestamps and separate Narrator/Orchestrator lifecycle and generation outcomes. Display and copy the activity history from the diagnostics dialog.
- Run activity-log persistence outside the generation-critical UI path and independently of the Compose screen lifecycle.
- Android versionCode: 71.
- Android versionName: 1.5.0-alpha.55.
- No changes to native inference, KV cache, sampling, quantization, thermal thresholds, or thread profiles.

- Add upgrade-compatibility regression tests that pin the existing encrypted SharedPreferences namespace (`hybrid_vault`) and Android Keystore alias (`hybrid_story_vault_key`); keep `applicationId` unchanged and disable Android cloud backup so encrypted local data is not restored without its device-bound key.
- Confirmed the existing story, message, memory, and diagnostic keys remain in the same `hybrid_vault` preferences file; activity history is stored alongside them and is removed only when that story is explicitly deleted.
