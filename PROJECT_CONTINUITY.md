# HYBRID AI Story Engine · Project continuity

> Living handoff document for future development sessions. Read this file before changing architecture or proposing a release.
> Last updated: 2026-12-17. Update this document when a material decision, validated test, branch, release, or blocker changes.

## 1. Product vision

HYBRID AI Story Engine is intended to be a persistent interactive-entertainment platform, not merely a text generator. Target experiences include interactive novel, roleplay, cinematic adventure, narrative open world, and episodic stories on a shared engine.

Core product principles:
- Player agency: never invent the protagonist's actions, dialogue, decisions, or internal emotions.
- Canon and continuity: exact names, appearance, clothing, relationships, chronology, and established facts must remain consistent.
- Character-scoped knowledge: characters only know what they witnessed or learned.
- Flexible storytelling: optional storylines guide rather than dictate; do not reveal twists prematurely.
- Living characters and worlds, with durable story-specific memory.
- Configurable narrator voice, style, personality, presence, and fourth-wall behavior per story.
- Long-term visual features: Character Studio, scene illustration/gallery, reference-image studio, reusable visual identity.
- Dialogue UI should show a character portrait/avatar token and name when that character speaks; narrator token when narrator speaks as an entity.

## 2. Non-negotiable engineering constraints

Priority order:
1. Narrator time-to-first-token (TTFT), prefill and uninterrupted streaming.
2. Orchestrator must never block the Narrator or player sending another message.
3. Preserve story memory, privacy/knowledge boundaries, chronology, and recoverability.
4. Keep Samsung Galaxy S24 Ultra thermals, RAM, CPU and battery under control.
5. Keep narrative quality and continuity.
6. Keep APK size and startup overhead reasonable.

Rules:
- Narrator first: no memory analysis or Orchestrator inference on the critical path before first token.
- Orchestrator is asynchronous, bounded, cancelable, concurrency-controlled, and resumable.
- New player input can invalidate/cancel stale work; do not lose pending history.
- Commit canonical memory and recovery cursor atomically. Advance cursor only after strict validation and durable commit.
- Do not persist partial/invalid model output.
- Do not alter native inference, sampling, KV cache, quantization, thread counts, batch/microbatch, CPU backend or thermal thresholds without a measured reason and a controlled comparison.
- Do not infer overheating or thermal throttling from policy deferral alone. User reports no perceptible overheating in prior tests.
- Distinguish available RAM from total RAM. Device memory snapshots are diagnostics, not free app heap.
- Do not claim performance improvements without comparable measurements.
- Do not hardcode S24 Ultra behavior throughout the app. Use capability detection and adaptive profiles for other Android devices.

## 3. Collaboration and release rules

- Official repository: https://github.com/jcmediero/HYBRID-AI-Story-Engine
- Work on experimental branches and draft PRs.
- Never merge to `main` or change it without explicit user permission.
- Prefer grouped, meaningful milestones over repeated tiny APKs.
- Ask for manual device tests only when hardware, real latency/thermal behavior, or narrative judgement is essential.
- Before any APK handoff: review code and integration, run automated tests, inspect CI logs/warnings, verify APK integrity, manifest/version/package/ABI, size/hash, signing block and certificate identity against the known update key.
- Never call an APK update-compatible unless its signing certificate matches the established identity.
- CI success is a first gate, not a complete quality guarantee.
- Do not claim a build, test, download, or inspection happened unless verified.

## 4. Device and performance baseline

Primary reference device: Samsung Galaxy S24 Ultra, model SM-S928B, Qualcomm Snapdragon SM8650, ARM64, 8 cores, Android API 37. Alpha65 detected 10.8 GiB total memory and HIGH capability tier; this is total memory recognition, not free RAM.

Known Qwen3-4B-Q4_K_M measurements from earlier user tests vary materially:
- TTFT approximately 48–137 seconds in observed runs.
- Decode approximately 3.1–4.5 tokens/s.
- Prefill roughly 7.3–12.8 tokens/s in cited runs.
- Thermal states ranged normal to moderate in diagnostic logs; user reported no perceptible overheating.
These are not a controlled benchmark. Compare same model, role, prompt length, reused KV tokens, new prefill tokens, thread profile, and thermal start/peak/end.

Alpha65 confirmed on device:
- Model loading buttons worked.
- Narrator Qwen3-4B-Q4_K_M loaded.
- Runtime loaded `libggml-cpu-android_armv8.6_1.so` (I8MM backend).
- CPU_REPACK reported active on model weights.
- Q4_K has no compatible KleidiAI kernel on this CPU feature mask; this is not a model-load failure.
- Q4_0 I8MM kernel available; do not assume this means Q4_K uses that kernel.
- SME disabled; warmup 90 ms.
- No new generation/thermal comparison was supplied with that report.

SpicyChat is a user-observed external benchmark: first response perceived around 1–1.5 seconds, but it is not yet established whether this is first visible token or full completion. Do not infer its internal model, hardware, prompt length or architecture. PixelChat is another product reference for personas, characters, avatars and interaction, not a technical blueprint.

## 5. Architecture and product roadmap

### Current technical focus
- Durable Orchestrator memory updates, strict response validation, truncation detection, cancellation and recovery.
- Preserve Narrator/Orchestrator isolation and request-scoped diagnostics.
- Device capability detection and adaptive Android support.
- Measure and reduce prefill/TTFT only with controlled experiments.

### Agreed future product work
### Newly accepted roadmap: external inference engines + SillyTavern compatibility

The user explicitly selected the combined direction on 2026-12-16. This is accepted roadmap scope, not yet implemented.

**A. External inference provider system**
- Preserve the native llama.cpp Android engine as the default local provider.
- Add a provider abstraction with capability discovery and adapters, initially:
  - OpenAI-compatible HTTP API for servers such as oobabooga/Text Generation WebUI and KoboldCpp when configured with that API.
  - KoboldAI-compatible API adapter for KoboldCpp/Kobold endpoints where provider-specific capabilities are needed.
- Support token streaming, cancellation, model discovery where available, request-scoped diagnostics, error mapping and context/token limits.
- Allow Narrator and Orchestrator to select separate providers/models per story in a later UI milestone; defaults remain local until explicitly changed.
- Preserve the same HYBRID AI prompt assembly, character-knowledge boundaries, memory validation, continuity rules and Narrator-first scheduling regardless of provider.
- Network safety: explicit endpoint setup, encrypted credential storage, clear LAN/remote status, TLS for remote endpoints, no automatic public exposure of local servers, and user confirmation before sending story content to an external machine/service.
- Graceful fallback/offline behavior; provider loss must not corrupt story state or advance memory cursors.

