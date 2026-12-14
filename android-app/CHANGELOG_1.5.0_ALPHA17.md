# HYBRID AI Story Engine 1.5.0-alpha.17

## Manual character personality direction
- Added persistent per-story memory for player-authored character personality instructions written in parentheses.
- Supports direct character references (for example, "(Haz que Hermans sea más sarcástico y bromista)") and relationship aliases when the local identity memory can resolve them.
- Personality directives are encrypted in the local vault and injected into every Narrator prompt, including after app restarts.
- Directives are cumulative: new instructions refine only the requested traits and preserve other established character attributes.
- Personality memory is rebuilt from surviving player messages after message deletion and restored by the existing undo flow.
- No additional model, dependency, or native inference component is introduced.

## Compatibility
- Version code: 33.
- Version name: 1.5.0-alpha.17.
- Existing stories and encrypted message records remain compatible.

## Validation
- Source changes are committed to the alpha.17 feature branch.
- Android CI compilation and Samsung S24 Ultra behavior validation are pending.
