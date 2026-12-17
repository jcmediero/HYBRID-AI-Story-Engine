# HYBRID AI Story Engine · Architecture decisions

> Append-only decision log. Record durable decisions, their rationale, alternatives considered, consequences and status. Update an existing entry only to mark it superseded or corrected; do not silently rewrite history.

## Decision record format

- **ID / date**
- **Status:** proposed, accepted, superseded, rejected
- **Decision**
- **Context**
- **Alternatives considered**
- **Consequences / trade-offs**
- **Revisit when**

---

## ADR-001 · Experimental branches and explicit integration approval

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** All development proceeds on experimental branches and draft pull requests. Do not merge to `main`, or otherwise alter the stable branch, without the user's explicit approval.
- **Context:** The project is evolving quickly and experimental native/runtime changes can affect installation, model loading, performance and story data.
- **Alternatives considered:** Direct commits to `main`; automatic merge after CI.
- **Consequences / trade-offs:** Slightly more branch/PR management, but clear isolation, reviewability and rollback. CI success alone does not authorize integration.
- **Revisit when:** The user explicitly approves a release/integration milestone or a mature release process is established.

## ADR-002 · Narrator-first execution; Orchestrator is asynchronous

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Narrator generation must not wait for Orchestrator analysis, memory selection or persistence. Orchestrator work is bounded, asynchronous, cancelable, concurrency-controlled and recoverable.
- **Context:** Narrator TTFT and uninterrupted writing are core user experience priorities; background memory work must not block a new player turn.
- **Alternatives considered:** Synchronous memory update before Narrator generation; unbounded background processing.
- **Consequences / trade-offs:** More lifecycle, queue and recovery complexity. Requires durable cursors and careful stale-work cancellation, but protects responsiveness.
- **Revisit when:** Only if a measured architecture proves a different design preserves the same responsiveness and recovery guarantees.

## ADR-003 · Atomic memory commit and cursor advancement

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Canonical story memory, segmented memory, optional personality memory, pending/recovery state and recovery cursor must be committed as one logical transaction. Advance the cursor only after strict output validation and confirmed durable persistence.
- **Context:** Invalid, interrupted or partially persisted Orchestrator output must never cause unprocessed history to be skipped or memory layers to disagree.
- **Alternatives considered:** Persisting each memory layer independently; advancing cursor before persistence; best-effort partial commits.
- **Consequences / trade-offs:** Commit path is more complex and may require retries. Recovery can repeat a bounded batch, but must not silently lose it.
- **Revisit when:** Storage backend changes or transaction semantics are strengthened without weakening the invariant.

## ADR-004 · Invalid Orchestrator output cannot mutate any memory layer

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** A response that fails strict canonical memory validation must not persist personality proposals or other derived memory changes from that same response.
- **Context:** Alpha67 closes a gap where personality proposals could be parsed and persisted even if canonical continuity JSON was rejected.
- **Alternatives considered:** Accepting personality proposals independently; attempting partial salvage of malformed output.
- **Consequences / trade-offs:** Some potentially useful proposals are discarded and must be regenerated on retry. This is preferable to accepting inconsistent partial state. Future structured multi-section contracts could permit independent validation only if each section has explicit integrity and transaction rules.
- **Revisit when:** The Orchestrator output contract is redesigned with independently validated, versioned sections and atomic commit semantics.

## ADR-005 · No performance tuning without controlled measurements

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Do not change inference parameters, KV cache, quantization, CPU backend selection, thread counts, batch/microbatch or thermal thresholds based on intuition alone. Use controlled comparisons and preserve a known baseline.
- **Context:** The S24 Ultra tests show substantial TTFT/prefill variation. Thermal policy deferral does not itself prove the device overheated.
- **Alternatives considered:** Aggressive tuning based on isolated logs; lowering model quality or thread counts pre-emptively.
- **Consequences / trade-offs:** Optimization may progress more slowly, but conclusions will be trustworthy and less likely to regress quality or thermals.
- **Revisit when:** Comparable measurements identify a specific bottleneck and a reversible experiment can isolate it.

