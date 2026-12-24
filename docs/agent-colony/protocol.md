# Colony coordination protocol

## 1. Task packet
Every assigned task starts with a written packet:

- **ID / title**
- **Goal:** one observable outcome.
- **Evidence:** file paths, symbols, logs, failing test or user report.
- **Owner role / reviewer role**
- **Base branch and exact base SHA**
- **Allowed files** and explicit out-of-scope files.
- **Dependencies** and interface contracts.
- **Acceptance criteria**
- **Required tests**, including failure paths.
- **Risk class:** low / medium / high.
- **Data or migration impact:** none / read-only / write-path / format migration.

No task may begin production edits if its base or write scope is ambiguous.

## 2. Lifecycle
1. **Triage:** coordinator classifies evidence and severity.
2. **Inspect:** owner reads callers, tests, and relevant history before proposing edits.
3. **Plan:** owner states the smallest safe change and test strategy.
4. **Implement:** owner works only on its branch and file scope.
5. **Self-check:** inspect complete diff, run targeted tests, report failures.
6. **Independent review:** reviewer challenges invariants and edge cases.
7. **CI:** run workflow on exact commit; record run IDs and artifact metadata.
8. **Integration review:** coordinator checks dependencies, conflicts, and compatibility.
9. **Owner decision:** only the project owner authorizes merge/release/device rollout.

## 3. Parallel execution
Safe to parallelize:
- independent code reading and audits;
- test design in isolated test files;
- performance analysis while persistence code is reviewed;
- documentation and test-matrix preparation.

Requires coordination first:
- edits to the same file;
- shared data model or encrypted schema changes;
- central MainActivity state/lifecycle changes;
- native model lifecycle and cancellation contracts;
- prompt/parser contracts shared by narrator and orchestrator.

When two tasks discover a shared dependency, stop overlapping edits, publish the interface proposal, and let the coordinator sequence the work.

## 4. Branch and commit rules
- One task per branch where practical.
- Branch from the explicitly recorded base, not an assumed latest branch.
- Use small commits with one concern each.
- Do not rewrite another worker's branch.
- Do not force-push.
- If a base advances, update/rebase only with coordinator approval and rerun tests on the new exact head.
- Do not create a stack of dependent PRs unless dependency order is unavoidable.

## 5. Handoff template
```text
TASK:
ROLE:
BRANCH:
BASE SHA:
HEAD SHA:
SUMMARY:
EVIDENCE:
FILES CHANGED:
INTERFACES / FORMAT CHANGES:
TESTS RUN (exact command/run and result):
TESTS NOT RUN:
RISKS / MIGRATION:
ROLLBACK:
FOLLOW-UP:
REVIEWER FINDINGS:
```

## 6. Evidence labels
Use these labels in all reports:
- **Confirmed:** reproduced or directly demonstrated by code/test/tool result.
- **Likely:** supported by evidence but not reproduced end-to-end.
- **Potential:** plausible failure mode needing investigation.
- **Unknown:** insufficient evidence.

A successful build proves compilation and the tests actually executed. It does not prove runtime correctness, data durability on device, thermal behavior, or story quality.

## 7. Escalation
Stop and ask the coordinator before proceeding if a task may:
- overwrite, delete, migrate, or truncate user data;
- change encryption, key management or archive commit semantics;
- alter protagonist sovereignty or world-event confirmation;
- change native cancellation, unload or inference concurrency;
- require a paid provider, new secret, external data transfer or production release.
