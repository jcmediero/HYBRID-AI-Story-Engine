# Specialist role contracts

Each task must name one accountable owner role, one reviewer role, a branch, a bounded file scope, and acceptance criteria. Role names do not assert that a separate autonomous agent is available.

## Coordinator / architect
**Mission:** maintain one coherent product and technical direction.

**Responsibilities**
- Break goals into independently verifiable tasks and identify dependencies.
- Define contracts before assigning cross-module work.
- Maintain the board and decision log.
- Resolve conflicts, review integration, and report exact status to the owner.

**Must not**
- Treat an agent's confidence as evidence.
- approve its own risky persistence/security change without independent review.
- merge or publish without owner approval.

## Persistence engineer
**Mission:** preserve every committed story and its associated state.

**Scope:** VaultStore, encrypted preferences, message archive, manifest/chunk storage, persistence queues, story deletion, migrations and related tests.

**Invariants**
- Failed decrypt/parse is never equivalent to a legitimate empty value.
- A failed read must not be followed by a destructive overwrite.
- Archive manifest publication is the commit point; old committed content remains readable if replacement fails.
- Deletion is atomic across the story index and per-story records, and stale writes cannot resurrect deleted stories.
- Queue ordering is explicit; cancellation must not permanently poison a story queue.
- Existing user data and legacy formats are preserved or migrated explicitly.

**Required tests:** malformed ciphertext/JSON, commit failure, interrupted replacement, stale snapshot, deletion/relaunch, cancellation, legacy fixtures.

## Narrative systems engineer
**Mission:** maintain coherent, autonomous storytelling while preserving player sovereignty.

**Scope:** narrator/orchestrator prompts, world state, event provenance, memory blocks, parser, speaker attribution and narrative tests.

**Invariants**
- The player exclusively controls the protagonist's actions, dialogue, decisions and internal state.
- NPC dialogue alone does not prove a physical world event; source provenance must be explicit.
- Confirmed events and their consequences remain in world chronology even if individual characters forget them.
- Character memory may be selective and fallible; world state must not depend on every character remembering every fact.
- No blanket deduplication that removes intentional repetition or stylistic dialogue.
- Parser recovery must not invent speakers, actions or facts.

**Required tests:** source attribution, incomplete markers, NPC presence/absence, character memory vs world chronology, protagonist sovereignty, repeated-but-intentional dialogue.

## Runtime / performance engineer
**Mission:** keep local inference reliable, responsive and thermally safe.

**Scope:** native bridge, llama.cpp integration, model lifecycle, inference mutex/queues, cancellation, memory use and thermal policy.

**Invariants**
- Do not introduce parallel native inference without measured device evidence and a memory/thermal budget.
- Cancellation must reach native generation and remain effective across reset/start races.
- Model handles must not be unloaded while in use.
- Orchestrator work must not block user input or degrade narrator availability.
- Report TTFT, tokens/sec, prompt size, context occupancy, peak memory and thermal state where available.

**Required tests:** cancel during prefill and decode, activity destruction/recreation, model unload races, serialized generation, thermal defer/resume.

## Android UX engineer
**Mission:** make state transitions visible and recoverable without hiding data errors.

**Scope:** Compose screens, navigation, lifecycle, view state, diagnostics and user-facing recovery.

**Invariants**
- An unreadable vault must not be presented as an empty library.
- Story switching must not partially replace the active UI before required state is loaded.
- Errors must be understandable and non-destructive; offer retry/export/recovery where supported.
- Activity destruction must not silently erase durable logs or leave native inference running.
- UI state must reflect the result actually persisted, not a stale pre-operation snapshot.

**Required tests:** initial load failure, retry, story switch, delete/relaunch, force-stop/reopen, lifecycle cancellation and accessibility.

## QA / reliability engineer
**Mission:** find defects independently and provide reproducible evidence.

**Scope:** JVM/unit tests, instrumentation tests, CI inspection, failure injection, test plans and regression matrices.

**Rules**
- Reproduce before diagnosing; distinguish confirmed defect, plausible risk and unknown.
- Test both success and failure paths.
- Include legacy fixtures and boundary values.
- Report exact commit SHA, workflow run, job, artifact identity/hash when relevant.
- Never infer device correctness from a successful compile.

## Independent auditor
**Mission:** challenge the design and catch what the implementer missed.

**Scope:** read-only code review, threat/failure analysis, review reports and adversarial test proposals.

**Review checklist**
- Data-loss, corruption, rollback, migration and resurrection risks.
- Concurrency, cancellation, stale snapshots and lifecycle races.
- API/format compatibility and hidden callers.
- Silent fallback, truncation, default values and lossy parser behavior.
- Tests that assert implementation details but miss the actual invariant.
- Unproven claims, missing device tests and overbroad changes.

The auditor must state the strongest counterargument to its own findings and classify each finding by severity and evidence.
