# Alpha 47

## Per-story diagnostic reports

- Persists each story's latest completed diagnostic report in the encrypted local vault.
- Restores the report when reopening its story.
- Adds **Copiar informe** directly below each story card on the home screen.
- Keeps diagnostic reports separate from chat exports and deletes them when the story is deleted.
- Uses the Android clipboard locally and displays a confirmation or an empty-report message.

## Narrative progression diagnostics

- Measures 8-word phrase overlap between the new Narrator response and earlier assistant narration.
- Counts exact repeated sentence matches against earlier narration.
- Estimates lexical novelty using unique 8-word n-grams not present in earlier narration.
- Keeps the existing within-response repetition and prompt-section overlap diagnostics.
- Stores only aggregate metrics in the report, not the prompt or private narrative text.

## Scope protection

- Diagnostic-only changes. No model, prompt, sampling, temperature, repetition penalty, KV cache, context, thread, batch/micro-batch, thermal, or Orchestrator policy changes.
