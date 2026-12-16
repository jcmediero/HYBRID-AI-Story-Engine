# Alpha76 · Narrator presence and fourth wall

Version: 1.5.0-alpha.76 (versionCode 92)

## Added
- Per-story narrator presence modes: invisible (default), occasional, frequent, and in-world character.
- Per-story narrator persona: neutral, witty, kind, sarcastic, or mysterious.
- Per-story fourth-wall behavior: never, address the player, address the reader, or both.
- Optional narrator identity name and description when configured as an in-world character.
- Settings can be chosen at story creation and adjusted during an active story; changes apply to the next response.
- Legacy stories default to invisible narrator presence without changing their existing behavior.

## Narrative and performance guardrails
- Invisible mode adds zero narrator-presence prompt tokens.
- No extra model call, Orchestrator inference, timer, polling, or background task.
- Presence instructions are added only to the stable Narrator system prompt.
- Meta-comments to the player/reader are explicitly distinguished from world events and character knowledge; the Orchestrator is instructed not to store them as canon.
- Existing Narrator-first generation and memory scheduling are unchanged.

## Validation
- Added JVM regression tests for legacy defaults, invisible zero-prompt behavior, fourth-wall separation, explicit narrator identity, unknown-value fallback, and compact prompt size.
- Build and APK validation pending CI.
