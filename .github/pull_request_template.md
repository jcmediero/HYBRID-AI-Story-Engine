## Purpose
<!-- What single problem does this PR solve? -->

## Task contract
- Task / issue:
- Owner role:
- Reviewer role:
- Base branch:
- Base commit SHA:
- Working branch:

## Scope
- [ ] Changes stay within the task's allowed paths.
- [ ] No unrelated refactor or opportunistic cleanup.
- [ ] No direct changes to `main`.
- [ ] No paid service, external agent, secret, or new permission was enabled.
- [ ] Shared schemas / encrypted formats / lifecycle contracts were coordinator-approved.

## Invariants reviewed
- [ ] Existing user data is not silently discarded, reset, truncated or overwritten after a read failure.
- [ ] Failure paths preserve the last known-good state.
- [ ] Concurrency, ordering, cancellation and lifecycle behavior were considered.
- [ ] Protagonist sovereignty and world-event provenance remain intact (when narrative code is touched).
- [ ] Performance, memory and thermal impact were considered (when runtime code is touched).

## Validation evidence
| Check | Result | Exact command / workflow URL | Tested commit SHA |
|---|---|---|---|
| Static review | | | |
| Unit tests | | | |
| Instrumentation | | | |
| CI | | | |
| Physical device | | | |

Use **Not run** where applicable. Do not describe an unrun check as passing. CI success does not imply physical-device acceptance.

## Review and recovery
- Risks / failure modes:
- Migration or compatibility impact:
- Rollback / recovery:
- Known limitations:
- Follow-up tasks:

## Handoff checklist
- [ ] Diff reviewed against the stated base.
- [ ] Every changed file is in scope.
- [ ] Tests and limitations are reported honestly.
- [ ] Logs / artifacts identify the exact tested SHA.
- [ ] No merge, release or APK distribution is implied by opening this PR.
