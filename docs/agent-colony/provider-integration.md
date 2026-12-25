# Provider integration plan

## Scope and separation

This is a **development-time engineering colony**, not part of the Android app's Narrator/Orchestrator runtime. It must never add latency, network dependencies, API keys, or cloud calls to story generation.

The provider registry is configuration and routing policy. It does not instantiate agents by itself. An automated provider becomes active only after its adapter, credentials, permissions, budget policy, data policy, and execution environment are deliberately configured and tested. A user-mediated manual review is a separate workflow and does not grant the model repository access. The project owner's standing constraint is **free services only**: no paid API, paid tier, paid trial, usage-based billing, or infrastructure that can incur charges.

## Proposed roster

| Agent ID | Model/provider | Responsibility | Default permissions | Initial state |
|---|---|---|---|---|
| `coordinator` | ChatGPT / GPT-6 session | Architecture, task decomposition, integration decisions, user reporting | Read repository; create isolated branches/PRs; no merge/release | Available as the current coordinator; not a separate API worker |
| `claude-manual-reviewer` | Anthropic Claude Free app (web/mobile; model selected by service) | Adversarial code review, edge cases, API compatibility, security/data-loss review | User-mediated copy/paste of approved, non-sensitive excerpts; analysis report only; no repository access | Free tier is officially listed at $0 and web/mobile access is supported in Spain; owner account/access not yet confirmed |
| `gemini-manual-reviewer` | Google Gemini mobile app, free user tier | Independent broad-context audit, cross-file consistency, documentation and test-plan review | User-mediated copy/paste of approved, non-sensitive excerpts; analysis report only; no repository access | Available manually through the owner's free mobile app; not API-connected |
| `qwen-local` | Qwen GGUF through an explicitly configured local runtime | Low-risk local analysis, log classification, test-case drafting, offline assistance | Local read-only workspace by default; no commits or shell/network access | Planned for development workstation; not the Android 1.7B Orchestrator |
| `qa-verifier` | Initially coordinator-run tests; later independent model | Reproduce findings, challenge evidence, inspect exact-head CI and test coverage | Read-only plus isolated test branch when explicitly assigned | Process role exists; no independent worker |

Do not hard-code a Claude or Gemini model version in this policy. Record the exact model identifier, API version and date in each run manifest when a provider is activated.

## Routing policy

1. Persistence, encryption, deletion, migration, and recovery changes: implementation owner plus an independent read-only reviewer. Require two distinct reasoning passes before integration review.
2. Native inference, JNI, cancellation, memory and thermal changes: runtime owner plus independent reviewer; require device evidence before claiming completion.
3. Narrative provenance, protagonist sovereignty, world state and memory: narrative owner plus a reviewer instructed to challenge source attribution and continuity.
4. UI-only changes: Android UX owner plus QA review.
5. Documentation: one author and one reviewer when the document defines a contract or release gate.

Gemini is the default *manual* independent broad-context reviewer when the owner can run the free mobile app. Claude is now an additional *eligible manual reviewer*: Anthropic publicly lists a $0 Free tier with web/mobile chat and lists Spain as a supported region. The owner must create/sign into a free account and confirm that the free tier is usable before any review is assigned. For either service, the coordinator prepares a bounded review packet; the owner pastes only approved, non-sensitive excerpts and returns the result. This is a manual pass, not automated parallel execution or repository access. API integration remains disabled. Never fabricate a second opinion: label reviews by what actually ran.

## Provider adapter contract

Each provider adapter must implement the same conceptual request/response contract:

- `agent_id`, `provider_id`, exact `model_id`, adapter version.
- Task packet, allowed files, base commit SHA, output schema and deadline.
- Explicit input classification: public code, internal code, logs, or secrets. Secrets are prohibited from model prompts.
- Structured result: summary, findings, severity, evidence paths/line ranges, confidence, counterargument, suggested tests, and unresolved questions.
- Token/usage metadata where provider exposes it, latency, retry count and estimated/actual cost.
- Run ID, timestamp, repository SHA and prompt/policy version.

Provider-specific APIs must stay behind adapters. Do not scatter provider SDK calls throughout the coordinator. Validate all model output as untrusted input; model output never directly executes shell commands, changes repository permissions, merges PRs, deploys, or accesses secrets.

## Security and data handling

- Never commit API keys, OAuth tokens, local model paths containing private user data, or credentials.
- Use environment variables or an approved secret manager only after explicit setup.
- External model calls receive the smallest necessary repository snapshot. Exclude keystores, signing material, local model files, user story databases, crash dumps with personal data, and all secrets.
- Default external agents to read-only. Any code-writing agent gets a disposable branch and a narrow allowlist.
- No external agent may merge, publish an APK, release, or change billing/provider settings.
- Require explicit owner approval before activating a provider, transferring private code/logs, or incurring any cost.
- Enforce per-provider request, token, retry, concurrency and spend ceilings before enabling billable calls.
- If a provider is unavailable, fail closed to a manual review; do not silently substitute a different model.

## Activation checklist

A provider is not active until all items are complete. Every item must preserve the free-only rule:

1. Confirm the provider and exact model are usable at **zero cost**, without a paid trial, required payment method, automatic upgrade, or billing fallback.
2. Verify the free-tier limits and terms; if uncertain, do not activate it.
3. Owner approves whether code/logs may leave the current environment.
4. Enforce a hard budget ceiling of USD 0 and disable billing wherever possible.
5. Credentials are configured outside Git.
6. Adapter passes authentication, timeout, malformed-output, retry and cancellation tests.
7. Read-only permission boundary is verified.
8. A sample task is run against a non-sensitive test branch.
9. The result records exact model, run ID, usage/cost and evidence.
10. Owner explicitly approves ongoing activation.

## Phased implementation

- **Phase 0, current:** contracts, registry and routing rules only. No external providers called and no paid services enabled.
- **Phase 1:** provider-neutral task runner and run manifest, local dry-run mode, schema validation and audit log.
- **Phase 2:** use the owner's already-available free Gemini mobile app for manual, user-mediated review of approved excerpts. Do not send secrets, signing material, private story data, personal data or full repository dumps. Keep Gemini API integration disabled unless a genuinely free, no-billing-risk path is independently verified. Claude manual review may be used only after the owner confirms a free account is accessible; no API, paid feature, trial, billing setup or direct repository connection is required or permitted.
- **Phase 3:** local Qwen development adapter, initially read-only; verify workstation resource budget independently of the S24 Ultra.
- **Phase 4:** bounded code-writing in disposable branches, independent review, test evidence and coordinator-controlled integration.

## Non-goals

- Do not use Vercel eve, hosted databases, cloud sandboxes, scheduled workers or other billable infrastructure in any phase unless the owner explicitly changes the free-only policy. No such change is currently authorized.
- Do not embed development-agent providers into the Android app's runtime.
- Do not represent prompt templates or role documents as autonomous agents.
- Do not claim parallel model execution unless independent provider run IDs prove it.


## Standing owner constraint: free only

All development-agent capabilities must remain within genuinely free offerings or local open-weight models. A free trial that can convert to paid, a free tier requiring billing activation, usage beyond a guaranteed free quota, and any paid fallback are excluded. If a service's zero-cost status cannot be verified, it stays disabled. The hard spend ceiling remains USD 0.