## ADR-006 · Device capability abstraction, not S24-only assumptions

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Use the Samsung Galaxy S24 Ultra as the initial performance reference, but build device capability detection and adaptive profiles so other Android SoCs and memory tiers can be supported without degrading the reference device unnecessarily.
- **Context:** Long-term Android compatibility includes Snapdragon, MediaTek, Exynos, midrange phones and tablets.
- **Alternatives considered:** Hardcode the current S24 Ultra configuration; use one conservative profile for every device.
- **Consequences / trade-offs:** Additional capability and testing code; behavior must be validated per device because equal SoCs do not guarantee equal thermal or memory behavior.
- **Revisit when:** Device telemetry and field data justify changes to capability tiers or backend dispatch.

## ADR-007 · Durable project handoff documentation

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Maintain `PROJECT_CONTINUITY.md` as the living session handoff and `DECISIONS.md` as the append-only architectural decision log. Update them on meaningful milestones and consult them at the start of future development sessions.
- **Context:** Long-running work spans many chats; conversation context can be truncated or unavailable.
- **Alternatives considered:** Rely only on chat memory; maintain one ever-growing summary with no decision history.
- **Consequences / trade-offs:** Small documentation overhead, but fewer repeated investigations and less risk of reversing settled constraints. The repository files are the durable source; verify live branches and CI because documents can become stale.
- **Revisit when:** Documentation becomes cumbersome; preserve the decision history even if the format changes.

---

## ADR-008 · Single-object balanced extraction for Orchestrator output

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Parse one balanced top-level JSON object from Orchestrator output, respecting quoted strings and escapes. Permit ordinary explanatory text around it, but reject concatenated objects and stray braces outside it. Use the same extractor for canonical memory, personality proposals and segmented memory.
- **Context:** The previous first-opening/last-closing-brace approach could accidentally combine multiple objects or be confused by braces embedded in string values. Separate extraction logic across memory layers also risks inconsistent acceptance.
- **Alternatives considered:** Continue using first/last brace indices; duplicate ad hoc parsing in each subsystem; require the model to emit absolutely no surrounding text.
- **Consequences / trade-offs:** A small linear scan adds negligible work to the background Orchestrator path and improves integrity. Some ambiguous outputs that might previously have been partially accepted are now rejected and retried.
- **Revisit when:** The Orchestrator adopts a transport with explicit structured-output boundaries or typed tool output.

## ADR-009 · External inference providers and SillyTavern data compatibility

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Add an extensible external inference-provider system while retaining the native Android llama.cpp provider as the default. Initial remote compatibility targets are OpenAI-compatible APIs (including configured oobabooga and KoboldCpp endpoints) and a KoboldAI-compatible API adapter where needed. Also support importing SillyTavern Character Card V2/V3 and World Info/Lorebook data into HYBRID AI's native story/character model.
- **Context:** The user wants to use external engines for access to larger models or PC hardware, while reusing established character and lorebook assets. HYBRID AI must retain ownership of narrative rules, memory, continuity and orchestration.
- **Alternatives considered:** Remain local-only; embed the SillyTavern frontend; delegate memory and narrative orchestration to external clients; support only one proprietary server API.
- **Consequences / trade-offs:** Provider adapters introduce networking, authentication, streaming/cancellation and compatibility work. Imports require explicit mapping of character and lorebook semantics, with unsupported fields surfaced rather than silently discarded. Remote providers may reduce mobile inference load but introduce network latency, availability and privacy considerations.
- **Guardrails:** Local llama.cpp remains the default. Provider changes must not bypass HYBRID AI memory validation or Narrator-first scheduling. Credentials are stored securely; remote story transmission is explicit; no imported scripts/extensions are executed. Character identity is reusable, while relationships, memories and evolution remain story-specific.
- **Delivery order:** Complete Orchestrator durability first; then provider contract/fake tests, OpenAI-compatible adapter, KoboldAI adapter, connection security and per-story selection; then Character Card V2/V3 import and Lorebook/World Info import.
- **Revisit when:** A provider/API becomes unmaintained, a format revision materially changes semantics, or a measured product need justifies broader client/API interoperability.