**B. SillyTavern data compatibility**
- Import Character Card V2/V3 JSON and supported character-card image metadata where practical.
- Import World Info/Lorebook JSON, including entries, keys/secondary keys, insertion order, selective activation and scan-depth settings where representable.
- Map imported content into native character identity, personality, scenario, example dialogue and lorebook-entry structures without executing imported scripts/extensions.
- Keep reusable character identity separate from story-specific instance, relationships, memories and evolution.
- Preserve unknown fields in import metadata where feasible, and report unsupported features rather than silently discarding them.
- No requirement to embed or clone the SillyTavern frontend. The goal is data interoperability and selected workflow compatibility.

**Suggested delivery order**
1. Finish Orchestrator durability/cancellation/recovery and validate the current memory invariants.
2. Implement provider contracts and a fake/test provider; preserve streaming and cancellation semantics.
3. Add OpenAI-compatible adapter, then KoboldAI-compatible adapter; verify against local test servers before device networking.
4. Add connection management/security and per-story provider selection.
5. Implement Character Card V2/V3 import with round-trip/fixture tests.
6. Implement Lorebook/World Info import with activation-rule mapping, preview and explicit unsupported-field report.
7. Only then add broader external UI/API interoperability if the product needs it.

**Acceptance criteria**
- Switching provider does not change story data or weaken memory validation.
- Narrator streaming starts without waiting for Orchestrator.
- Cancellation and network failure leave pending memory recoverable.
- Secrets/endpoints are not leaked in diagnostics or exports.
- Imported character/lorebook data is previewable, validated and reversible; no imported script execution.
- Performance is measured separately for local and remote providers; remote latency is not compared directly with local decode throughput.
- SillyTavern compatibility is based on documented data formats and fixtures, not assumptions about private internals.


- Narrator style studio per story: genre, tone, intensity, voice, creativity/fidelity sliders. Keep prompt compact to protect prefill/KV reuse.
- Narrator presence / fourth wall: invisible, occasional, frequent; neutral/ironic/friendly/sarcastic/mysterious; voice or in-world character; configurable knowledge and interaction.
- Optional flexible storyline.
- Character identity reusable across stories, while relationships, memories and evolution remain story-specific. Keep identity, story instance/state, and user persona separate to prevent cross-story contamination.
- Visual pipeline shared by scene illustrations, character portraits, reference images and gallery. Prefer local/cache/on-demand architecture where practical; external providers selectable for stronger models; do not inflate APK or heat device unnecessarily.
- Character Studio: portrait/full body, expressions, clothes, poses, consistent identity, strict-to-flexible variation.
- Reference images: user-provided references categorized as character/place/object/creature, with consent and privacy respected.
- Avatar/name token in dialogue UI, shown when a character speaks.

### Newly accepted roadmap: character voices + visual generation

The user wants optional spoken character dialogue and AI-generated visual content to deepen immersion. This is accepted as a future product direction, not implemented.

**A. Character Voice Studio**
- Optional playback of character dialogue and narrator lines, with per-character voice identity and per-story assignment.
- Voice profile may include language, accent, timbre/persona, pitch, pace, emotional delivery and pronunciation hints; preserve the character's voice consistently across scenes.
- Start with Android system TTS / available device voices as a low-cost, offline-capable baseline. Web Speech API is a possible web/PWA implementation, not the primary native Android contract; its available voices are supplied by the platform/browser and it does not itself create custom AI voices.
- Add pluggable cloud/local TTS providers for designed or licensed custom voices. Pollinations and Hugging Face Inference Providers are candidates to evaluate, not fixed dependencies. Compare voice quality, latency, streaming, language support, custom voice rights, pricing, availability and data retention before selection.
- Cache generated audio by text/voice/settings, synthesize asynchronously, allow interruption/skip, and never block Narrator generation or Orchestrator work. Voice playback is optional and must not increase inference thermal load materially.
- Require explicit consent and rights for voice cloning or voices resembling identifiable people; do not clone a real person's voice without authorization.

**B. Visual Generation Studio**
- Optional generation/editing of character portraits, full-body references, expressions, outfits, creatures, locations and chronological scene illustrations/gallery.
- Build on one shared provider abstraction for text-to-image and image editing, connected to Character Studio and Reference Image Studio.
- Evaluate Pollinations and Hugging Face Inference Providers alongside other providers. Do not hardwire either service until testing current models, content rules, pricing, latency, image-edit/reference support, licensing, privacy and output retention.
- Preserve character identity using approved reference images, reusable character prompts/metadata and provider-supported image references. Keep image generation off the Narrator's critical path; generate on demand, queue/cancel jobs, cache outputs and download only when requested.
- Store images/audio outside the APK where practical; keep local storage manageable and user-controlled.

**C. Creative freedom and provider safeguards**
- Aim for broad creative flexibility for fictional stories, including mature themes where lawful and supported by the selected provider. Do not promise an unrestricted/no-filter mode or bypass a provider's safety systems, terms or applicable law.
- Make provider content policies, age restrictions and unavailable categories visible before connection/use; allow provider selection so the user can choose a service whose published rules fit the intended fictional use.
- Distinguish fictional characters from real people. Respect consent, likeness/voice rights, privacy and safeguards against non-consensual sexual imagery or voice impersonation.
- HYBRID AI should not silently rewrite prompts to evade provider restrictions. If a provider rejects a request, explain the limitation and let the user choose a compliant alternative.

**Suggested delivery order**
1. Finish Orchestrator durability and external inference provider foundation.
2. Add a provider-neutral media job contract (capabilities, async progress, cancellation, errors, cost/limits, privacy metadata).
3. Implement native Android TTS playback and character voice assignment as the simplest voice milestone.
4. Add cloud TTS adapters and optional custom/licensed voice design after provider review.
5. Implement image provider adapters, beginning with a small proof-of-concept and reference-image consistency tests.
6. Integrate both studios with character profiles, scene history, cache and gallery; only then consider richer real-time dialogue/audio.

**Acceptance criteria**
- Voice and image generation never block first Narrator token or memory commits.
- User can disable either feature, interrupt/cancel generation and delete cached media.
- Per-character identity remains consistent; imported/generated media is attached to the correct character or scene.
- Credentials and private reference media are protected; external transmission is explicit.
- Provider failures do not corrupt story state. Costs, limits and provider restrictions are visible.
- Local TTS remains available when offline; external media services are optional.

- Separate copy actions for full diagnostics and narrative chat text.
- Multiplatform Android: S24 Ultra first, then Snapdragon variants, MediaTek/Exynos, midrange phones/tablets via capability detection and adaptive profiles.

