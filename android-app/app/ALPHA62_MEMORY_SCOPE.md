# Alpha62 · Scene-scoped character memory

## Problem

The retrieval policy already restricts relationship, secret, and knowledge blocks to characters explicitly identified in the scene and listed in `known_by`. However, the `character` category previously treated every named character profile as eligible whenever no known character name appeared in the scene.

That broad fallback could inject unrelated profiles, including profile content that should not influence a scene with no identified owner.

## Policy

- A named `character` block is eligible only when its owner is explicitly mentioned in the scene text.
- A character block with no owner remains eligible as generic shared context.
- Relationship, secret, and knowledge blocks retain their stricter `known_by` rule. The subject/owner may be absent from the scene when an explicitly present reader is authorized to know the information.
- Ranking must not apply a second owner-presence penalty to relationship blocks after `known_by` has already authorized retrieval.
- World, event, chronology, location, and protagonist memory keep their existing retrieval policy.
- Matching remains case-insensitive and uses whole-phrase boundaries.

## Performance and compatibility

This is a small in-memory eligibility check over the existing bounded memory archive. It adds no model inference, I/O, timers, background jobs, or prompt expansion. Narrator generation and Orchestrator scheduling remain unchanged.

## Regression coverage

- Named character profile is excluded when the scene identifies no character.
- Generic owner-less character context remains eligible.
- Explicitly mentioned character profile remains retrievable.
- Existing isolation and knowledge-boundary tests remain in place.
