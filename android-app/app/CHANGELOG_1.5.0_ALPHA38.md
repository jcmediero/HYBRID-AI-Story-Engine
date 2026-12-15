# HYBRID AI Story Engine · Alpha 1.5.0-alpha.38

## Alpha54 · Segmented Story Brain

- Introduces semantic memory blocks with independent category, owner, title, content, tags, confidence, importance and update timestamp.
- Supports long-form memory blocks. Content is not capped at 1,000 words; context selection uses a soft character budget and keeps a relevant long block intact.
- Adds local lexical retrieval to select relevant blocks for the current scene, including character-specific relevance.
- Persists segmented memory in the encrypted local VaultStore and migrates existing StoryMemory fields into blocks when a story is opened.
- Extends the Orchestrator response schema with `memory_blocks`, preserving prior blocks and merging newly returned blocks.
- Defines the Orchestrator as the story brain for world state, character-specific memories/knowledge and continuity. It remains event-driven, not called for every ordinary turn.
- Adds immutable Narrator Core Rules, separate from story memory and included in every Narrator system prompt.
- Preserves delete/undo behavior for segmented memory.
- Reduces duplicate legacy-memory prompt content when segmented blocks are available.

## Compatibility and safety

- Existing encrypted StoryMemory, NarrativeMemory and CharacterPersonalityMemory formats remain intact.
- Segmented memory is stored separately and encrypted using the existing Android Keystore AES/GCM vault.
- No changes to model weights, sampling, context size, KV cache, CPU threads, batch sizes or thermal policy.
- Experimental branch only. No changes to main.
