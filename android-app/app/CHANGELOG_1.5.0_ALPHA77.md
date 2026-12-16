# Alpha77 · Typed narrative and dialogue segments

Version: 1.5.0-alpha.77 (versionCode 93)

## Added
- Typed narrative segments: narration, character dialogue, narrator asides, and narrator-as-character speech.
- Compact output markers are parsed locally and never stored in visible message text.
- Character dialogue bubbles show the speaker name and a visual initial token; narrator asides use a distinct label and italic treatment.
- The live stream parses complete and partial markers so protocol tags remain hidden while text is generated.
- Per-story presence and fourth-wall settings gate narrator-aside and narrator-character segment types.
- Chat export preserves speaker labels.
- Existing native segmentation boundaries remain supported.

## Persistence and memory
- Chat messages store optional segment kind and speaker name in the existing encrypted record.
- Legacy messages default to player/narration based on their role.
- Canonical message text remains marker-free. Narrator context receives concise speaker labels; Orchestrator input receives character speaker attribution, while external narrator asides are omitted entirely. Asides cannot trigger backstory recovery or consume the Orchestrator character budget. Raw protocol markers are never forwarded.
- History undo, deletion, sequence repair and recovery preserve segment metadata through data-class copies and the existing message persistence paths.

## Performance guardrails
- No additional model call, Orchestrator inference, polling, timers or background tasks.
- Parsing is a single local pass over completed output; streaming parsing is local UI work.
- No changes to native inference, KV cache, sampling, thread counts, backend selection or thermal policy.
- The format contract is compact and part of the stable Narrator system prompt.

## Validation
- Added JVM tests for legacy/plain narration, speaker attribution, allowed/disallowed fourth-wall segments, narrator-character gating, partial output, native separators, story policy, prompt options and metadata defaults.
- CI, APK inspection and full review pending.