## ADR-010 · Optional character voice and AI visual generation

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Add optional per-character voice playback and AI visual generation as future modular studios. Start voice support with native Android TTS and evaluate cloud/custom TTS providers; create a provider-neutral image-generation pipeline. Pollinations and Hugging Face Inference Providers are candidates for evaluation, not mandatory dependencies.
- **Context:** The user wants stories to become audiovisual experiences, with recognizable character voices and generated character/scene imagery. These features should deepen immersion without compromising Narrator TTFT, Orchestrator isolation, device thermals, privacy or APK size.
- **Alternatives considered:** Build a single-provider dependency; use Web Speech API as the only native voice engine; bundle image models in the APK; make media generation synchronous with story turns.
- **Consequences / trade-offs:** Provider adapters, media caching, consent and cost controls add complexity. Cloud providers may offer stronger voices/images but introduce network latency, cost, data transfer and changing content policies. Native TTS offers a practical offline baseline but limited voice customization.
- **Guardrails:** Media jobs are asynchronous, cancellable and outside the Narrator critical path. No unrestricted/no-filter guarantee and no bypassing provider safeguards. Support lawful fictional creative freedom within provider rules; require consent/rights for real-person voice cloning or likeness use. Never execute provider/import scripts. Make external media transmission explicit and protect credentials/reference images.
- **Delivery order:** Complete Orchestrator durability and provider foundation; add native Android TTS and per-character voice assignment; evaluate cloud TTS; add provider-neutral image generation and reference consistency; integrate caching/gallery and character/scene links.
- **Revisit when:** Provider quality, pricing, licensing, content policy, privacy or Android integration changes materially, or device testing shows an unacceptable impact on responsiveness or thermals.


## ADR-011 · HYBRID AI-owned intelligence architecture and gradual model specialization

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** HYBRID AI will own its intelligence architecture and pursue role-specialized Narrator and Orchestrator models as a long-term goal. Begin with existing open models and modular providers; consider fine-tuning/LoRA only after establishing datasets and reproducible evaluations. Training a foundation model from scratch is not a near-term objective.
- **Context:** The product should develop a distinct narrative identity and reliable memory behavior without depending permanently on one model vendor or paying the cost of premature large-scale model training.
- **Alternatives considered:** Remain a thin frontend around third-party models; immediately train a foundation model; fine-tune before building quality and regression evaluations.
- **Consequences / trade-offs:** Owning orchestration, evaluation, memory and role contracts creates a durable product identity while retaining provider flexibility. Model specialization adds dataset governance, training, versioning, evaluation and deployment complexity. Smaller adapters may offer a practical first step but gains must be demonstrated.
- **Guardrails:** Narrator and Orchestrator are evaluated separately. No private story/user data enters training without explicit opt-in and privacy controls. No specialized model replaces a validated baseline without regression tests and staged approval. Preserve streaming, memory transaction guarantees, Android capability adaptation and thermal constraints.
- **Delivery order:** Stabilize Orchestrator and provider interfaces; build curated benchmark/evaluation suites; establish baselines; experiment with small LoRA/adapters; deploy optional validated role-specialized models; reconsider foundation-model training only if scale, expertise, compute and evidence justify it.
- **Revisit when:** Evaluation data and product scale demonstrate a measurable advantage from specialization, or a credible compute/data/training plan makes custom pretraining viable.