## 6. Important validated history

- Alpha47: user validated on S24 Ultra. Update install preserved stories; Narrator did not wait for Orchestrator; delete/undo restored memory; thermals acceptable.
- Alpha50: legacy relationship migration fix and protagonist included as a known reader. CI/APK inspected; not separately user-validated.
- Alpha54: NarratorCoreRules v3 and request-scoped diagnostics. CI and APK inspected; not user-validated.
- Alpha56: Orchestrator bounded batch/prompt budgets and NarratorCoreRules v4. CI and APK inspected; not user-validated.
- Alpha57: adaptive story opening and early discovery scheduling. CI/APK inspected; not user-validated.
- Alpha58/59: CPU_REPACK and backend diagnostic experiments. User narrative feedback: protagonist agency, clothing continuity, exact names, NPC consistency and repetition need improvement. Performance tests were not controlled; Alpha59 logs duplicated Alpha58 in one section.
- Alpha60: fixed generation coroutine scope lifecycle bug found in Alpha59 (`The coroutine scope left the composition`).
- Alpha61: runtime-dispatched ARM I8MM backend foundation.
- Alpha62: durable memory recovery, shared snapshot, strict JSON and NarratorCoreRules v5.
- Alpha63: optional storyline and lightweight memory bridge.
- Alpha64: native backend packaging/load fix. `useLegacyPackaging = true` extracts dynamic CPU backend .so files. APK inspected; user later confirmed Alpha65 model loading works.
- Alpha65: device capability foundation. User confirmed buttons/model loading and provided runtime hardware/backend diagnostics.
- Alpha66: available-memory snapshot before model load. CI run 49827848325 passed. The previous CI log was initially interpreted as missing persistent signing secrets; keep its artifact out of update workflows unless its certificate is independently compared.

## 7. Current active branches / pull requests (as of 2026-12-16)

- PR #85, Alpha66: https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/85
  - Branch: `experiment/alpha80-available-memory-diagnostics`
  - Base for Alpha67 work.
  - Adds system available/total/threshold RAM snapshot immediately before model load and low-memory flag.
  - Diagnostic only; no memory-driven policy changes.
  - CI passed (run 49827848325), but persistent signing secrets were incomplete. Inspect artifact if needed; do not assume update-compatible.

- PR #87, Alpha68: https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/87
  - Branch: `experiment/alpha82-balanced-orchestrator-json`
  - Base: Alpha67 branch `experiment/alpha81-orchestrator-invalid-output-guard`.
  - Version 1.5.0-alpha.68, versionCode 84.
  - Adds a shared balanced JSON extractor used by canonical, personality and segmented memory parsing.
  - Accepts one complete object with ordinary prose around it; respects braces inside strings and escaped quotes; rejects truncation, multiple objects and stray braces.
  - Adds 8 extractor tests plus 2 strict parser integration regressions.
  - CI run 49848236081 completed success, including JVM regression tests and APK build/upload. Artifact ZIP 30,667,639 bytes, SHA256 924e5c0240939cfe92a451b3634d4adf7f62a0df4cf339cc6d06409a03e5f135; extracted APK 30,667,499 bytes, SHA256 b2c76b72df6854805f5fefd738a028ba731f135a6e02cb635a4ba68bb401547f. ZIP integrity, seven ARM64 libraries and APK v2 certificate were inspected; certificate SHA256 e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829 matches established identity. No apksigner/aapt available, so no full cryptographic/manifest decode claim. Not device-validated.
  - Draft PR, not merged. Main untouched.

