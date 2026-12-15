# Alpha 45

## Prompt overlap and repetition diagnostics

- Compares 8-word phrase signatures between the generated answer and each prompt section without displaying or storing the matched text.
- Measures shared 8-word phrase signatures between continuity, recent scene, identity, personality, player instructions, and story profile sections.
- Reports repeated 6–10 word phrase groups and their word positions within the generated answer, without exposing the phrases.
- Keeps all diagnostics local to the existing turn report; no full prompt, conversation, or raw matched phrase is persisted by the audit.
- Leaves model weights, temperature, sampling, repetition penalty, KV cache, context size, thread counts, batch sizes, micro-batch sizes, thermal protection, and Orchestrator execution policy unchanged.
