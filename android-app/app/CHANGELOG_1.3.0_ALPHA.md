# HYBRID AI Story Engine 1.3.0-alpha.1

## Narrative runtime milestone

- Added a structured continuity-memory model per story: summary, characters, relationships, canonical facts, locations and open threads.
- Persisted Orchestrator memory inside the encrypted local vault using the existing Android Keystore AES-GCM key.
- The Orchestrator now receives prior structured memory and recent conversation, then returns an updated JSON memory record.
- The Narrator receives the saved canonical memory alongside the story premise and recent dialogue.
- Memory remains available when the Orchestrator is unloaded; the Narrator can continue using the last saved record.
- Kept the Orchestrator and Narrator as separate llama.cpp model slots.
- Bounded memory and prompt sizes to reduce context-window pressure on mobile devices.
- Applied each GGUF's embedded chat template so instruction-tuned models receive prompts in their expected format.
- Added role-specific sampling: a low temperature for reliable Orchestrator memory JSON and a higher temperature for more varied Narrator prose.
- Validated the GGUF file signature during import to catch incorrect files before native loading.
- No network permission or remote inference was added.

## Important testing note

This alpha still requires on-device testing with real GGUF files. Load the Narrator first. Test the Orchestrator with a smaller quantized model before attempting to keep two large models resident in memory.
