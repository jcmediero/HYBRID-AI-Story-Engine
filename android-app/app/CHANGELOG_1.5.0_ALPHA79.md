# Alpha79 · Character catalog foundation

Version: 1.5.0-alpha.79 (versionCode 95)

## Added
- Explicit per-story character records with stable ID, canonical name, aliases, description, background and an opaque portrait reference.
- Deterministic initial character IDs match the previous speaker-ID algorithm, so adopting the catalog does not orphan existing dialogue.
- Renaming a registered character preserves its ID and retains the former canonical name as an alias.
- Dialogue speaker resolution now recognizes canonical names and aliases.
- Character catalog JSON is stored inside the existing encrypted story record.
- Legacy stories without a character array continue loading with an empty catalog.

## Integrity
- Blank names are rejected.
- Canonical names and aliases cannot collide with another registered character after Unicode normalization and case folding.
- Malformed, duplicate-ID and name/alias-conflicting character entries are skipped individually rather than invalidating the entire story.
- Portrait references are opaque identifiers only; this phase does not access files or generate images.

## Scope
- This is the data and identity foundation, not the Character Studio UI.
- Existing initial-based speaker avatar UI remains unchanged.
- Character records do not become prompt content or memory facts automatically.

## Performance and privacy
- No additional model call, prompt tokens, timers, polling or background work.
- No changes to native inference, KV cache, sampling, thread counts, backend selection or thermal policy.
- Catalog lookup is local and only runs while parsing a generated response.
