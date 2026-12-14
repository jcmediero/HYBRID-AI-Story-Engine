# HYBRID AI Story Engine · Alpha 1.5.0-alpha.18

## Context window

- Increased the Narrator context window to 4096 tokens so its literary instructions, initial story profile, and opening-scene request can coexist.
- Kept the Orchestrator at the configured compact context size to limit additional memory use.
- Improved the native context-exhaustion diagnostic to report prompt tokens, total context, and remaining capacity.
- Preserved the existing generation token cap, adaptive thread profiles, and thermal protection.

## Validation

- Android build and automated checks pending.
- Samsung S24 Ultra memory, temperature, and first-scene generation tests pending.
