# HYBRID AI Story Engine · Alpha80

## Character Studio: per-story character management

- Adds a Character Studio entry point to each active story.
- Create, edit and delete character records within the current story.
- Manage canonical name, comma-separated aliases, description/personality and background.
- Preserve stable character IDs when editing or renaming; the catalog retains the previous canonical name as an alias.
- Reject blank names and canonical-name/alias collisions with clear feedback.
- Persist changes through the existing encrypted story record.
- Keep the protagonist profile separate from the supporting-character catalog.
- Existing dialogue keeps its saved speaker labels after a catalog record is deleted.
- Portrait references remain reserved metadata; no image generation, file access or media downloads are introduced.

## Performance and privacy

- No Narrator or Orchestrator calls are triggered by catalog edits.
- Character descriptions/backgrounds are not added to model prompts automatically.
- No changes to native inference, KV cache, sampling, CPU dispatch, thread count or thermal policy.
- Character catalog remains local to its story and encrypted at rest.

## Validation

- CI and APK inspection pending.