- PR #86, Alpha67: https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/86
  - Branch: `experiment/alpha81-orchestrator-invalid-output-guard`
  - Base: `experiment/alpha80-available-memory-diagnostics`
  - Version 1.5.0-alpha.67, versionCode 83.
  - Change: personality proposals are only merged when the complete Orchestrator response passes strict `StoryMemory.fromOrchestratorJson` validation. Invalid/truncated output cannot persist partial personality proposals while canonical memory remains pending.
  - No inference, prompt, KV, sampling, thread, batch, quantization, backend, thermal or Narrator scheduling changes.
  - CI run 49842957377, job 153581215616, passed before a subsequent cleanup removed an unreachable personality-only persistence branch. The Alpha68 build includes that cleanup.
  - Alpha68 branch includes the cleanup and was used as the base for Alpha69.
  - APK artifact was inspected: 30,673,739 bytes, SHA256 `4fdadc401bdeda1f7a90763c4824089a0fcda03d22133c16ba51362828e00bc1`.
  - APK signing v2 certificate SHA256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`, matching the established update identity. ZIP integrity and seven ARM64 native libraries verified.
  - CI emitted 13 existing llama.cpp deprecated API warnings; no build failure.
  - PR is draft, open, not merged. Main untouched.

- PR #88, Alpha69: https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/88
  - Branch: `experiment/alpha83-orchestrator-start-race-guard`
  - Base: Alpha68 branch `experiment/alpha82-balanced-orchestrator-json`.
  - Version 1.5.0-alpha.69, versionCode 85.
  - Adds a final eligibility gate before Orchestrator inference starts, including stale turn, Narrator busy, history mutation and duplicate Orchestrator checks.
  - Applies to both story-resume recovery and post-Narrator background processing; adds five unit tests.
  - No model, prompt, inference, KV, sampling, thread, batch, quantization, backend or thermal policy changes.
  - CI run 49848654668 completed success, including JVM regression tests and APK build/upload. Artifact ZIP 30,666,511 bytes, SHA256 5776de2b070a23dcfe23319ec89f574402ff1110f494616ef7dc5aa305f4b443; extracted APK 30,666,371 bytes, SHA256 80bc7b3361a6e845adbf97ef89b2c2adbeacf77b5d9aed8b6215e3e5d6d91d71. ZIP integrity, seven ARM64 libraries and APK v2 certificate were inspected; certificate SHA256 e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829 matches established identity. No apksigner/aapt available, so no full cryptographic/manifest decode claim. Not device-validated.
  - Draft PR, not merged. Main untouched.

## 8. Known technical details and risks

- Strict Orchestrator parser lives in `data/StoryMemory.kt` as `fromOrchestratorJson`. It validates required strings/arrays, continuity string arrays, character development entries and memory block fields.
- Canonical memory + segmented memory + optional personality memory + pending state + recovery cursor are committed by `VaultStore.commitMemoryUpdate` in a single SharedPreferences editor commit, under `memoryUpdateLock`.
- Cursor must never advance on invalid JSON, stale ticket, cancellation, or failed durable write.
- Recovery path in MainActivity validates output before merge/commit; invalid output leaves backlog pending.
- Alpha67 closes a gap in the normal turn path where personality proposals were parsed before checking canonical output validity.
- Review whether JSON extraction using first `{` and last `}` can accidentally accept unrelated surrounding JSON/text. Consider a balanced-brace/string-aware extractor and explicit truncation/finish-reason detection, but do not overcomplicate without tests.
- Consider fault-injection tests for commit failure, process interruption, stale ticket, cancellation mid-batch, and cursor invariants.
- `SharedPreferences.commit()` occurs on IO dispatcher for heavy persistence; avoid main-thread disk writes.
- Avoid duplicate parser implementations. Keep validation pure and unit-testable.

## 9. Next work sequence

1. Recheck Alpha68 CI job/run and inspect all test/build logs.
2. Review balanced JSON extraction and strict parser integration; keep the extractor shared across memory layers.
3. Continue Orchestrator durability work: cancellation/stale ticket, failed commit, crash recovery, cursor monotonicity and pending backlog.
4. Add fault-injection tests before requesting manual testing.
5. Bundle a meaningful device validation milestone; do not ask the user to install every intermediate APK.
6. Only then return to controlled TTFT/prefill comparisons and narrative quality evaluation.

## 10. Newly accepted product direction: external engines + SillyTavern compatibility

Accepted by the user on 2026-12-16. See ADR-009 in DECISIONS.md and the detailed roadmap in Section 5.

- Integrate external inference engines while keeping native llama.cpp as the default local provider.
- Initial remote targets: OpenAI-compatible API (for configured oobabooga Text Generation WebUI and KoboldCpp servers) and KoboldAI-compatible API for KoboldCpp/Kobold endpoints when provider-specific capabilities are needed.
- Provider abstraction must support streaming, cancellation, capability discovery, request-scoped diagnostics, error mapping and context limits.
- HYBRID AI retains ownership of prompts, memory validation, continuity, character knowledge scopes and Narrator-first scheduling.
- Allow Narrator and Orchestrator to use separate providers in a later milestone.
- Import SillyTavern Character Card V2/V3 and World Info/Lorebook JSON, map supported semantics into native data structures, preview before import, and report unsupported fields.
- Never execute imported scripts/extensions. Keep reusable character identity separate from story-specific relationships, memories and evolution.
- Add explicit network endpoint configuration, secure credential storage, TLS for remote connections and user consent before sending story content externally. No automatic public server exposure.
- Sequence: Orchestrator durability first; provider interface + fake tests; OpenAI-compatible adapter; KoboldAI adapter; connection/security and selection UI; Character Card import; Lorebook import.
- Not implemented yet. Do not divert current Orchestrator reliability work.

## 11. Durable project documentation

- `PROJECT_CONTINUITY.md` is the living session handoff: current state, validated history, blockers and next steps.
- `DECISIONS.md` is the append-only architectural decision log: rationale, alternatives, trade-offs and revisit conditions.
- Update both files when a material milestone or decision changes. Read both at the start of future development sessions, then verify live GitHub state and CI because documents can become stale.

## 12. Session handoff checklist

At the start of a new development session:
- Read this file first.
- Check current PR heads, branch status and CI because this document can become stale.
- Confirm `main` remains untouched.
- Verify current active code from GitHub, not only this handoff.
- Continue from the latest experimental branch; do not guess the latest commit.
- Update this file when a meaningful state changes, including CI result, APK verification, user device feedback, new decision or blocker.
- Clearly label facts as VERIFIED, USER-REPORTED, HYPOTHESIS or PENDING.


### Newly accepted long-term direction: HYBRID AI-owned intelligence and specialized models

The user accepted the recommendation to make HYBRID AI's intelligence architecture and, eventually, its specialized models a long-term product goal. This does not mean training a foundation model from scratch now.

**A. Own the intelligence architecture first**
- HYBRID AI owns orchestration, role contracts, prompt/context assembly, memory, validation, evaluation, narrative policies and provider abstraction.
- Keep model providers replaceable. Open models and external inference engines can power the system without defining its product identity.
- Define specialized roles: Narrator for interactive writing and dialogue; Orchestrator for durable memory and character/world state; a future Narrative Director for pacing, tension and story-level planning only if evaluation shows a real need.

**B. Specialize models gradually**
- Establish curated, consented and privacy-controlled training/evaluation datasets from authored and explicitly approved examples.
- Build repeatable evaluation suites for player agency, continuity, character voice, knowledge boundaries, memory correctness, style control, latency and resource use.
- Start with prompting, structured outputs, retrieval and small adapters/LoRA on suitable open models; compare against unchanged baselines.
- Train separate Narrator/Orchestrator adapters or models only when role-specific gains justify their maintenance and device cost.
- Consider a custom foundation model only if future scale, data, expertise, compute budget and measured product needs justify it. Training from scratch is explicitly not a near-term target.

**C. Android and provider strategy**
- Maintain a compact local model path for supported devices and remote larger-model options through the provider system.
- Model identity/version, adapter compatibility, quantization and device capability must be explicit and diagnosable.
- No model update may silently replace a validated baseline; use offline evaluations, regression tests and staged opt-in experiments.
- Preserve Narrator-first streaming, Orchestrator isolation, memory transaction guarantees, privacy and thermal constraints.

**Suggested sequence**
1. Stabilize memory/Orchestrator and provider architecture.
2. Create narrative quality and memory correctness benchmark datasets/evaluators.
3. Establish a reproducible baseline across local and remote models.
4. Experiment with small LoRA/adapters for Narrator and Orchestrator separately.
5. Deploy only validated specialized models as optional selectable profiles.
6. Reassess custom pretraining only with evidence, funding and sufficient data.

**Acceptance criteria**
- Specialized models measurably outperform the baseline on their intended role without degrading core regressions.
- No private story/user data enters training without explicit opt-in and appropriate controls.
- Model/adapters remain replaceable and versioned; rollback is straightforward.
- Device performance, memory, battery and thermal impact are measured on representative Android tiers.
- HYBRID AI remains usable with existing compatible external providers if a custom model is unavailable.


### Alpha70 direction: continuous, low-impact Orchestrator memory maintenance

The user wants the Orchestrator to keep story memories current in the background without interfering with the Narrator or materially increasing device resource use.

- Treat Orchestrator maintenance as asynchronous work, never part of the Narrator's first-token path.
- Trigger reviews on meaningful narrative changes and periodic checkpoints: every two player turns during the first six turns, then every four player turns.
- Process durable history in bounded batches (currently up to three complete messages and 1,600 event characters per batch); never advance the recovery cursor until the corresponding memory write is confirmed.
- After a successful batch with more pending history, wait five seconds before attempting another batch, and continue only while the same story remains open and the Narrator/history mutation/Orchestrator are idle.
- Keep Orchestrator inference lower priority (currently capped at two CPU threads and 320 output tokens) and respect Android thermal deferral. A deferred/cancelled batch remains pending.
- Do not create a permanent foreground service or wake lock merely to keep the model running. If the Activity/process is destroyed, the durable queue remains and resumes when the story is reopened and the model is available. The model's resident RAM cost is distinct from idle CPU usage and must be monitored separately.
- Future work may add a memory-pressure-aware unload/reload policy, but it must be measured and must not add model reloads to the Narrator's critical path.

**Validation:** Alpha70 JVM tests, native build and APK build completed successfully in GitHub Actions; the APK was inspected for ZIP integrity, manifest, DEX/ARM64 libraries and signing-certificate continuity. Representative device measurements of Narrator TTFT, Orchestrator duration, memory pressure, battery and Android thermal status remain pending. A user's subjective temperature report remains important but does not replace system thermal metrics.


### Alpha71 direction: repair ambiguous message chronology

- Validate persisted message sequence identities before recovery: positive, unique and strictly increasing in stored history order.
- If chronology metadata is ambiguous, rebuild sequence numbers from the stored order, invalidate older Orchestrator tickets, set recovery pending and reset the cursor to zero. This avoids silently sorting duplicate/out-of-order events into a potentially incorrect narrative chronology.
- Preserve valid sparse monotonic sequence numbers and keep the counter monotonic.
- The repair is deterministic local bookkeeping only: no model call, no extra polling, no Narrator prompt or inference configuration change.
- Automated tests cover duplicate, decreasing, missing/non-positive sequences, legacy schema, missing IDs, invalid counters and valid histories.
- Alpha71 branch: `experiment/alpha84-message-sequence-repair`; based on Alpha70 head `9865279ac24f68e77afb1aa42f0c840eccd650bb`. CI run #806 passed (JVM tests, Android build and artifact upload). APK verified: 30,685,899 bytes, SHA-256 `40c5ec00f0fc9ab118fd89344ab19182672da36f3b484169917eeda21a827ce4`; ZIP integrity, manifest/versionCode 87, six DEX files, seven ARM64 libraries and APK v2 signing certificate continuity verified. Certificate SHA-256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`. No device validation or full apksigner verification claimed.


