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
- CI run #887 (run ID 49919919322) completed successfully, including JVM tests and Android APK build.
- Final APK: 30,894,119 bytes; SHA-256 `e1bc267077408c5beacc8f75e2c9c760b11ce8ad2ad3ae4df4c14db5bec0c079`.
- APK ZIP integrity verified; manifest present; six DEX files and seven ARM64 native libraries; APK v2 signing block present and signer certificate matches the established update identity.
- Full `apksigner`/`aapt` tooling was unavailable, so no claim of a complete external signature or binary-manifest audit is made. Device validation remains pending.
