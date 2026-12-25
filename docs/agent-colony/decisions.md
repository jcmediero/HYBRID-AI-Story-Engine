# Colony architecture decisions

## D-001: Hybrid-first, no paid dependencies
**Status:** Accepted for bootstrap  
**Decision:** Start with existing repository and GitHub capabilities. Do not activate external paid model APIs, hosted agents or billable infrastructure.  
**Reason:** The owner wants parallel work without new spend.  
**Revisit when:** The owner approves a named provider, explicit budget ceiling, data policy and operational limits.

## D-002: Coordinator retains integration authority
**Status:** Accepted  
**Decision:** Specialist roles may investigate and propose isolated changes; one coordinator owns cross-lane interfaces and integration. No worker merges or releases.  
**Reason:** Prevent conflicting architecture and uncontrolled changes.

## D-003: Branch isolation and no direct main edits
**Status:** Accepted  
**Decision:** Every code task uses a named branch. Colony documentation also lives on a separate branch. No direct main edits or merges without owner approval.  
**Reason:** Protect the known-good line and preserve reviewability.

## D-004: Data integrity before narrative expansion
**Status:** Accepted  
**Decision:** Prioritize encrypted storage, archives, deletion, recovery and lifecycle durability before broad feature expansion.  
**Reason:** Narrative quality is worthless if stories or their state can be lost.

## D-005: CI is necessary, not sufficient
**Status:** Accepted  
**Decision:** Report JVM tests, Android build, artifact identity, instrumentation and physical-device tests separately.  
**Reason:** Build success cannot prove real persistence, native cancellation, thermal safety or narrative quality.

## D-006: Role contracts are not autonomous workers
**Status:** Accepted  
**Decision:** Repository role files define responsibilities and constraints only. They do not imply that independent AI agents have been instantiated.  
**Reason:** Keep capability claims honest and make later provider integration explicit.


## D-007: Provider-neutral, opt-in multi-model colony
**Status:** Accepted for design; provider activation not approved  
**Decision:** Define GPT-6 as the current-session coordinator, Claude as proposed independent code reviewer, Gemini as proposed broad-context analyst, and workstation-local Qwen as proposed offline auxiliary analyst. Keep provider adapters behind a provider-neutral contract and keep all external providers disabled by default.  
**Reason:** The colony should gain genuinely independent review without coupling the Android runtime to cloud providers or introducing surprise cost/data transfer.  
**Activation gate:** The owner must approve the exact provider/model, data-transfer policy, credentials, permissions and hard budget ceiling before any external provider is called. No Vercel eve, hosted sandbox, scheduled cloud worker or paid service in Phase 0.


## D-008: Free-only provider and infrastructure policy
**Status:** Accepted; standing owner constraint  
**Decision:** Use only genuinely free services, free model access with no billing exposure, or local open-weight models. The hard spend ceiling is USD 0. Exclude paid APIs, paid tiers, usage-based billing, paid trials that may convert, billing-required free tiers, paid fallbacks and billable infrastructure. If zero-cost status or terms cannot be verified, keep the provider disabled.  
**Reason:** The owner explicitly chose “Solo gratuitos”. No cost may be incurred without a future explicit change to this policy.  
**Operational consequence:** Claude API integration remains disabled. A user-mediated Claude Free app review path is documented separately in D-010, subject to owner account/access confirmation. Gemini API integration remains disabled; its manual workflow is covered by D-009. Free app/web access does not imply free API access.


## D-009: User-mediated free Gemini review
**Status:** Accepted for manual workflow only  
**Decision:** Use the owner's existing free Gemini mobile app as an optional independent reviewer through explicit copy/paste of narrowly scoped, non-sensitive review packets. No API integration, automated repository access, or background agent is enabled.  
**Reason:** It adds a genuinely independent reasoning pass without spend, credentials, or service integration.  
**Guardrails:** Never send signing keys, secrets, private story data, personal data, model files, or unredacted crash dumps. The coordinator validates every finding against repository code and tests. Label this as manual review, not autonomous parallel execution.


## D-010: User-mediated free Claude review
**Status:** Accepted as an eligible manual workflow; owner access confirmation pending  
**Decision:** Claude may be used as an optional independent reviewer through the official Free app/web tier, with the owner manually pasting narrowly scoped, non-sensitive review packets. Anthropic currently lists the Free tier at $0 and supports web/mobile chat; Spain appears in its supported regions.  
**Reason:** A second independent review can improve adversarial coverage without API credentials, automated access or spend, provided the owner confirms that a free account is available and usable.  
**Guardrails:** No API integration, paid plan, paid feature, trial, billing setup, direct repository access or background execution. Never send signing keys, secrets, private story data, personal data, model files or unredacted crash dumps. The coordinator validates every finding against code and tests. Label Claude as active only after an actual review has been completed.