## ADR-012 · Continuous low-impact story memory maintenance

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** The Orchestrator maintains story memory asynchronously through event-driven and periodic reviews, bounded batches, idle gaps and durable recovery. It never blocks Narrator generation. It does not run as an always-on service after the app process is gone; pending work is persisted and resumes when the story and model are available again.
- **Cadence:** Meaningful narrative changes trigger review; scheduled reviews occur every two player turns during the first six turns and every four turns thereafter.
- **Resource guardrails:** At most three complete messages / 1,600 event characters per batch; five-second gap between successful batches; current Orchestrator inference cap of two CPU threads and 320 output tokens; Android thermal deferral remains authoritative. No extra inference while Narrator or history mutation is active.
- **Durability:** The recovery cursor advances only with a confirmed memory commit. Cancellation, thermal deferral, malformed output and failed persistence leave work pending for later recovery.
- **Alternatives rejected:** Continuous polling/inference, a permanent foreground service/wake lock, or launching a heavy local model from a background worker after process death. These options risk battery, RAM, thermal load or user-visible latency.
- **Trade-offs:** Memory may be briefly behind the latest scene while the device is busy, the app is backgrounded or the model is unloaded. This is preferable to interrupting the Narrator or forcing sustained device load.
- **Revisit when:** Device telemetry shows the batch limits/cadence are too aggressive or too slow, or a safe memory-pressure-aware model lifecycle is implemented and measured.


## ADR-013 · Repair ambiguous persisted message chronology before recovery

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Before Orchestrator recovery consumes persisted chat history, validate that message sequence identities are positive, unique and strictly increasing in stored chronological order. If sequence metadata is ambiguous, rebuild the sequence numbers from the stored list order, invalidate older memory-update tickets, mark recovery pending and reset the recovery cursor.
- **Context:** The recovery planner requires unique sequence identities and orders events by sequence. Duplicate or decreasing values could otherwise cause recovery to reject the history or process events in an order different from the persisted chat chronology.
- **Alternatives considered:** Reject the story history and leave recovery blocked; sort ambiguous entries by sequence; repair only individual duplicate values.
- **Consequences / trade-offs:** A malformed history may require a full memory replay, which can add bounded Orchestrator work later. This is preferable to silently reordering or skipping canonical events. Valid sparse monotonic sequences remain unchanged.
- **Guardrails:** Repair is deterministic and local; it performs no model inference, does not alter Narrator prompts or runtime settings, and never advances the recovery cursor. The existing pending-memory transaction ensures the canonical memory is rebuilt from the repaired history.
- **Revisit when:** Message storage moves to a schema with database-enforced unique ordered identities or recovery uses a stronger event-log identity model.

## Future entries

Add a new ADR for decisions that materially affect architecture, data integrity, performance, compatibility, security or user-facing product behavior. Do not create an ADR for routine implementation details.


## ADR-014: Compact per-story Narrator style presets

- **Status:** Accepted for the initial implementation in Alpha74.
- **Decision:** Store a stable style-preset key on each story and resolve it to a short, deterministic instruction when building the Narrator system prompt. Initial presets are Balanced, Epic Fantasy, Dark Fantasy, Horror, Friendly/Warm and Cinematic. Missing or unknown keys resolve to Balanced.
- **Context:** The Narrator needs a configurable creative voice per story, while its permanent behavioral contract and stable prompt prefix must remain intact for continuity and KV-prefix reuse.
- **Alternatives considered:** Append style instructions to every user turn; expand the permanent core rules; use free-form prompts and multiple sliders immediately.
- **Consequences / trade-offs:** The style instruction is included only for non-balanced presets and remains stable for the story. Presets are compact and predictable; Alpha74 also supports changing the preset during an active story, with the change applying to the next generation.
- **Guardrails:** Style presets are subordinate to NarratorCoreRules, player agency, canonical continuity and safety. They do not invoke another model or the Orchestrator and do not alter inference parameters. Legacy stories default to Balanced.
- **Revisit when:** Evaluate tone/intensity settings and narrator presence/fourth-wall controls without bloating the system prompt.


## ADR-015: Independent per-story Narrator emotional tone and intensity