### Alpha72 direction: truthful recovery status and durable-batch continuation

- Recovery UI and activity history distinguish a confirmed `COMMITTED` memory transaction from `PENDING_RETRY`; a failed disk confirmation must not be logged as completed.
- A `PENDING_RETRY` result keeps the session's in-memory view useful but does not advance the recovery cursor, claim durable success, or schedule another Orchestrator inference batch.
- Centralize the continuation gate: only `COMMITTED && hasMorePending` may schedule the next bounded batch. `PENDING_RETRY` and `STALE` never trigger follow-up inference.
- Add JVM regression coverage for all commit-result/cadence combinations.
- No Narrator prompt, model, inference, sampling, KV cache, quantization, native backend, thread, batch-size, or thermal policy changes.
- Alpha72 branch: `experiment/alpha85-recovery-persistence-status`, based on Alpha71. CI/APK validation pending. Draft PR will target Alpha71 branch; main remains untouched.

### Alpha73 · Idempotent memory replay regression coverage

- Branch: `experiment/alpha86-idempotent-memory-replay`; draft PR #91, based on Alpha72 branch `experiment/alpha85-recovery-persistence-status`. Main remains untouched.
- Version `1.5.0-alpha.73`, versionCode 89.
- Added canonical memory merge replay tests: applying the same Orchestrator batch twice must not duplicate characters, facts or open threads; repeated protagonist-background evidence must not be appended twice.
- Added segmented memory replay tests: unchanged block IDs/content retain their existing block (including timestamp), and legacy projection uses stable IDs without creating duplicate blocks.
- Production merge algorithms are unchanged. This is deterministic regression coverage for idempotent merge semantics, not an injected SharedPreferences disk-failure test.
- No new inference, retries, timers, background services, polling, prompt changes, inference parameter changes, native backend changes, thread/batch changes or thermal policy changes.
- Corrected CI run #830 completed successfully: JVM regression tests, Android debug APK build and artifact upload. APK 30,686,159 bytes, SHA-256 `cb6df1c2b74044e5d944d881a12917476b2be76af3bee2cdabc98b372c397358`; ZIP integrity, manifest, six DEX, seven ARM64 libraries and v2 signer certificate SHA-256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829` verified. No device validation claimed.


### Alpha74 · Per-story Narrator style presets

- Branch: `experiment/alpha87-narrator-style-profiles`; draft PR #92, based on Alpha73 branch `experiment/alpha86-idempotent-memory-replay`. Main remains untouched.
- Version `1.5.0-alpha.74`, versionCode 90.
- Adds compact per-story style presets: balanced, epic fantasy, dark fantasy, horror, friendly/warm, cinematic.
- Story serialization stores `narratorStyleProfile`; old stories and unknown keys fall back to balanced. The selected style is persisted inside the existing encrypted story record.
- The new-story UI offers the preset selector and short descriptions. The active story chat also offers a style selector; it is disabled during generation and persists the new profile to the encrypted story list. The change applies to the next Narrator response. Selected style is included in the Narrator system prompt only when non-balanced; it is stable per story and not repeated in each turn message.
- Preset guidance cannot override NarratorCoreRules v5, player agency, canon or continuity. No Orchestrator work, extra model calls, timers, background jobs, sampling/KV/native/backend/thread/thermal changes.
- Three JVM tests cover legacy/unknown fallback, compact unique preset keys and distinct horror/dark-fantasy guidance.
- Free-form sliders, editing the profile mid-story and narrator fourth-wall/persona controls remain future work; not claimed implemented.
- CI and APK inspection pending; no device validation claimed.


### Alpha75 · Independent Narrator tone and intensity controls

