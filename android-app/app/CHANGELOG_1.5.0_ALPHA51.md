# HYBRID AI Story Engine · Alpha 1.5.0-alpha.51

## Alpha65 · Thermal and prefill diagnostics

- Record Android thermal status at inference start, peak observed during the request, and status at completion.
- Preserve the existing thermal protection thresholds and cancellation behavior; this change adds observability only.
- Rename the native prefill throughput metric from "rendimiento decode" to "rendimiento prefill" to distinguish prompt processing from generated-token throughput.
- Add JVM coverage for thermal status labels.
- No changes to Narrator sampling, KV cache, quantization, batch sizes, thread policy, or Orchestrator scheduling.

## Validation

- JVM regression suite and ARM64 APK build required.
- Device validation pending.
