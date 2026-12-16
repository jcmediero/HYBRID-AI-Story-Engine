# Alpha 1.5.0-alpha.60

## Generation lifecycle isolation

- Move the Narrator generation coroutine from Compose's `rememberCoroutineScope()` to the owning `FragmentActivity.lifecycleScope`.
- Keep short-lived UI operations on the Compose scope; only the long-running generation task is detached from composition disposal.
- A screen recomposition or disposal no longer cancels a valid Narrator generation while the Activity remains alive.
- Activity destruction still cancels its generation cooperatively; cancellation is rethrown rather than misreported as an ordinary Narrator error, and the turn's busy state is released in `finally`.
- The native engine remains process-scoped as before. No inference, KV-cache, sampling, quantization, thread, batch, or thermal settings are changed.

## Validation focus

- Automated JVM tests and Android build must pass.
- Inspect generation cancellation and Orchestrator handoff paths for stale writes or duplicate tasks.
- Device validation should verify that navigating/recomposing the story UI does not cancel an active generation, while explicit stop/new-turn cancellation still works.

## Version
- Android 1.5.0-alpha.60, versionCode 76.
- Based on Alpha59 experimental branch.
- Draft only; no merge to main.