- **Date:** 2026-12-16
- **Status:** Accepted for the initial implementation in Alpha75.
- **Decision:** Store an independent tone key and intensity key on each story. Tone presets cover neutral, warm, ironic, cruel, unsettling and melancholic. Intensity is a five-position scale: balanced, relaxed, adventurous, tense and anguished. Resolve both to short deterministic instructions in the stable Narrator system prompt.
- **Context:** A genre/voice preset alone cannot express the emotional attitude or scene pressure the player wants. These controls should complement rather than replace the existing style preset.
- **Alternatives considered:** Free-form per-turn instructions, sampling changes, extra model calls, and a single combined preset matrix.
- **Consequences / trade-offs:** Two compact independent controls offer more combinations without multiplying style presets. The slider maps to five discrete semantic levels rather than continuously changing model sampling. Neutral/balanced defaults add no prompt text.
- **Guardrails:** Tone and intensity are per-story, encrypted with the existing story record, editable while a story is active, and applied only to the next generation. The intensity setting is committed only when the slider is released, avoiding repeated persistence writes during dragging. Unknown/missing legacy values fall back safely. No extra inference, Orchestrator work, timers, background jobs or sampling changes.
- **Revisit when:** User feedback shows the controls need finer granularity, or evaluation demonstrates that prompt wording needs adjustment. Narrator presence and fourth-wall behavior remain separate controls.

## ADR-016 · Per-story narrator presence and fourth-wall boundaries

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Narrator presence is configurable per story, independently from narrator style, tone and intensity. Initial modes are invisible, occasional, frequent and in-world character; optional persona and fourth-wall controls determine how the narrator may address the player or reader.
- **Context:** The user wants both a traditional invisible narrator and more expressive formats where the narrator can become a companion, commentator or character. These modes must not collapse external commentary into story canon.
- **Alternatives considered:** One global app-wide setting; mixing narrator presence into style presets; treating narrator commentary as ordinary character dialogue.
- **Consequences / trade-offs:** A few compact per-story settings and additional prompt instructions. Character identity is explicit and bounded; the engine must not invent a name, appearance, powers or actions for an undefined narrator entity.
- **Guardrails:** Invisible is the backward-compatible default and adds no presence prompt tokens. No additional model call or background work. Meta-commentary addressed to the player/reader is not a world event, character dialogue, memory or knowledge. Orchestrator instructions explicitly exclude it from canonical memory. Presence settings never override player agency, established canon or character-scoped knowledge.
- **Revisit when:** Dialogue rendering gains typed speaker/aside segments, or user testing shows that stronger structural separation is needed to prevent meta-commentary from entering memory.

## ADR-017 · Typed narrative segments and speaker metadata

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Preserve each chat message's canonical text while attaching small presentation metadata fields for segment kind and speaker name. The Narrator uses a compact marker protocol for attributed dialogue and optional narrator asides/persona speech. A local parser strips markers and produces typed bubbles.
- **Context:** The UI needs to distinguish narration, character dialogue, external narrator commentary and an in-world Narrator character. The Orchestrator must not confuse meta-commentary with canon or character knowledge.
- **Alternatives considered:** Heuristic classification of quotation marks and names; a second LLM pass; storing raw formatting markers in message text; a full JSON output schema.
- **Consequences / trade-offs:** A small stable-prompt instruction and a few output tokens. Parsing adds negligible local work and no model call. Speaker attribution can still be imperfect if the model emits incorrect markers; unmarked text safely remains narration.
- **Guardrails:** Persisted message text remains marker-free and is the canonical source for memory, recovery and diagnostics. Narrator context receives a clean plain-text projection with concise speaker attribution. Orchestrator input receives speaker labels for character dialogue and narrator-character speech, while external narrator asides are omitted entirely from canonical memory input and backstory triggers, and do not consume the Orchestrator event character budget; raw protocol markers are never forwarded. Segment metadata is encrypted with chat history. Legacy records default to player/narration based on role. Fourth-wall and narrator-character markers are accepted only when enabled by story configuration. Incomplete generations retain partial segment text and metadata.
- **Revisit when:** Character Studio supplies stable character IDs and portraits, enabling speaker IDs/avatar lookup rather than name-only metadata; or when evaluation shows the marker protocol harms output quality.


