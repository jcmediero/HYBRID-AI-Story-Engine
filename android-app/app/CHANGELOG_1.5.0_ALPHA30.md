# Alpha 46

## Clipboard export actions

- Adds a dedicated **Copiar chat** action in the conversation header. It copies every stored message in the active story, labels the speaker, and marks interrupted Narrator responses.
- Adds **Copiar informe** to the diagnostics dialog. It copies the complete latest-turn diagnostic report, including inference metrics and prompt/repetition audit, separately from the story transcript.
- Shows a confirmation toast after copying and a helpful message when there is no content to copy.
- Uses Android's local clipboard only. No chat or diagnostic content is sent to a server or written to an export file.
- Keeps the full prompt and matched private narrative fragments out of the diagnostic report.

## Scope protection

- Does not change model weights, prompt construction, sampling, temperature, repetition penalty, KV cache, context size, thread counts, batch/micro-batch sizes, thermal protection, or Orchestrator execution policy.