- Branch: `experiment/alpha88-narrator-tone-intensity`, based on Alpha74 branch `experiment/alpha87-narrator-style-profiles`. Draft PR and CI pending; main remains untouched.
- Version `1.5.0-alpha.75`, versionCode 91.
- Adds per-story tone presets: neutral, warm, ironic, cruel, unsettling and melancholic.
- Adds a five-step intensity scale: balanced, relaxed, adventurous, tense and anguished. The slider maps to discrete semantic levels, not sampling parameters.
- Both settings are stored in the existing encrypted story record. Legacy stories default to neutral/balanced; unknown values safely fall back.
- Settings can be chosen at story creation and changed from the active story chat. The intensity value is persisted only when the slider is released, not on every drag update. Changes apply to the next Narrator generation.
- Prompt instructions are short, deterministic and added to the stable Narrator system prompt only when non-default. No extra model call, Orchestrator work, polling, timers, sampling/KV/native/backend/thread/thermal changes.
- Four JVM tests cover legacy fallback, unique compact keys, discrete slider mapping and independent tone/intensity composition.
- Narrator presence and fourth-wall controls remain separate future work. CI/APK validation pending; no device validation claimed.

## Alpha76 · Narrator presence and fourth wall (in progress)

- Branch: experiment/alpha89-narrator-presence-fourth-wall
- Base: Alpha75 branch experiment/alpha88-narrator-tone-intensity, commit defa02021fc16d79adad42bcf28fd30dd651cad4.
- Version: 1.5.0-alpha.76, versionCode 92.
- Per-story narrator presence modes: invisible (legacy/default), occasional, frequent, and character-in-world.
- Persona options: neutral, witty, kind, sarcastic, mysterious.
- Fourth-wall options: never, address player, address reader, or both.
- Optional narrator character name/description, bounded in prompt assembly.
- Creation and active-story settings are persisted in the existing encrypted story record; older records use invisible/neutral/never defaults.
- Invisible mode emits no presence instruction. Presence instructions are added only to the Narrator's stable system prompt. No extra inference, Orchestrator work, timer, polling, sampling/KV/native/backend/thread or thermal policy changes.
- Orchestrator prompt explicitly excludes narrator meta-commentary from world facts, character actions/dialogue, memory and knowledge. This is a semantic guardrail, not a hard parser boundary; typed narrator-aside segments remain a future improvement if evaluation shows leakage.
- New JVM tests cover backward-compatible defaults, zero prompt in invisible mode, fourth-wall boundaries, identity constraints and compactness.
- ADR-016 added. CI/APK/device validation pending.
- Draft PR and main remain untouched.

## Alpha77 · Typed narrative and dialogue segments (in progress)

- Branch: experiment/alpha90-typed-narrative-segments
- Base: Alpha76 branch experiment/alpha89-narrator-presence-fourth-wall, current branch head at implementation start.
- Version: 1.5.0-alpha.77, versionCode 93.
- ChatMessage now stores segmentKind and speakerName alongside the original clean text. Segment kinds: player, narration, character_dialogue, narrator_aside, narrator_character.
- VaultStore reads old records with safe role-based defaults and writes metadata through all three message persistence paths (migration, regular writes, atomic history mutation).
- NarrativeRules parses compact markers locally: [[D:Name]]...[[/D]], optional [[A:PLAYER/READER]]...[[/A]], and [[N:Name]]...[[/N]]. Existing native separator U+001EHYBRID_SEGMENT remains a bubble boundary.
- Fourth-wall and narrator-character segments are gated by the story's presence settings. Unknown or disallowed types fall back to narration; malformed/incomplete output is retained without exposing protocol markers.
- UI shows speaker names and initial-based visual tokens, distinguishes narrator asides, parses streaming output, and preserves labels in copied transcripts.
- Persisted ChatMessage.text remains clean and marker-free. Narrator context adds compact speaker labels; Orchestrator recovery uses a plain-text speaker-aware projection for character dialogue and narrator-character speech; external narrator asides are omitted entirely from canonical input, backstory triggers and character-budget accounting. Raw metadata and protocol tags are never forwarded. Diagnostics and canonical stored text remain presentation-independent.
- No extra model call, Orchestrator inference, timers, polling, native inference/KV/sampling/thread/backend/thermal policy changes. Compact output contract is added to the stable Narrator system prompt.
- JVM parser and Orchestrator projection tests pass. CI run #887 / ID `49919919322` completed success on code head `904801b724effd35a0f1b18c7986473fb3502185`; Android debug APK artifact `17053179871` built successfully.
- APK `/mnt/data/HYBRID-AI-Story-Engine-alpha77.apk`: 30,894,119 bytes, SHA-256 `e1bc267077408c5beacc8f75e2c9c760b11ce8ad2ad3ae4df4c14db5bec0c079`. ZIP integrity, AndroidManifest presence, six DEX files, seven ARM64 native libraries and APK v2 signer certificate identity verified. No `apksigner`/`aapt` binary available for a full external signing or manifest decode audit.
- Device validation pending. Draft PR only; main untouched.
- ADR-017 added. Draft PR only; main untouched.


## Alpha78 · Stable story-scoped speaker identities (in progress)

- Branch: experiment/alpha91-stable-speaker-identities
- Base: Alpha77 typed narrative segments, branch experiment/alpha90-typed-narrative-segments.
- Version: 1.5.0-alpha.78, versionCode 94.
- ChatMessage persists an optional speakerId in the existing encrypted message records. Old records default to an empty ID and are not rewritten solely for migration.
- NarrativeSpeakerIdentity derives deterministic UUIDs from story ID, segment role and normalized speaker key. Same character name is stable across messages and app launches; IDs cannot collide across stories by construction. Narrator-as-character identity is independent of its display name; player/reader asides have distinct identities; ordinary narration has no speaker identity.
- Complete and interrupted dialogue segments carry their identity through persistence. The current initial-avatar UI remains unchanged; speakerId is the stable lookup contract for future Character Studio portraits.
- IDs are local metadata only: never sent to Narrator or Orchestrator. No additional inference, prompt tokens, timers, background jobs, or changes to native inference, KV, sampling, thread counts, backend selection or thermal policy.
- Added seven JVM tests for normalization, repeatability, story scoping, distinct speakers, narrator rename stability, aside target separation and parser integration.
- Known limitation: a character rename or two characters sharing the same normalized name requires a future explicit Character Studio alias/identity registry. This phase deliberately avoids introducing a half-built character database.
- CI/APK validation pending. Draft PR only; main untouched. ADR-018 added.


## Alpha79 · Character catalog foundation (in progress)

