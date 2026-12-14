# HYBRID AI Story Engine · Alpha 1.5.0-alpha.13

## Protagonist profile
- Added a protagonist section to story creation with name, physical/personality description, and optional background.
- Persisted the profile in the encrypted story vault.
- Existing stories remain compatible; missing profile fields default to empty values.
- The Narrator receives the protagonist profile as canonical context and must not refer to the protagonist as "the player".

## Adaptive narrative depth
- Everyday dialogue and small actions should receive concise, natural replies.
- Exploration and developments receive moderate descriptive detail.
- Extended, evocative narration is reserved for genuinely significant dramatic moments.
- Reduced repetitive adjectives, metaphors, redundant exposition, and unnecessary introspection.

## Stability
- Preserves the alpha.12 inference engine, KV cache, batch-thread configuration, and immersive turn-ending behavior.
- No native inference or model changes in this release.
