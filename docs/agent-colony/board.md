# Colony work board

This is a manually maintained coordination register, not a live GitHub issue tracker. Verify branch heads, PR states, workflow runs and artifacts before acting on an entry.

## Active work at colony bootstrap

| ID | Lane | Objective | State | Notes / dependency |
|---|---|---|---|---|
| P-01 | Persistence | Complete strict-read and no-destructive-overwrite audit | In progress | #150 exact-head CI green; follow-up #151 adds strict nested story-character decoding after audit found malformed roster entries were silently discarded by the tolerant decoder. #151 latest exact head `88c67a6d5f4a4801fa1b5a9aa74ca7cec437e245` adds strict validation for optional character strings and duplicate aliases after normalization. Push run `51773514419` and PR run `51773522462` both reached APK build after JVM tests passed; APK build was still in progress at last poll. Android fault injection and S24 Ultra validation remain open. |
| P-02 | Persistence / QA | Extract persisted-memory decoders for JVM testing and add direct regression coverage | CI | Branch `fix/persistence-decoder-testability`, exact head `1ddd46b9ba120c09cf39b7ab18cfafe870d20be0`. Draft PR #145 against #144. Push run `51652760284` and PR run `51653094710` both passed JVM regression tests, ARM64 debug APK build and artifact upload. No physical-device validation; not Done. |
| P-03 | Persistence | Audit diagnostic-report read/write failure semantics | CI | Branch `fix/diagnostic-report-fail-closed`, draft PR #146 against #144, exact head `2a1dd50e8ed7c4c4d2ccbe61eabd361676de8816`. Push run `51699818214` and PR run `51699825620` both passed JVM regression tests, ARM64 debug APK build and artifact upload. Artifact ZIP 31,498,443 bytes, SHA-256 `dbb2f1208ec5ec48a4f93f28e8f86a0d5782a03bb441a6c7c6d02045d2f2d6e1`. No device validation; not Done. |
| P-04 | Persistence | Verify story deletion, tombstones and stale-write ordering | Review | #147 queue terminal-barrier test passed push #51702539367 and PR #51702550381 for `ed783b7d`. #149 exact head `3d903fc294bca1cd66acb14ba86924d95d9e3c6e` passed push #51765505066 and PR #51765510477, including JVM tests, ARM64 APK build and artifact upload. Audit confirms tombstone checks on per-story writes/migrations under `memoryUpdateLock`; however #149's new JVM test tests only the pure ID-membership predicate, not VaultStore/SharedPreferences integration. Crash/power-loss and Android fault injection remain open. #148 superseded/closed, not merged. |
| R-01 | Runtime | Verify cancellation during native prefill and token generation | Planned | Device validation required; inspect lifecycle and reset/cancel race. |
| N-01 | Narrative | Continue world-event provenance and parser regression coverage | Review | Reviewed WorldEventRecord.bindTo and tests on #150: unique literal evidence required for physical confirmation; NPC dialogue, narrator-character/aside and player movement orders alone do not confirm physical arrival. Existing tests cover these trust boundaries and category validation. Broader parser/persisted-memory malformed-event behavior remains a separate coverage task. |
| Q-01 | QA | Build a persistence failure-injection matrix | In progress | Added [persistence-runtime-acceptance-matrix.md](persistence-runtime-acceptance-matrix.md): ten failure classes, evidence levels and release gate. Implementation of injection tests and Android/device runs remains open. |
| A-01 | Audit | Independent review of persistence branch chain and data-loss risks | Planned | Report confirmed vs potential findings; do not edit production code. |

## Rules for updating
- Add an owner role, reviewer role, branch, base SHA, acceptance criteria and due/priority when a task is actually assigned.
- Change state only with evidence: Planned, In progress, Blocked, Review, CI, Device validation, Done.
- A task is not Done merely because a PR exists or CI compiles.
- Record exact commit and workflow run in the task notes.
- Remove stale assumptions when a branch changes; never copy old CI success onto a new commit.

## Current guardrails
- `main` remains untouched by colony setup.
- No paid API or external agent service is enabled.
- No APK from a stale or different commit is a candidate for user testing.
- Device acceptance remains separate from GitHub Actions success.


## Active execution evidence

- **P-02 implementation branch:** `fix/persistence-decoder-testability`
- **Base:** `fix/fail-closed-legacy-message-writes-v2` at `48f59afb325fa324b957199ff4fba0bf7ada851f`
- **Current tested commit:** `1ddd46b9ba120c09cf39b7ab18cfafe870d20be0`
- **Scope:** pure decoder extraction plus direct JVM tests; no UI, encryption format, or production behavior changes intended.
- **CI:** push run `51652760284`; do not mark complete until the exact SHA passes.

