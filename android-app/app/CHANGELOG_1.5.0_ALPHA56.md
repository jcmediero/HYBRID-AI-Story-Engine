# Alpha 1.5.0-alpha.56

## Fixes based on the Samsung S24 Ultra narrative test

### Orchestrator context overflow
- Reduce recovery batches to at most 3 complete messages and 1,600 message characters per pass. The planner never splits or silently skips an event; the cursor advances only after a successful memory commit.
- Add a prompt budgeter with a 5,500-character ceiling. Mandatory instructions and the complete pending event batch are preserved; optional premise, initial background, previous state, relevant memory blocks, player instructions, and recent context are clipped in priority order.
- Bound recent context and selected memory blocks to reduce prompt growth. If mandatory content cannot fit, prompt construction fails safely and leaves the recovery cursor unchanged.
- Add JVM tests for bounded batches, whole-message preservation, and prompt-budget behavior.

### Narrator core rules v4
- Strengthen player agency: narration may describe the world, NPCs, and external consequences, but may not invent protagonist actions, dialogue, thoughts, feelings, sensations, decisions, or reactions.
- Require exact canonical spelling from the protagonist/story sheet and forbid automatic name normalization.
- Explicitly preserve established clothing, nudity, wounds, posture, physical traits, and objects until the player or story canon changes them.
- Make gradual revelation and non-repetitive NPC dialogue operational requirements.
- Keep the core prompt compact; no changes to inference, KV cache, sampling, quantization, or thread settings.

## Version
- Android 1.5.0-alpha.56, versionCode 72.
- Based on Alpha55 persistent engine and encrypted per-story activity log.
- Experimental draft; no merge to main.
