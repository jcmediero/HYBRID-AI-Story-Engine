# HYBRID AI Story Engine · Alpha72

Version: `1.5.0-alpha.72` · versionCode `88`

## Orchestrator recovery status

- Distinguishes a confirmed durable memory commit from a pending disk write in the recovery activity log and user-facing status.
- A `PENDING_RETRY` result remains pending: the recovery cursor is not treated as advanced, and the event is not reported as completed.
- A pending persistence result does not trigger another inference batch. This avoids repeating Orchestrator work before the previous batch is durably confirmed.
- Centralizes the continuation rule and adds JVM tests for COMMITTED, PENDING_RETRY and STALE outcomes.

## Preserved constraints

- Narrator-first execution and asynchronous Orchestrator behavior remain unchanged.
- No changes to model, prompts, sampling, KV cache, quantization, native backend, thread count, batch size or thermal policy.
- No new inference, polling, timers or background service.