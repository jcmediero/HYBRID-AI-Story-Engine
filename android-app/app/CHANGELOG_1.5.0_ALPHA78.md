# Alpha78 · Stable story-scoped speaker identities

Version: 1.5.0-alpha.78 (versionCode 94)

## Added
- Typed narrative segments now receive deterministic, story-scoped speaker IDs.
- The same normalized character name resolves to the same ID across messages and app launches.
- Narrator-as-character retains its identity if its display name changes.
- Player- and reader-directed narrator asides use distinct identities.
- Ordinary narration has no speaker identity.
- Complete and interrupted dialogue messages persist speaker IDs in the encrypted chat record.

## Compatibility and privacy
- Legacy messages default to an empty speaker ID; no history rewrite is required.
- IDs are local metadata and are never included in Narrator or Orchestrator prompts.
- Existing text, speaker labels, memory projections and story history remain unchanged.
- Future Character Studio can use speaker IDs to resolve portraits and explicit character records.

## Known limitation
- A character rename or two different characters with the same normalized name needs a future explicit alias/identity registry. This phase intentionally does not create an incomplete character database.

## Performance guardrails
- No additional model call, prompt tokens, timers, polling or background work.
- No changes to native inference, KV cache, sampling, thread counts, backend selection or thermal policy.
- Identity generation is local and deterministic.
