# Alpha 44

## Narrator prompt integrity and repetition diagnostics

- Corrected escaped newline sequences in the Narrator prompt template so section separators become real line breaks.
- Added a local turn audit showing prompt character count, real newline count, and any remaining literal `\\n` markers.
- Added a recent-history audit showing the number of messages included and exact duplicate entries among the last ten messages.
- Added a generated-answer audit that reports the first repeated phrase of 6–10 words, when found.
- The audit reports counts and a repeated phrase only; it does not persist or export the full prompt or conversation.
- No changes to model weights, temperature, sampling, repetition penalty, KV cache, context size, thread counts, batch sizes, micro-batch sizes, or thermal protection.
- No changes to Orchestrator execution policy.