- Branch: experiment/alpha92-character-catalog-foundation
- Base: Alpha78 stable story-scoped speaker identities, branch experiment/alpha91-stable-speaker-identities.
- Version: 1.5.0-alpha.79, versionCode 95.
- Story now carries an explicit list of StoryCharacter records: stable ID, canonical name, aliases, description, background and opaque portrait reference.
- Character catalog is serialized through a dedicated backward-compatible JSON codec inside the existing encrypted stories record. Older records with no characters array load as an empty catalog; malformed individual records are skipped without dropping the story.
- Deterministic initial character IDs reuse the previous speaker ID algorithm. Registering an existing character therefore preserves historical dialogue identity. Renaming through upsert retains the former canonical name as an alias; canonical names and aliases are checked for normalized collisions.
- Typed character dialogue resolves canonical names and aliases through the catalog. Unknown speakers continue using the deterministic fallback identity. Narrator-as-character and external narrator asides retain their separate identity rules.
- Catalog records are not automatically inserted into prompts or memory. No Orchestrator call, background job, prompt tokens, image/file access, native inference changes, KV/sampling/thread/backend/thermal changes.
- Added twelve JVM tests for legacy compatibility, JSON round-trip, malformed and duplicate entry handling, identity compatibility, alias-based rename, collision rejection, invalid/blank identities, removal and idempotent upsert.
- GitHub Actions run 49925180545 completed successfully: all twelve JVM tests, Android debug APK build and artifact upload passed.
- APK inspected: 30,916,843 bytes; ZIP integrity valid; manifest present; six DEX files; seven ARM64 native libraries; APK v2 signing block structure and certificate fingerprint match the established update-signing identity. SHA-256: f5c96445549273112874dfc1eddaae273381232005b4beb09eb0400d9cf99765. Full apksigner verification was unavailable.
- Alpha79 is the data foundation only; Character Studio UI is implemented in Alpha80. Draft PR #97 remains unmerged; main untouched. ADR-019 added.


## Alpha80 · Character Studio (in progress)

- Branch: experiment/alpha93-character-studio-ui
- Base: Alpha79 character catalog foundation, branch experiment/alpha92-character-catalog-foundation.
- Version: 1.5.0-alpha.80, versionCode 96.
- Adds a Character Studio entry point in the active story chat. Users can create, edit and delete per-story supporting-character records.
- Editor fields: canonical name, comma-separated aliases, description/personality and background. Catalog upsert preserves stable IDs and previous names as aliases; normalized name/alias collisions are rejected with feedback.
- Changes persist through the existing encrypted story record. Protagonist data remains in its existing separate fields and is not silently merged into the supporting-character catalog.
- Deleting a catalog entry does not rewrite historic messages; their saved text and speaker labels remain intact.
- Portrait and reference-image fields remain reserved metadata. No image generation, file access or download is included.
- Character descriptions/backgrounds are not added to Narrator or Orchestrator prompts. No inference, memory maintenance, timers, background jobs, native inference, KV, sampling, CPU dispatch, thread-count or thermal-policy changes.
- Added CharacterStudio.kt as a separate Compose UI component. Alpha80 GitHub Actions run 49925769121 completed successfully: JVM regression-test step, Android debug APK build and artifact upload all passed. APK inspected: 30,985,435 bytes; ZIP integrity valid; manifest present; six DEX; seven ARM64 libraries; APK v2 signing block and certificate identity match established update-signing identity. SHA-256: 5e522901275e5158cd0a6f5fe573934842ed53476775c32974936aad227fbb8d. Full external apksigner verification unavailable. No device validation yet.
- Draft PR #98 only; main untouched. ADR-020 added.


## Alpha81 · Chat UI and rotation stability

- Branch: `experiment/alpha94-chat-ui-rotation`; draft PR #99 (open, unmerged; main untouched).
- Version `1.5.0-alpha.81` / code 97. The Narrator configuration controls are now grouped in a compact panel, collapsed by default. Only controls collapse; story messages and narrator interventions remain visible.
- `MainActivity` declares orientation/screen-size configuration changes so Compose state and Activity-scoped generation are not destroyed by a normal portrait/landscape rotation. This is a targeted lifecycle fix, not a forced portrait lock.
- Pagination remains a dedicated storage migration, not a cosmetic `LazyColumn` slice. Current `VaultStore` keeps one encrypted JSON history value and read/write operations materialize or rewrite the full list. A proper solution needs page/chunk storage, backward-compatible migration, sequence/recovery integration, and bounded UI state. Do not claim pagination or memory reduction until those layers are implemented and tested.
- NarratorCoreRules v5 already contains anti-repetition and scene-progression rules. Further work should improve compact dynamic scene-state continuity and tests, not simply add more permanent prompt text.

### Confirmed pagination architecture (ADR-022, implementation pending)
- The intended UX is newest 30 messages on opening; at the top edge, a contextual control loads the preceding 30. An explicit "Mostrar todo" option may load the remainder. No permanent toolbar or pagination control should occupy chat space.
- Keep archive storage independent from Compose state: encrypted sequence-addressable chunks, append to the active chunk, and a small manifest. Avoid UI-only slicing of the current all-messages list.
- Legacy migration must be restart-safe: validate/repair sequence IDs, write chunks, verify count and decryptability, publish manifest only after verification, retain legacy data until commit is confirmed.
- Narrator receives bounded recent chat plus selected memory retrieval; Orchestrator recovery and history edits iterate all archive pages off the UI thread. Every original message remains available and unchanged.
- Required acceptance tests include interrupted migration retry, page boundary ordering, append safety, full-history equivalence, delete/undo across chunks, story deletion cleanup and scroll-anchor preservation.

## Alpha82 · Encrypted chat archive and bounded UI pagination (CI validated, device acceptance pending)