## ADR-018 · Stable story-scoped speaker identities

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Assign deterministic UUID speaker identities to typed narrative segments and persist them with encrypted chat messages. IDs are scoped to a story and derived from segment role plus a normalized speaker key.
- **Context:** Typed dialogue now has speaker names, but future Character Studio portraits and reusable character profiles need a stable lookup key that does not depend on UI labels or message position.
- **Alternatives considered:** Use display names as avatar keys; allocate random IDs per message; introduce a full character registry immediately.
- **Consequences / trade-offs:** Same normalized character name resolves to the same ID within a story; the same name in another story gets a different ID. Narrator-as-character keeps one identity if its display name changes. A character rename or two distinct characters sharing the same normalized name still needs an explicit alias/registry migration in a later Character Studio phase.
- **Guardrails:** Legacy messages read with an empty speaker ID; no history rewrite or extra model call. IDs are local, deterministic, and never sent to either model. Narration has no speaker ID. Existing clean message text, Orchestrator projection, generation scheduling, and thermal policy remain unchanged.
- **Revisit when:** Character Studio introduces explicit character records, aliases, portraits and user-controlled identity merges.


## ADR-019 · Per-story character catalog and alias identity

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Introduce an explicit encrypted character catalog per story. Each record has a stable ID, canonical name, aliases, description, background and an opaque portrait reference.
- **Context:** Typed narrative segments and speaker IDs need a durable character lookup that survives renames and supports future Character Studio portraits. Display names alone are not reliable identifiers.
- **Alternatives considered:** Keep using names as avatar keys; build the entire Character Studio and media pipeline at once; make the Orchestrator infer and maintain the registry.
- **Consequences / trade-offs:** Initial IDs deliberately reuse the existing deterministic speaker-ID algorithm, preserving historical dialogue attribution. Renames retain the prior canonical name as an alias. Duplicate normalized names/aliases are rejected. This phase adds the data contract only, not character-editing UI, portrait generation, or automatic character extraction.
- **Guardrails:** Records live in the existing encrypted story document. Legacy stories decode with an empty catalog. Catalog metadata is not injected into Narrator/Orchestrator prompts or canonical memory. Portrait references are opaque IDs; no file access or generation occurs. No extra inference or background work.
- **Revisit when:** Character Studio adds user-facing character management, image references, portrait storage and explicit identity merge workflows.


## ADR-020 · Lightweight per-story Character Studio

- **Date:** 2026-12-16
- **Status:** Accepted
- **Decision:** Add a compact Character Studio for creating, editing and deleting supporting-character records within each story. The editor manages canonical name, aliases, description/personality and background. The protagonist's existing profile remains separate.
- **Context:** Alpha79 establishes an encrypted character catalog and stable speaker IDs. Users need a direct way to curate character identities before portrait generation and richer character workflows exist.
- **Alternatives considered:** Automatically extract every character through the Orchestrator; inject the entire catalog into every Narrator prompt; wait until the image-generation pipeline is ready before exposing character management.
- **Consequences / trade-offs:** Users own the catalog and can correct names/aliases. Character metadata remains local to its story and is not automatically sent to either model. Deleting a record does not rewrite historic chat messages; those messages retain their saved speaker label and text.
- **Guardrails:** Use existing encrypted story persistence; no inference calls, memory updates, media/file operations, background work or thermal-policy changes. Portrait references remain placeholders for a later media phase.
- **Revisit when:** Portraits, reference images, character knowledge scopes and explicit identity merge tools are designed.


## ADR-021 · Rotation-safe chat composition

**Status:** Accepted for Alpha81.

**Decision:** Handle Android orientation and screen-size configuration changes in the existing MainActivity so Compose state and Activity-scoped generation are retained during normal portrait/landscape rotation. Do not force portrait orientation and do not broadly suppress unrelated configuration changes.

**Rationale:** MainActivity currently owns substantial Compose `remember` state and passes Activity `lifecycleScope` into background recovery. Default Activity recreation on rotation can destroy composition state and cancel lifecycle-bound work. A narrowly scoped configuration-change declaration prevents that recreation for the affected configuration changes.

