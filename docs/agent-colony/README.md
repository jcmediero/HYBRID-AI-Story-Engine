# HYBRID AI Story Engine: hybrid agent colony

## Purpose
Create a zero-cost, auditable way to parallelize engineering work without multiplying regressions. The colony is a coordination architecture and a set of role contracts. It does **not** imply that independent autonomous model instances are currently connected or running.

## Operating mode
Start with the tools and GitHub workflow already available. The coordinator can dispatch bounded investigations, run independent repository operations, and review outputs. Separate AI workers may be added later only when a real execution provider is connected and its cost, permissions, and data handling are approved by the owner.

No paid model/API, cloud runner, hosted database, or external agent service is enabled by this documentation.

## Roles
| Role | Primary responsibility | Default write scope |
|---|---|---|
| Coordinator / architect | Priorities, interfaces, dependency graph, integration and release decisions | Coordination docs; cross-cutting changes only by explicit assignment |
| Persistence engineer | Vault, encryption, message archive, manifests, queues, story deletion and recovery | Persistence/data layer and its tests |
| Narrative systems engineer | Narrator, orchestrator, world state, character memory, prompt assembly and parsing | Narrative/domain layer and its tests |
| Runtime/performance engineer | JNI, llama.cpp integration, GGUF loading, inference scheduling, thermal and memory behavior | Native/runtime/model-engine layer and benchmarks |
| Android UX engineer | Compose UI, lifecycle, navigation, diagnostics and accessibility | UI/presentation layer |
| QA and reliability engineer | Reproduction, regression tests, failure injection, test matrix and CI evidence | Tests and test documentation; production code only by explicit assignment |
| Independent auditor | Adversarial review of assumptions, diffs, data-loss risks and concurrency | Review reports and tests only; no unrequested production edits |

One model or person may temporarily fill several roles. A role is a responsibility, not proof that a separate AI instance exists.

## Work lanes and dependency policy
1. **Protect data first:** persistence, encryption, archive integrity, deletion and recovery.
2. **Protect runtime second:** cancellation, serialization, lifecycle, thermal limits and resource cleanup.
3. **Protect narrative third:** source provenance, world-state consistency, character autonomy and prompt behavior.
4. **Improve UX and diagnostics:** only after the underlying state transitions are reliable.
5. **Validate continuously:** independent tests and adversarial review run alongside implementation.

Parallelize investigations and isolated tests freely. Parallel production edits only when file ownership is disjoint and interfaces are agreed. Changes to a shared schema, encrypted format, central runtime lifecycle, or central activity state require a coordinator-approved design before parallel implementation.

## Git model
- `main` is protected by process: no direct edits, no direct commits, no merges without owner approval.
- Each task uses `agent/<role>/<short-task>` or `fix/<area>/<short-task>`.
- Colony setup and process changes use `docs/<topic>`.
- Branches must state their base branch/SHA in the handoff.
- Prefer small draft PRs. Do not stack branches unless a dependency requires it; document the dependency and keep the base current.
- Never merge just because CI is green. Review correctness, compatibility, security, and device-only acceptance separately.

## Task intake and review templates
- `.github/ISSUE_TEMPLATE/agent-task.yml`: structured intake for bounded, auditable work.
- `docs/agent-colony/task-template.md`: full task packet, including scope, evidence, validation and handoff.
- `.github/pull_request_template.md`: PR review contract and exact-SHA validation record.

These templates improve consistency; they do not assign work to autonomous agents or execute tasks by themselves.

## Provider roster and activation

The development-time roster is GPT-6 as the current-session coordinator, Gemini as a user-mediated manual reviewer through the owner's free mobile app, Claude as an eligible free-tier manual reviewer subject to the owner creating/signing into a free account and confirming access, and Qwen GGUF on a development workstation for offline auxiliary analysis. Neither Gemini nor Claude is connected to the repository: the owner manually supplies only approved excerpts and returns each review. No API or automated integration is enabled. Workstation Qwen remains planned. See `provider-integration.md` and the disabled `providers.example.yaml` registry. Only genuinely free services and local models are permitted; the hard spend ceiling is USD 0. No API credentials, paid trials, billing-required tiers or cloud workers are enabled. Claude/Gemini API integration remains disabled unless a verified free path exists. The Android app's Narrator and Orchestrator remain separate from this engineering colony.

## Shared artifacts
- `AGENTS.md`: repository-wide rules.
- `docs/agent-colony/roles.md`: role contracts and boundaries.
- `docs/agent-colony/protocol.md`: task lifecycle, handoffs and integration.
- `docs/agent-colony/board.md`: current work register.
- `docs/agent-colony/decisions.md`: durable architecture decisions.

## Definition of done
A task is done only when its acceptance criteria are met, its diff is reviewed, tests are reported honestly, risks are documented, and the coordinator accepts the handoff. For device-dependent behavior, CI success alone is not completion.

## First recommended mission
Complete the persistence integrity audit before broad narrative feature work:
- strict reads must not turn unreadable data into empty state;
- writes must not overwrite data after failed reads;
- archive replacement must preserve the last committed version on failure;
- deletion must not be undone by stale snapshots;
- story, activity, diagnostic and memory state must remain correctly associated after force-stop/relaunch;
- cancellation and queue ordering must not lose or resurrect data.

Track exact code and PR status in the work board. Do not treat prior summaries as current CI evidence; re-query the exact commit before relying on it.
