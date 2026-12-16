# HYBRID AI Story Engine · Alpha75

## Narrator tone and intensity controls

- Added six independent emotional tone presets: neutral, warm, ironic, cruel, unsettling and melancholic.
- Added a five-step narrative intensity scale: balanced, relaxed, adventurous, tense and anguished.
- Tone and intensity can be selected when creating a story and adjusted later from its active chat.
- The intensity slider commits only when released, avoiding repeated encrypted story writes while dragging.
- Settings are stored per story in the existing encrypted story record. Older stories safely default to neutral tone and balanced intensity.
- Non-default settings add compact deterministic guidance to the stable Narrator system prompt. Defaults add no extra instruction.
- Changes apply to the next Narrator response and do not alter previous messages, memory or the Orchestrator.

## Performance guardrails

- No extra model calls, Orchestrator work, polling, timers or background jobs.
- No changes to sampling, KV cache, quantization, native inference, thread counts or thermal policy.
- Tone/intensity are independent of the existing genre/voice preset and do not override NarratorCoreRules, player agency or continuity.

## Validation

- JVM regression tests and Android build are pending CI.
- APK inspection and device validation are pending.
