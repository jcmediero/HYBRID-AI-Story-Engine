# HYBRID AI Story Engine 1.5.0-alpha.11

- Corrected first-token timing so it measures from the beginning of the generation request, including prompt formatting, tokenization, cache preparation, and prompt prefill.
- Added request-to-first-visible-text and end-to-end generation duration metrics.
- Kept the KV prefix cache, CPU-only inference, model quantization, generation limits, and multi-message segmentation unchanged to preserve the validated behavior while profiling.
- No CPU thread-count tuning is applied in this build; the new measurements will guide a later device-specific adjustment rather than guessing.