**Trade-off:** The Activity remains alive across rotation, so Compose must respond to updated configuration and layout constraints. This needs real-device validation in both orientations. Process death remains a separate recovery scenario and is not solved by this decision.


## ADR-022 · Encrypted paged chat history

**Status:** Accepted for design; implementation pending.

**Decision:** The chat viewport initially renders the newest 30 messages. When the user reaches the top, it reveals a contextual control to load the preceding 30 messages; an optional "Mostrar todo" action may load all remaining messages on explicit request. Loading older messages prepends them without changing chronological order or the reader's visible anchor. The control is absent when no older messages remain.

**Storage direction:** Replace the single per-story encrypted history blob with independently encrypted, sequence-addressable chunks plus a small manifest. New messages should append to the active chunk rather than decrypting and rewriting the entire archive on every turn. Use AES-GCM with a fresh IV for each encrypted chunk. Keep stable message IDs and monotonic sequence values.

**Legacy migration:** Read the existing messages_<storyId> blob, validate and repair its sequence identities using the current repair rules, write bounded chunks, decrypt and verify the newly written chunks and message count, then publish the new manifest as the commit point. Retain the legacy blob until manifest verification succeeds; recovery must be idempotent after interruption and must never expose a partial archive as complete. Remove the legacy blob only after a successful verified migration.

**Read contracts:** Provide separate APIs for the newest page, a page before a sequence, appending messages, and full-history iteration. The chat UI should hold only pages explicitly requested. Narrator prompt assembly should request only its bounded recent window plus selected memory retrieval. Orchestrator recovery and destructive history edits must use page iteration off the UI thread, not force all messages into the chat's Compose state.

**Compatibility and safety:** Delete, undo, regeneration, history repair, memory recovery cursors, and story deletion must operate across chunk boundaries. Sequence repair must preserve stored chronological order. A failed append or migration must leave the previous committed manifest/history readable. No message may be discarded, summarized, or silently rewritten by pagination.

**Performance guardrails:** No model calls, no prompt expansion, no inference work during page loading. Decryption and serialization run off the main thread. Loading one older page must be bounded by that page's size. Keep the 30-message UI default and page size independently configurable in future without changing the underlying archive format.

**Acceptance tests:** Legacy multi-turn migration; interrupted migration retry; empty and partial final pages; exact-boundary appends; duplicate/out-of-order sequence repair; page prepend ordering and scroll-anchor preservation; append crash safety; full-history iterator equivalence; delete/undo across page boundaries; story deletion cleanup; and proof that Narrator prompt context remains bounded regardless of archive length.

## ADR-022 · Encrypted message archive and bounded chat pagination

- **Date:** 2026-12-17
- **Status:** Proposed; implementation and device acceptance still pending.
- **Decision:** Replace the unbounded chat UI history with a sequence-addressable encrypted archive. Open the newest 30 messages and load earlier pages on demand, while preserving the complete canonical history for generation, edits, recovery and export.
- **Context:** Long conversations should remain navigable without retaining every message in the UI. The archive must survive migration, interruption, app restarts and history mutations without losing or duplicating messages.
- **Alternatives considered:** Keep the entire history in Compose state; slice only the visible UI while retaining a single legacy blob; move immediately to a database-backed streaming store.
- **Consequences / trade-offs:** Chunked storage and manifest publication add migration, concurrency and recovery complexity. The current implementation reduces UI history retention but still materializes full history for several operations, so it is not constant-memory end to end.
- **Guardrails:** Preserve the previous committed archive if staging or manifest publication fails; verify staged encrypted chunks before publishing; fail closed on missing/corrupt chunks; serialize per-story writers; keep legacy compatibility until every reader and writer is migrated. Do not merge the experimental branch into `main` without explicit approval.
- **Acceptance:** Device validation must confirm chronological integrity without duplicates/gaps, older-page loading, append/generation, delete/undo, export, and persistence after force-close/reopen. ADR-022 remains pending until these checks pass.
