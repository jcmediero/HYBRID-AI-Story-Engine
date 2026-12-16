# Alpha 1.5.0-alpha.57

## Adaptive story opening
- The initial idea is treated as a flexible seed, not a closed plot.
- Empty-idea stories can open without forcing a genre, protagonist history, personality, or fixed conflict.
- The first six player turns use a discovery directive that lets tone and direction emerge from explicit player choices.
- The Orchestrator reviews discovery messages in small batches on turns 2, 4, and 6, after Narrator output, preserving the Narrator-first path.
- User-supplied protagonist details remain canon; inferred tendencies are not promoted to facts.

## Prompt and prefill efficiency
- Reduce role-separated conversation history from 1,800 to 1,400 characters, prioritizing the newest turns.
- Bound selected semantic memory context to 1,400 characters for Narrator prompts without deleting archived memory.
- Preserve the full current player action and all canonical stored memory.
- Keep discovery instructions compact and turn-scoped instead of enlarging the permanent system prompt, protecting stable KV-prefix reuse.
- No changes to native inference, KV cache, sampling, quantization, thread profiles, or thermal thresholds.

## Version
- Android 1.5.0-alpha.57, versionCode 73.
