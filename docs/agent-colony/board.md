# Colony work board

This is a manually maintained coordination register, not a live GitHub issue tracker. Verify branch heads, PR states, workflow runs and artifacts before acting on an entry.

## Active work at colony bootstrap

| ID | Lane | Objective | State | Notes / dependency |
|---|---|---|---|---|
| P-01 | Persistence | Complete strict-read and no-destructive-overwrite audit | In progress | Review current fail-closed story/memory and legacy message changes. |
| P-02 | Persistence / QA | Extract persisted-memory decoders for JVM testing and add direct regression coverage | In progress | Branch `fix/persistence-decoder-testability`, based on #144 head `48f59afb325f`. Tests cover legacy forms, malformed nested records, retention limits and no silent truncation. Draft PR #145 opened against #144. Push run `51652760284` and PR run `51653094710` are both in progress; no test result is confirmed yet. |
| P-03 | Persistence | Audit diagnostic-report read/write failure semantics | Planned | Must not block chat; must not silently overwrite unreadable diagnostics. |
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
- **Latest CI check:** 2026-12-24 19:29 UTC; both exact-head workflows queued/in progress, neither passed or failed at that check.


### P-03 reconnaissance (2026-12-24)
- **Status:** investigation only; no production change started.
- `VaultStore.readDiagnosticReport` returns an empty string when decryption fails, conflating missing and unreadable data.
- `VaultStore.writeDiagnosticReport` replaces/removes the stored value via asynchronous `apply()` without first distinguishing an absent report from an unreadable existing blob. A later write can therefore mask an unreadable prior report.
- Call sites found in `MainActivity`: story-open path, `copyHomeReport`, and the end-of-generation diagnostic write. The generation write is on the response path, so blindly changing the read API to throw could interfere with saving a successful chat turn.
- **Required design before implementation:** represent missing / readable / unreadable distinctly; preserve unreadable bytes on attempted replacement; make diagnostic persistence best-effort and isolated from chat/message persistence; show a useful error when copying an unreadable report; add failure-injection tests. Do not make story opening or successful chat persistence depend on diagnostic readability.
- **Evidence status:** call-site inspection confirmed; runtime behavior under injected corruption not yet tested.
