# Colony work board

This is a manually maintained coordination register, not a live GitHub issue tracker. Verify branch heads, PR states, workflow runs and artifacts before acting on an entry.

## Active work at colony bootstrap

| ID | Lane | Objective | State | Notes / dependency |
|---|---|---|---|---|
| P-01 | Persistence | Complete strict-read and no-destructive-overwrite audit | In progress | Review current fail-closed story/memory and legacy message changes. |
| P-02 | Persistence / QA | Extract persisted-memory decoders for JVM testing and add direct regression coverage | CI | Branch `fix/persistence-decoder-testability`, exact head `1ddd46b9ba120c09cf39b7ab18cfafe870d20be0`. Draft PR #145 against #144. Push run `51652760284` and PR run `51653094710` both passed JVM regression tests, ARM64 debug APK build and artifact upload. No physical-device validation; not Done. |
| P-03 | Persistence | Audit diagnostic-report read/write failure semantics | In progress | Branch `fix/diagnostic-report-fail-closed`, draft PR #146 against #144, head `2a1dd50e8ed7c4c4d2ccbe61eabd361676de8816`. Added missing/readable/unreadable states, preservation guard, isolated UI handling, combined warnings and JVM policy tests. Previous head failed compilation because the public read API exposed an internal type; current head fixes visibility. Push run `51699818214` queued; no validation result yet. |
| P-04 | Persistence | Verify story deletion, tombstones and stale-write ordering | In progress | Include concurrent story-list update and force-stop/relaunch scenarios. |
| R-01 | Runtime | Verify cancellation during native prefill and token generation | Planned | Device validation required; inspect lifecycle and reset/cancel race. |
| N-01 | Narrative | Continue world-event provenance and parser regression coverage | Planned | NPC speech alone must not confirm physical movement. |
| Q-01 | QA | Build a persistence failure-injection matrix | Planned | Separate JVM, Android instrumentation and physical-device coverage. |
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


### P-03 implementation (2026-12-24)
- **Status:** implementation committed; CI pending; no device validation.
- Branch `fix/diagnostic-report-fail-closed`, based on #144 head `48f59afb325fa324b957199ff4fba0bf7ada851f`; draft PR [#146](https://github.com/jcmediero/HYBRID-AI-Story-Engine/pull/146), exact head `2a1dd50e8ed7c4c4d2ccbe61eabd361676de8816`.
- Added `DiagnosticReportRead` states (`Missing`, `Available`, `Unreadable`) and pure `DiagnosticReportCodec` with JVM tests for absent, readable, decryption-failure and blank-readable cases.
- `VaultStore` now refuses to replace or remove an unreadable report. Diagnostic read/write operations are serialized by the existing per-process memory lock.
- Story opening treats report corruption as an auxiliary warning, not a reason to reject the chat. Copying an unreadable report shows a clear message. The end-of-turn report write is best-effort and does not change the already-saved chat outcome.
- The previous exact head failed Kotlin compilation because `VaultStore.readDiagnosticReport` publicly exposed the internal `DiagnosticReportRead` type. Fixed by marking the method `internal`. Current push run `51699818214` is queued; wait for its JVM tests before acceptance. No PR run or device test is confirmed.
- **Evidence limitation:** JVM tests cover the pure read-state policy, not Android SharedPreferences fault injection or a real corrupted AndroidKeyStore blob. Those remain to be tested.
