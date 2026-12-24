# Agent task packet

> Copy this file into an issue or task brief. A task is not assigned until the coordinator confirms its owner, branch and base.

## Identity
- **Task ID:**
- **Title:**
- **Priority:** P0 / P1 / P2 / P3
- **Lane:** Persistence / Runtime / Narrative / Android UX / QA / Audit / Docs
- **Owner role:**
- **Independent reviewer role:**

## Objective
One outcome, stated in a sentence:

## Context and evidence
- **Relevant files / symbols:**
- **Related issues / PRs:**
- **Confirmed facts:**
- **Unknowns to investigate:**

Do not treat an earlier conversation summary, stale CI run or unverified assumption as current evidence.

## Scope contract
- **Allowed paths:**
- **Forbidden paths:**
- **Allowed operations:** read / tests / documentation / implementation (specify)
- **Explicitly forbidden:** main edits, merges, releases, secrets, paid services, unrelated refactors.

## Git contract
- **Base branch:**
- **Base commit SHA:**
- **Working branch:** `agent/<role>/<short-task>` or `fix/<area>/<short-task>`
- **Expected output:** findings / tests / documentation / code / draft PR

If the base SHA changes, stop and ask the coordinator whether to rebase or restart. Never silently change the task's base.

## Acceptance criteria
- [ ] Observable criterion 1
- [ ] Observable criterion 2
- [ ] Failure and recovery behavior specified
- [ ] Compatibility / migration impact assessed
- [ ] No unrelated files changed

## Validation plan
| Layer | Required check | Result / evidence |
|---|---|---|
| Static review | Callers, invariants, error paths, concurrency | |
| Unit tests | Exact test names and command | |
| Android tests | Instrumentation / emulator coverage | |
| CI | Workflow run URL and exact tested SHA | |
| Device | Device, build SHA, steps and observed result | |

Mark unavailable checks **Not run**, never passed. CI is necessary evidence, not proof of device behavior.

## Risk and rollback
- **Data-loss / corruption risk:**
- **Concurrency / lifecycle risk:**
- **Performance / thermal risk:**
- **Security / privacy risk:**
- **Rollback or recovery plan:**

## Handoff
- **Changed files:**
- **Commits / PR:**
- **Tests run and results:**
- **Tests not run and why:**
- **Known limitations:**
- **Potential regressions:**
- **Reviewer questions:**

## Coordinator disposition
- [ ] Accepted
- [ ] Changes requested
- [ ] Blocked
- **Reason / evidence:**
