# HYBRID AI Story Engine 1.5.0-alpha.16

## Conversation control
- Added a per-message action menu for both player messages and Narrator/world/character responses.
- Supports deleting only the selected message or deleting that message and everything after it to replay the story from that point.
- Added one-step undo for the most recent deletion, restoring the encrypted message history and both memory snapshots.
- After deletion, the Orchestrator's accumulated continuity summary is cleared to prevent erased events from leaking into future prompts.
- Lightweight character identity memory is rebuilt from the surviving player messages.
- Deleting the opening scene no longer triggers an automatic opening-scene regeneration.

## Interrupted generations
- Chat messages now persist an interruption flag.
- Responses saved after an explicit generation cancellation or token-limit exception are marked as interrupted in the conversation.
- The existing Continue and Regenerate actions remain available to recover the scene.

## Compatibility and scope
- Version code: 32.
- Version name: 1.5.0-alpha.16.
- Existing encrypted message records remain compatible; the new interruption flag defaults to false for older messages.
- No changes to GGUF models, native inference settings, token limits, or dependencies.

## Validation
- Source-level changes are committed to the alpha.16 feature branch.
- Android compilation and on-device behavior still require CI and Samsung S24 Ultra validation.