- Branch: `experiment/alpha95-encrypted-chat-pagination`; current implementation commit: `3ad590142473513979344114945d4053266f5c69`. Draft PR #101 targets Alpha81 branch `experiment/alpha94-chat-ui-rotation`; `main` remains untouched.
- Archive layout: versioned manifest, ordered encrypted chunks, 30-message pages, sequence watermark and strict chunk/manifest validation. VaultStore migrates the legacy encrypted history on first access, repairs missing/non-monotonic sequence metadata, verifies staged chunks and publishes the manifest last. Corrupt/missing archive data fails closed rather than appearing as an empty conversation.
- Storage uses AES-GCM supplied by VaultStore, fresh encryption per write, immutable chunk staging, read-back verification and manifest-last publication. Failed staging/publication leaves the previous committed manifest/chunks readable. The legacy encrypted compatibility blob remains synchronized during this staged cutover; do not remove it until all legacy readers/writers are retired.
- `PerStoryPersistenceQueue` serializes blocking persistence work per story on IO, preserves FIFO ordering, allows independent stories to proceed concurrently, and closes a story's queue after successful deletion so late writes cannot recreate its archive. The initial player message is committed before Narrator generation; completed/partial turns and delete/undo history mutations use the archive path. Async recovery markers are routed through the same queue.
- UI opens the latest 30 messages. Reaching the top loads the preceding page and prepends it chronologically using stable message keys. Page reads are paused during generation/history mutation. Export, regeneration, deletion/undo and Orchestrator recovery still materialize full history on IO when required. This is a staged UI-memory reduction, not yet streaming/constant-memory processing for every operation.
- CI #978 / run `50005238082` passed JVM tests, Android debug APK build and artifact upload for predecessor commit `46b7288cba12f4a9a171a351c7ab2f9e90bba095`.
- CI #980 / run `50006499006` passed on current commit `3ad590142473513979344114945d4053266f5c69`: JVM regression tests, `:app:assembleDebug`, persistent signing configuration and artifact upload. Artifact `17093812350`, 31,103,223 bytes, SHA-256 `2d1e22b9fa8b50c937c0caf6530a0b4724288baa45755a9e96a8958b6708aa35`. Persistent signing secrets were confirmed configured in CI logs. Downloaded and inspected the APK: 31,103,083 bytes, SHA-256 `225aa9223bd65e907fe344aac3c5635637ad5dc22d8cd27a3391ebe157a392dd`; extracted APK v2 signer certificate SHA-256 `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`, matching the established update-signing identity. APK v2 signing block and ARM64 native libraries were present.
- CI success is not device acceptance. Test on the Samsung S24 Ultra with a conversation exceeding 90 messages: open newest 30; load multiple older pages without duplicates/order errors or scroll jumps; send/continue/regenerate after paging; delete and undo a message from an older page; export the complete conversation; rotate; force-close/reopen; verify history survives. Also assess Narrator response, latency, thermal behavior and repeated-generation stability.
- Known follow-ups after device acceptance: provide a retry affordance for older-page read errors; preserve scroll anchor after deleting an older message; avoid full-history materialization in append/recovery/export where safely possible; retire legacy compatibility only after every reader and writer is migrated.
- ADR-022 remains pending until device acceptance. Do not merge PR #101 or PR #99 without the user's explicit approval. `main` remains untouched.

## Alpha82 · informe de validación en dispositivo y auditoría (2026-12-17)

### Resultado comunicado por el usuario en Samsung S24 Ultra
- **OK:** instalación y apertura; carga inicial de los últimos 30 mensajes; carga automática de mensajes anteriores; botón Continuar; borrar/deshacer; exportación del historial completo.
- **Pendiente:** comprobar el historial completo sin duplicados ni huecos; generación normal del Narrador; persistencia tras cerrar y volver a abrir.
- La carga de páginas anteriores queda validada visualmente, pero no equivale por sí sola a validar la integridad global ni la persistencia.

### Hallazgos de la prueba narrativa
- Historial total: 63 mensajes; el prompt incluyó 8 mensajes previos y la última intervención separada.
- Presupuesto efectivo del historial conversacional del Narrador: 1.400 caracteres; el contexto de diagnóstico ESCENA_RECIENTE se limita a 1.200 caracteres.
- El usuario observó NPC que no responden a preguntas/órdenes directas, reutilización de respuestas, escenas antiguas que reaparecen después de un cambio de ubicación y finales genéricos repetidos.
- Auditoría: 5 frases completas coincidentes, 44 grupos de ocho palabras compartidos con narraciones anteriores y novedad léxica aproximada del 0%.
- Esto demuestra una regresión de calidad/continuidad, pero no identifica todavía una causa única. No modificar KV cache, cuantización, backend, hilos ni parámetros térmicos durante esta investigación.

### Hallazgos del Orquestador
- Modelo Qwen3-1.7B-Q4_K_M; 320 tokens generados; 12,62 tokens/s; 28,849 s; finalización LIMIT.
- El código impone un máximo de 320 tokens al rol ORCHESTRATOR, aunque ModelConfig permita 576. La validación estricta exige un objeto JSON completo con varios campos y listas.
- El estado queda pendiente si el modelo alcanza el límite. Investigar suficiencia del presupuesto de salida y opciones de lote/prompt antes de elevar el límite; mantener la ejecución asíncrona y la protección térmica.

### Auditoría de persistencia
- Se detectó que delete/undo actualizaban el estado visible aunque `commitHistoryMutation` devolviera `persisted=false`, y el aviso afirmaba que había un reintento programado sin que existiera un reintento real.
- Corregido en commit `619cbd80a1c93f91802fcc572ce6b85a1dd6169d`: ambos caminos ahora exigen commit confirmado antes de publicar el nuevo estado en UI; el fallo conserva el estado anterior y se comunica como error.
- El registro `DECISIONS.md` había quedado truncado por una escritura defectuosa que introdujo `[object Object]`. Restaurado desde la rama base y añadido ADR-022 como propuesta pendiente en commit `f82e1804e63649defeced1832bfb3f5aa1bb5424`.

### Estado de rama y CI
- Rama: `experiment/alpha95-encrypted-chat-pagination`; PR #101 sigue en borrador y no apunta a `main`.
- Último commit de código: `619cbd80a1c93f91802fcc572ce6b85a1dd6169d`.
- Último CI exitoso conocido: #980, commit `3ad590142473513979344114945d4053266f5c69`. No hay todavía un run ni status asociado a los commits posteriores `f82e1804` y `619cbd80`; no declarar esas modificaciones probadas.
- `main` no se ha modificado ni fusionado.

### Catálogo explícito de personajes y contexto del Narrador (en validación)
- Auditoría confirmó que `Story.characters` se usaba para resolver IDs de hablantes, pero no se inyectaba directamente en el contexto del Narrador; `identityContinuity` procedía de `NarrativeMemory`, una fuente distinta.
- Añadido `CharacterCatalogContextBuilder`: siempre entrega un reparto compacto y añade descripción/trasfondo solo de personajes nombrados en la acción actual o escena inmediatamente anterior, con presupuesto máximo de 1.800 caracteres.
- El catálogo (nombres y alias) ahora participa en la selección de memoria segmentada para Narrador y Orquestador.
- Los alias mencionados se resuelven al nombre canónico antes de filtrar bloques privados por `owner/knownBy`, manteniendo las reglas de confidencialidad de memoria por personaje.
- Añadidas pruebas para fichas relevantes, alias, límite de contexto y recuperación de memoria de personaje/secreto mediante el catálogo.
- Commits de implementación: `0f45490`, `8bd123d`, `17a2076`, `6c633d4`, `15189e8`, `5d1b783`, `cded5e2`, `07c990b`, `b563099`.
- CI de la última revisión: run #50134629639 en cola; no declarar el cambio validado hasta completar JVM tests y APK.
- Este cambio no modifica KV cache, cuantización, backend, hilos, tamaño de contexto ni perfil térmico.
