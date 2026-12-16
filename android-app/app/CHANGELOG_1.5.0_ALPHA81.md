# Alpha81 · Chat UI and rotation stability

Version: 1.5.0-alpha.81 (versionCode 97)

## Implemented
- Collapse the Narrator configuration controls into a compact per-story panel. The panel starts collapsed and shows the active style, tone and intensity; expanding it reveals the existing controls.
- Narrator dialogue and chat messages remain fully visible. Only configuration controls are collapsible.
- Handle orientation, screen-size and smallest-screen-size changes without recreating MainActivity. This retains Compose state and avoids cancelling Activity-scoped generation solely because the device rotates.

## Performance and safety
- No additional model calls, prompt tokens, Orchestrator work, timers or background jobs.
- No changes to native inference, KV cache, sampling, CPU dispatch, thread count or thermal policy.
- Existing generation/session state remains owned by the current Activity and composition during a handled orientation change.

## Deliberately staged
- Full chat pagination is not implemented in this slice. Current VaultStore stores the entire history as one encrypted SharedPreferences JSON value; readMessages decrypts and reconstructs the complete list, and write paths rewrite that full list. A UI-only 30-message window would therefore leave the main memory and I/O cost untouched. The next storage phase must introduce encrypted chunks/pages, legacy migration, stable sequence semantics and full-history access for memory recovery without making the Narrator load every page.
- Scene repetition already has explicit NarratorCoreRules v5 guidance. The next narrative pass will focus on supplying compact scene-state/evolution context and regression cases rather than duplicating more static prompt instructions.

## Validation
- Source review corrected the panel's nested Compose scope before CI. Automated JVM tests and Android build are triggered from the final source revision.