- **Review PR:** [#145](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/145) (draft; based on #144; no merge).
- **Latest CI check:** 2026-12-24 19:34 UTC; push run `51652760284` and PR run `51653094710` both completed successfully for the exact head. Both passed JVM regression tests, built the ARM64 debug APK and uploaded an artifact. Artifact from push run: 31,480,959 bytes; SHA-256 `3fee9a824ed66ef6dde8aec661dd5de769b708af6d47bbc10301b75428ebe6a0`. No S24 Ultra test.


### P-03 implementation (2026-12-25)
- **Status:** exact-head CI passed; no physical-device validation.
- Branch `fix/diagnostic-report-fail-closed`, based on #144 head `48f59afb325fa324b957199ff4fba0bf7ada851f`; draft PR [#146](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/146), exact head `2a1dd50e8ed7c4c4d2ccbe61eabd361676de8816`.
- Added `DiagnosticReportRead` states (`Missing`, `Available`, `Unreadable`) and pure `DiagnosticReportCodec` with JVM tests for absent, readable, decryption-failure and blank-readable cases.
- `VaultStore` refuses to replace or remove an unreadable report. Diagnostic read/write operations are serialized by the existing per-process memory lock.
- Story opening treats report corruption as an auxiliary warning, not a reason to reject the chat. Copying an unreadable report shows a clear message. The end-of-turn report write is best-effort and does not change the already-saved chat outcome.
- The previous exact head failed Kotlin compilation because `VaultStore.readDiagnosticReport` publicly exposed the internal `DiagnosticReportRead` type. Fixed by marking the method `internal`.
- **CI:** push run `51699818214` and PR run `51699825620` both completed successfully for the exact head. JVM regression tests, ARM64 debug APK build and artifact upload passed. Artifact ZIP: 31,498,443 bytes; SHA-256 `dbb2f1208ec5ec48a4f93f28e8f86a0d5782a03bb441a6c7c6d02045d2f2d6e1`.
- **Evidence limitation:** JVM tests cover the pure read-state policy, not Android SharedPreferences fault injection or a real corrupted AndroidKeyStore blob. No S24 Ultra test.

### P-04 deletion audit (2026-12-25)
- **Status:** implementation audit positive; added race regression test awaiting CI.
- `MainActivity.persist` routes message archive writes through `PerStoryPersistenceQueue.execute(storyId)`.
- Story deletion routes through `executeAndClose(storyId)`: it waits behind earlier per-story writes, runs the delete, then closes that story's queue against later writes. If deletion throws, the queue remains writable.
- `VaultStore.deleteStory` runs under `memoryUpdateLock` and commits the deleted-story tombstone, updated encrypted story list, invalidated memory generation, and removal of legacy history, manifest, chunks, memory, activity and diagnostic keys in one `SharedPreferences.commit()`.
- Stale story-list snapshots are filtered against persisted tombstones by `persistStories` and `readStoriesStrict`.
- Added draft PR [#147](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/147), branch `test/story-deletion-terminal-barrier`, exact head `ed783b7d2560f4de7f98fa72df546f6b88d8d4ba`. New deterministic test covers active write -> queued write -> terminal delete -> rejected late write.
- Push workflow `51702539367` queued at last check; no passing result yet.
- **Evidence limitation:** queue test covers in-process ordering only. Android SharedPreferences crash/power-loss recovery and force-stop/relaunch behavior remain untested. No production code change was made because the audit found the existing queue/transaction protections coherent.


### P-04 terminal queue test (2026-12-25)
- Draft PR [#147](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/147), exact head `ed783b7d2560f4de7f98fa72df546f6b88d8d4ba`.
- Push workflow `51702539367` and PR workflow `51702550381` both passed JVM tests, ARM64 debug APK build and artifact upload.
- Push artifact: 31,480,155 bytes; SHA-256 `5aa2cbc72dec5c7541416ff0bba239f0dcf85750c18b09136c7716877f0e5d86`.
- PR artifact: 31,480,155 bytes; SHA-256 `ef32ad7163a44e9ecd145d1666c9c261d5119b9ce19077ac9b66cf365b1add45`.
- No physical-device crash/recovery test.

### P-04 storage-layer tombstone hardening (2026-12-25)
- Draft PR [#148](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/148), branch `fix/persistence-reject-writes-after-delete`, base #144, current head `6a3a3b5588e7f94431a74a09b3539b62840390c7`.
- Audit finding: message writes were closed by the per-story queue, but direct VaultStore paths for memory, activity, diagnostics, opening state and read-triggered legacy archive migration were not all protected by that queue.
- Added a tombstone guard evaluated under `memoryUpdateLock` to reject writes/migrations for deleted story IDs; stale memory-update tickets now return `STALE`/false or fail before creating a new ticket.
- Added JVM tests for the tombstone policy. No schema or encryption-format change.
- Push workflow `51703858698` in progress; PR workflow `51703880423` queued at last check. No device validation.
- **Evidence limitation:** tests exercise the pure tombstone policy; no Android SharedPreferences fault injection or real process-death test yet.


### P-04 storage-layer tombstone hardening, stacked on P-03 (2026-12-25)
- Current draft PR [#149](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/149), branch `fix/persistence-reject-writes-after-delete-v2`, based on PR #146 branch `fix/diagnostic-report-fail-closed`, base SHA `2a1dd50e8ed7c4c4d2ccbe61eabd361676de8816`, head `01dd4f0dd38686c91dc7c7bb034df81003298079`.
- This stacked branch preserves P-03's unreadable diagnostic-report protection while adding storage-level tombstone checks.
- Guarded new and existing memory-update tickets, direct memory document writes, opening suppression, activity/diagnostic writes, archive writes, history mutations and read-triggered legacy archive migration.
- Tombstone checks run under the same VaultStore lock as deletion, ordering the check and write against the durable delete commit.
- Added pure JVM tests for the tombstone decision. No schema or encryption-format change.
- Prior push workflow `51703985326` and PR workflow `51704003874` failed at JVM/compile stage on unresolved `ensureStoryNotDeletedLocked`; fixed in commit `3d903fc294bca1cd66acb14ba86924d95d9e3c6e`. Exact-head workflows `51765505066` (push) and `51765510477` (pull_request): JVM regression tests passed; ARM64 APK build currently in progress. No physical-device deletion/relaunch or crash/power-loss validation.
- Earlier sibling PR #148 was closed as superseded by #149; it was not merged.


### P-04 audit refinement (2026-12-25)
- Reviewed the full `VaultStore.kt` mutation surface on #149 head `3d903fc294bca1cd66acb14ba86924d95d9e3c6e`.
- Confirmed tombstone checks before: memory update ticket creation/commit, personality update writes, opening suppression, legacy and archive history writes, history mutation commits, activity append, diagnostic report writes, and direct story/segmented/narrative/personality memory writes. Read-triggered legacy archive migration is also guarded. Stale story-list snapshots are filtered by tombstones.
- Queue ordering in #147 remains a separate in-process barrier; storage guard is the second line of defense for callers that bypass the queue.
- **Coverage gap:** #149's test only tests `StoryDeletionWriteGuard.isDeleted()` as a pure predicate. It does not prove that every VaultStore entry point invokes the guard under the lock, nor does it inject SharedPreferences commit failures. Keep P-04 in Review, not Done, until integration/failure-injection coverage or an explicitly accepted device-only validation plan exists.
- Exact #149 head CI: push `51765505066` and PR `51765510477`, both successful. Push APK artifact 31,499,895 bytes, SHA-256 `7878847dc563443119ac6b2257290a7070c7927c00bdb413f44904432c68627b`; PR APK artifact same size, SHA-256 `4205e6831c269c95798af24e1a87924e63fc7dc34556d5188132a12d21a431c2`.

### R-01 CI verification (2026-12-25)
- Draft PR [#133](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/133), exact head `16a07e70b456c93690fbb9355ed8f37c544e8f07`; pull-request workflow `51366810412` completed successfully, including JVM regression tests, ARM64 APK build and artifact upload.
- Code review confirms lifecycle `Job` cancellation is passed as `shouldContinue`, followed by `EngineRuntime.cancelActiveGeneration()` to signal synchronous native inference without unloading process-scoped models.
- Device validation during native prefill and decode remains mandatory. The branch is based on `experiment/foundation-world-state-v2`; reconcile its ancestry with the current persistence stack before integration. No merge.


### P-01 durable memory-marker commit finding (2026-12-25)
- Code review found three paths that downgraded a failed synchronous `SharedPreferences.commit()` to asynchronous `apply()` while returning as if the operation could proceed: `beginMemoryUpdate`, `invalidateMemoryUpdateForHistoryMutation`, and the legacy `writeMessagesLocked(..., invalidateMemoryUpdate = true)` path.
- `beginMemoryUpdate` is especially important: its contract says the generation/pending ticket is persisted before background Orchestrator analysis begins. Returning a ticket after `commit()` returned false weakens that guarantee.
- Draft PR [#150](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/150), branch `fix/fail-closed-memory-ticket-commit`, stacked on #149, changes these paths to throw on failed durable commit rather than silently falling back to `apply()`. Existing explicit `PENDING_RETRY` results for later memory-document commits are retained.
- Added `DurablePreferencesCommit` plus JVM tests for one-shot success/failure semantics. Exact head `dbceaebde34779ce97137ddaf48cc6e35bc6bb99`; push workflow `51768778486` is currently in progress. Pull-request workflow not yet returned at last check.
- No Android SharedPreferences fault injection or S24 Ultra test. This is a confirmed contract mismatch in code, not evidence that a specific user's data was lost.


### P-01 durable memory-marker commit (2026-12-25, exact-head verification)
- Draft PR #150, branch fix/fail-closed-memory-ticket-commit, exact head dbceaebde34779ce97137ddaf48cc6e35bc6bb99, based on #149 head 3d903fc294bca1cd66acb14ba86924d95d9e3c6e.
- Both exact-head workflows completed successfully: push run 51768778486 and pull-request run 51768792943. Each passed JVM regression tests, ARM64 debug APK build and artifact upload.
- Push artifact: 31,501,707 bytes; SHA-256 adf737741cdfcaf4adb1a5fc090a1ed222e9d6d171ea144225a2c9db05fbe93c. PR artifact: same size; SHA-256 cbc5bd977ed19359bd580a0d7e4f8850c5bf6654cf9f68d0a782189df5e44a14.
- Caller review: the normal turn path obtains the ticket before persisting the completed assistant response and catches the resulting exception in the outer generation handler; recovery and scheduled-review paths also catch and surface failures. The normal path therefore fails visibly and does not start Orchestrator analysis without a durable marker. Review the UX trade-off: if marker commit fails after Narrator generation, the generated answer is not added to history.
- Remaining apply() uses in story-list writes, opening suppression, standalone memory documents and diagnostic reports are currently best-effort writes; they must not be silently treated as confirmed durable operations. commitMemoryUpdate and personality proposals preserve explicit PENDING_RETRY outcomes. Durable history writes still throw on failed commit (their legacy fallback does not report success).
- Evidence limitation: JVM tests exercise the pure commit guard, not Android SharedPreferences failure injection. No S24 Ultra validation.

### N-01 world-event provenance review (2026-12-25)
- Reviewed WorldEventRecord.bindTo and WorldEventRecordTest on the #150 source branch.
- Review positive for the key invariant: physical confirmation requires unique literal evidence; NPC dialogue, narrator-character/aside and a player movement order alone do not establish physical arrival.
- Existing tests cover absent/duplicated evidence, NPC/narrator source trust, player movement order, trust levels and category validation.
- Keep in Review: this is a code/test review, not runtime narrative validation. Persisted malformed-event handling should continue to be tested at the decoder boundary.


### P-01 strict nested story-character decoding (2026-12-25)
- Follow-up draft PR #151: https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/151
- Branch fix/persistence-strict-story-character-read, based on #150 exact head dbceaebde34779ce97137ddaf48cc6e35bc6bb99; current head 017a89091cd5a763593905191a6a4808af4d62f1.
- Audit finding: VaultStore.readStoriesStrict called a tolerant nested decoder that skipped malformed character entries, blank IDs/names, duplicate IDs and conflicting names/aliases. This could make a damaged roster appear valid and allow a later save to overwrite the incomplete view.
- Added decodeStrict for persisted records while retaining the tolerant helper for compatibility. Missing/null characters remains a valid legacy empty roster; a present malformed array or entry now fails closed. Added JVM tests for valid legacy, non-object entries, duplicate IDs, malformed aliases and name collisions.
- Initial head `017a89091cd5a763593905191a6a4808af4d62f1` superseded by `88c67a6d5f4a4801fa1b5a9aa74ca7cec437e245` after review found silent duplicate-alias normalization and permissive optional-field coercion. Latest push workflow `51773514419` and PR workflow `51773522462`: JVM regression tests passed; both were building the ARM64 APK at last poll. Do not mark CI green until both exact-head runs finish.
- No Android SharedPreferences fault injection or S24 Ultra validation.


### Colony provider roster update (2026-12-25)
- Added `provider-integration.md` and `providers.example.yaml` on `docs/hybrid-agent-colony-foundation`.
- Historical roster note from initial setup; superseded by the 2026-12-25 update below. At that point, only the coordinator session was available and all external providers were disabled.
- Development-time colony remains separate from Android Narrator/Orchestrator runtime.


### Free-only colony policy (2026-12-25)
- Owner confirmed: “Solo gratuitos”. Standing hard spend ceiling is USD 0.
- D-008 in `decisions.md` records that only genuinely free services or local open-weight models may be used. Exclude paid APIs, paid tiers, usage billing, trials that can convert, billing-required free tiers and billable infrastructure.
- Claude remains disconnected unless a genuinely free, no-billing-risk path is verified. Gemini API remains disabled; the separately documented free mobile app manual-review workflow is available through the owner. Free web/app access must not be confused with free API access. Qwen local remains planned until a development workstation runtime is available.


### P-01 strict story-record audit follow-up (2026-12-25)
- Additional review of `VaultStore.readStoriesStrict()` found story-level optional scalar fields (`premise`, character description/background, storyline and narrator profile fields) still use `optString`, which can coerce malformed JSON values rather than rejecting them. This is a separate follow-up from the nested character catalog hardening; do not silently broaden #151 while its exact-head CI is running.
- Proposed next task: extract/test a strict story-record decoder that preserves documented legacy defaults for missing/null fields but rejects present values of the wrong JSON type. Include missing-ID migration behavior and avoid changing the encrypted storage format.
- Evidence: direct inspection of `VaultStore.kt` on branch `fix/persistence-strict-story-character-read`, exact source head `88c67a6d5f4a4801fa1b5a9aa74ca7cec437e245`. This is a confirmed permissive-decoding behavior; impact on any existing user's data is unknown.


### Gemini manual reviewer available (2026-12-25)
- Owner confirmed access to the free Gemini mobile app.
- D-009 adds a user-mediated manual review workflow: coordinator prepares a narrow review packet, owner pastes approved non-sensitive excerpts into Gemini, then returns its findings for code-level verification.
- This is not an API integration, repository connection, background worker or autonomous parallel agent. `providers.example.yaml` keeps automated Gemini disabled.
- Do not send secrets, signing material, private story data, personal data, model files or unredacted crash dumps. Free app availability is confirmed by owner; API availability is not assumed.


### Provider roster correction (2026-12-25)
- GPT-6 is the coordinator available in this ChatGPT session.
- Gemini free mobile app is available as a user-mediated manual reviewer only. The owner copies approved, non-sensitive excerpts into the app and returns the findings. It has no repository access, API connection, automation or background execution.
- Claude is **not incorporated**: it remains a planned reviewer, disabled and disconnected. Investigate only if a genuinely free path with no billing exposure can be verified.
- Workstation-local Qwen remains planned and is distinct from the Android app's Orchestrator.
- The provider registry keeps `external_calls_enabled: false`, Gemini API disabled and `hard_budget_usd: 0`.


### Persistence strict scalar decoder (2026-12-25)
- **P-05 / PR #152:** strict decoding of persisted story scalar fields. Branch `fix/persistence-strict-story-scalar-fields`, stacked on PR #151.
- Replaces `optString()` coercion in the strict story-index read path with explicit JSON string-type validation. Missing/null optional fields preserve legacy defaults; missing/blank IDs retain migration behavior.
- Adds direct JVM tests for legacy defaults, nulls, valid values, ID migration, malformed title/optional scalar/id, wrong characters container and non-object records.
- Exact HEAD: `76d288860d4da861a9902c9a5c326e4d7740c36c`. Push and PR CI runs `51774357727` and `51774379586` are running; do not mark complete until both pass.
- No SharedPreferences fault injection or S24 Ultra validation.


### Claude free manual reviewer (2026-12-25)
- Official Anthropic pricing currently lists a Free tier at $0 with web/mobile chat; Spain is listed as a supported region. Sources: https://claude.com/es/pricing and https://www.anthropic.com/legal/supported-regions
- Claude is now documented as an eligible user-mediated manual reviewer, not as a connected agent. Owner must confirm free account access before use.
- No Claude API, paid subscription, trial, billing setup, repository connection or automation. D-010 records the guardrails.
