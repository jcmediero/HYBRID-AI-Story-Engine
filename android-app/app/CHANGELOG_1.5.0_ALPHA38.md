# HYBRID AI Story Engine · Alpha 1.5.0-alpha.39

## Alpha54 · Orchestrator stability and mobile priority

- Releases the chat composer immediately after the Narrator response is durably saved; Orchestrator work no longer holds the Narrator busy state.
- Defers Orchestrator execution briefly after the Narrator response and skips stale work when a newer player turn arrives.
- A new player turn pre-empts active Orchestrator generation through the native cancellation path. The shared native model mutex remains the single-generation safety gate.
- Persists a per-story pending-memory flag so interrupted or failed memory maintenance is retried on a later eligible turn.
- Prevents stale Orchestrator results and diagnostics from overwriting the state of a newer turn.
- Makes Orchestrator updates incremental, limits the number of new blocks per turn, and reduces prompt history/context to leave room for valid JSON output.
- Limits Orchestrator generation to 320 tokens and at most two generation/batch threads to reduce CPU contention and peak thermal load.
- Strips complete, empty or unfinished `<think>` blocks from Narrator output before it is shown or saved.
- Filters internal reasoning tags from the live stream as well as the final saved response.
- Compacts permanent Narrator rules, recent history and default retrieved-memory budget to reduce prefill work while preserving a relevant long block intact.
- Keeps Narrator Core Rules, segmented memory and encrypted local storage.

## Validation required on device

- Confirm the composer becomes available immediately after each Narrator answer.
- Send a new message while Orchestrator is running and verify it is cancelled/pre-empted without losing the pending update.
- Confirm pending memory is retried after app restart.
- Verify JSON parsing, facts/unknowns/hypotheses separation and character-specific knowledge.
- Measure Orchestrator temperature and battery impact on Samsung S24 Ultra over repeated turns.
- Compare Narrator TTFT with Orchestrator idle and active.

## Compatibility and safety

- Existing encrypted memory formats remain readable; the pending flag is auxiliary metadata.
- No changes to model weights, sampling temperature, Narrator context size, KV cache, or Narrator thread profile.
- Experimental branch only. No changes to main.
