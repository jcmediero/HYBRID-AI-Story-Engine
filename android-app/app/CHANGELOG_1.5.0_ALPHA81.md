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
- Source review corrected the panel's nested Compose scope before CI.
- GitHub Actions run #936 / ID `49931759122` passed JVM regression tests, Android debug APK build and artifact upload.
- APK inspected: 30,994,439 bytes; SHA-256 `12d8dc7e188c75cf266f4d17a4cd0ba6f5a23610535029f0e8f3d24607ca629b`; ZIP integrity valid; manifest present; six DEX; seven ARM64 libraries.
- APK v2 signing block parsed and certificate SHA-256 matches established update identity `e1866a3b102f7cac2b9bb5651281d5f206ceaee17b529f27531e90b9a5ede829`. Full external apksigner verification unavailable.
- Portrait/landscape device validation remains pending.
