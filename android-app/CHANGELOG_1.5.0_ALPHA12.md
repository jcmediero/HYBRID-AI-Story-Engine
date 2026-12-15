# HYBRID AI Story Engine 1.5.0-alpha.12

## Narrator interaction
- Added a natural-ending rule to the Narrator system prompt.
- Avoids repetitive automatic questions such as “¿Qué pasa ahora?” and “¿Qué haces?”.
- The Narrator asks questions only when clarification is genuinely needed.
- Preserves player agency and does not invent the player's actions.

## CPU prefill experiment
- Keeps the existing conservative generation thread count.
- Adds a separate batch-thread count for prompt prefill, defaulting to 4–6 cores depending on the device.
- Applies the split using the existing native thread-setting bridge after model loading.
- This experiment must be validated on-device for speed and thermals.

## Preserved
- KV-cache exact-prefix reuse.
- Alpha.11 end-to-end latency metrics.
- Multi-message narrative segmentation.
- Stop/cancel behavior and persistent APK signing.
