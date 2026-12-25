# Persistence and runtime acceptance matrix

This matrix is the closure contract for foundational reliability work. It separates deterministic JVM tests, Android instrumentation, physical-device acceptance and evidence that cannot be inferred from CI.

## Evidence levels
- **JVM**: deterministic policy, codec, parser, queue and state-machine tests. Does not prove Android storage durability.
- **Android instrumentation**: real Android framework behavior with controlled storage and lifecycle. Does not fully model sudden power loss.
- **Physical device**: install, relaunch, force-stop, low-memory/process death, thermal and native-runtime behavior on the target handset.
- **Unverified**: no claim until the test has actually run and its exact build/device/result are recorded.

## Persistence acceptance

| Area | Failure scenario | Required invariant | Minimum automated coverage | Device acceptance |
|---|---|---|---|---|
| Story index | Encrypted list unreadable or malformed | Never present corruption as an empty vault; never overwrite unreadable bytes | Strict decode and no-destructive-write tests | Open app with recoverable backup; verify warning and data retained |
| Story memory | One memory document corrupt/truncated/oversized | Fail closed; preserve original blob; do not silently truncate or replace | Decoder tests for all document types and boundaries | Corrupt test copy; verify history remains accessible where independent |
| Legacy messages | Legacy ciphertext/JSON unreadable | Never convert unreadable history into an empty archive | Decode failure and write refusal tests | Open, append attempt, relaunch; verify old blob unchanged |
| Diagnostic report | Missing, blank, decrypt failure, write failure | Optional diagnostics never block chat; unreadable report is preserved | DiagnosticReportCodec policy tests | Copy/open behavior and persistence across relaunch |
| Activity log | Read or commit failure | Never claim durable append when commit failed; preserve previous data | Activity ledger and failure-injection tests | Append, force-stop, reopen and inspect |
| Story deletion | Active write, queued write, late write | FIFO prior writes; deletion terminal; later writes rejected | Queue barrier + VaultStore tombstone guard tests | Delete during generation; relaunch; deleted story and all associated keys remain absent |
| Memory update tickets | Old generation completes after delete/new generation | Stale tickets cannot mutate documents or pending state | MemoryUpdateLedger generation tests | Delete during orchestrator work; verify no resurrection |
| Archive manifest/chunks | Partial publish or missing chunk | Manifest is authoritative; incomplete archive is not shown as valid empty history | Archive layout/manifest fault injection | Multi-page history, delete, restart |
| App lifecycle | Activity destroyed during native prefill/decode | Cancellation does not save partial output or leave runtime locked | Coroutine/lifecycle tests where feasible | Cancel during prefill and decode on S24 Ultra |
| Upgrade | Install new APK over existing app | Stories, keys and history remain readable; no schema loss | Migration tests and APK build | Upgrade in place with non-disposable fixture history |

## Required deterministic failure injection
1. Decryption throws before a write; assert original stored value is byte-for-byte unchanged.
2. JSON parser rejects truncated, wrong-type, duplicate, oversized and nested-invalid records; assert no fallback-to-empty.
3. SharedPreferences commit returns false; assert caller receives failure and does not report durability.
4. Archive manifest publication fails after chunk staging; assert no valid manifest points to incomplete data.
5. Deletion commit fails; assert queue does not remain closed and retry is possible.
6. Deletion commits; all direct VaultStore mutation entry points reject the tombstoned story.
7. A stale memory ticket attempts commit after deletion; assert STALE and no document keys recreated.
8. Legacy migration is attempted after deletion; assert it does not recreate archive keys.
9. Process/Activity cancellation occurs during prefill and decode; assert native generation terminates and a subsequent generation can start.
10. Upgrade migration is interrupted; assert either old or new valid representation remains readable, never a silently empty one.

## Release gate
A foundational persistence change is not Done until:
- Exact-head push and pull-request CI pass.
- The artifact is tied to that exact SHA and its checksum is recorded.
- Automated tests cover the relevant failure invariant, not merely a helper predicate where an integration test is feasible.
- Android instrumentation covers Android-specific storage behavior.
- Physical-device acceptance covers delete/relaunch, force-stop, upgrade-in-place and cancellation on the target handset.
- Open limitations and any untested failure modes are explicitly listed.

CI success is necessary, not sufficient. No merge or release is implied by this document.