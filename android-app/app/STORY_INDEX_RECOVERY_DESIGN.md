# Story index recovery: safe inspection before repair

## Scope

This design covers the encrypted `stories` index stored by `VaultStore`. The current index is one AES-GCM encrypted JSON array. It is not a collection of independently encrypted story records.

The first implementation is deliberately read-only:
- `StoryIndexRecoveryScanner` inspects an already decrypted `JSONArray`.
- It validates each object independently through `PersistedStoryDecoder`.
- It retains a normalized JSON serialization of every parsed record in memory for explicit export; this preserves unknown fields that survive parsing but is not byte-for-byte source recovery. Valid records are also held as decoded stories for runtime convenience.
- It does not write preferences, migrate IDs, discard records, or repair anything.

## Cryptographic boundary

There are three materially different failure classes:

1. **AES-GCM authentication/decryption failure.** The whole encrypted value is one authenticated blob. No story-level JSON recovery is possible from that value. Preserve the exact encrypted preference value, report the index as unreadable, and do not replace it with an empty list or a newly encoded array.
2. **Decryption succeeds, but the JSON array cannot be parsed.** The scanner cannot safely identify record boundaries. Preserve the original encrypted value and do not attempt regex/string-splitting repairs.
3. **The JSON array parses, but individual records fail schema validation.** Records can be classified independently. Every parsed record remains represented by normalized JSON in the in-memory report, while only records that pass strict validation are exposed as runtime `Story` objects.

The scanner must never be called with unauthenticated or partially decrypted bytes.

## Record classifications

The scanner exposes a primary status plus independent findings:
- `VALID`: strict decoder accepted the record and its story ID is stable and unique in the source array.
- `NEEDS_ID_MIGRATION`: the record is otherwise decodable, but its ID is absent or blank. It is not exposed as a ready-to-export `Story` because generating a new ID during inspection would make repeated scans nondeterministic.
- `INVALID`: non-object entry or strict schema/character-catalog validation failed.
- `DUPLICATE_ID`: every record sharing the duplicate nonblank ID is quarantined. Never choose the first or last copy silently.

Findings are independent and may coexist:
- `MISSING_OR_BLANK_ID`
- `DUPLICATE_ID`
- `INVALID_SCHEMA`
- `NON_OBJECT_VALUE`
- `UNREPRESENTABLE_VALUE`

A duplicate record with a malformed schema retains both `DUPLICATE_ID` and `INVALID_SCHEMA`; a missing-ID record with a malformed schema retains both `MISSING_OR_BLANK_ID` and `INVALID_SCHEMA`. If a value has been materialized in the parsed array but cannot be serialized safely, the scanner marks that record `INVALID` with `UNREPRESENTABLE_VALUE` and continues scanning its neighbours. If Android rejects a value such as an overflowing numeric literal before array materialization, the whole document is classified `JSON_DOCUMENT` and the encrypted source remains untouched. The export emits `record: null` plus `recordUnavailable: true` for that record. The primary status is only a summary and must not be treated as the complete diagnosis. IDs are compared exactly as stored; leading/trailing whitespace is not silently trimmed. The report preserves source order and original array indices. `invalidCount` counts primary `INVALID` records only; `duplicateIdCount` counts primary `DUPLICATE_ID` records only. `schemaInvalidCount` separately counts all records with `INVALID_SCHEMA`, `NON_OBJECT_VALUE`, or `UNREPRESENTABLE_VALUE`, including records whose primary status is `DUPLICATE_ID`. A recovery UI must show classification counts and per-record findings without logging story content.

## Non-negotiable safety rules

1. Inspection is read-only. Never call `writeStories`, `persistStories`, or any migration path from the scanner.
2. Never convert an unreadable index into an empty list.
3. Never automatically drop invalid or duplicate records.
4. Never silently select one of several records with the same ID.
5. Never generate or persist replacement IDs during inspection.
6. Keep normalized JSON serialization in memory only. It may contain private story content and must not enter logs, analytics, crash reports, or routine diagnostic reports.
7. Any future export must require an explicit user action, identify whether the output is valid structured story data or raw quarantined JSON, and preserve the original source index.
8. Any future repair must first preserve an exact copy of the original encrypted preference value and require an explicit confirmation. Repair must write to a new version/key first, verify read-back, and only then offer a controlled replacement. The original must remain available until verification succeeds.
9. AES-GCM authentication failure is not repairable by parsing. The app should preserve the original blob and offer export of the encrypted source only if a safe user-controlled path is implemented; it must not claim plaintext recovery.

## Next implementation stages

### Stage A: pure scanner
- Implemented `StoryIndexRecoveryScanner` with JVM tests for valid neighbours, invalid records, duplicate IDs, missing IDs, non-object entries, source immutability, and malformed character catalogs.
- Added Robolectric API 34 coverage for Android JSON coercion, record isolation, and duplicate-ID quarantine.
- This is not yet connected to `VaultStore` or the UI.

### Stage B: read-only VaultStore inspection
- Implemented `StoryIndexVaultInspection` outcomes for missing, scanned, and unreadable indexes, with separate failure categories for stored-value type, unavailable Keystore key, encrypted blob, JSON document, and record scan.
- Implemented `VaultStore.inspectStoryIndexForRecovery()` under the same lock as normal story-index reads.
- Inspection requires the existing Android Keystore key and never calls the key-creation path. A missing key is reported as unreadable without creating a replacement key.
- Inspection never triggers legacy ID migration, writes preferences, or changes the encrypted source value.
- Added Robolectric tests for missing index, wrong preference type, and unavailable Keystore key with stored-value preservation.
- Added Android JSON boundary tests for trailing document content, duplicate object keys, malformed record syntax, and non-finite numeric values.
- Stage B itself has no UI; the startup gate is implemented in Stage C. No repair is included.
- Do not expose serialized quarantined story content through ordinary logs or diagnostics.

### Stage C: explicit export
- Detailed contract: `docs/persistence/story-index-recovery-export.md`.
- Implemented pure `StoryIndexRecoveryExportCodec` for the versioned JSON envelope; it has no VaultStore or document-provider dependency.
- Implemented `StoryIndexRecoveryDocumentWriter`, which writes UTF-8 bytes only to a caller-supplied user-selected URI using `ContentResolver.openOutputStream(uri, "wt")`; it treats null streams and write/flush/close failures as failure, then attempts byte-for-byte read-back when the provider permits. Results distinguish verified writes, accepted-but-unverified writes, and failures; no partial-file cleanup is claimed.
- The codec validates timestamps, report consistency, source indices, structured JSON values, and summary counts before returning the serialized document.
- The codec explicitly excludes chats, message chunks, all separate memory documents, activity logs, and diagnostics; it is not a full backup.
- Added Robolectric writer tests for exact UTF-8 output, flush/close, null streams, write/flush/close failures, read-back mismatch, and providers that cannot read back.
- Added `StoryIndexStartupRouter` and integrated it in `MainActivity` after authentication but before `StoryHome`; the normal `readStories()` path cannot run until inspection has completed.
- Missing or fully valid indexes proceed normally. Findings show a recovery gate. Unreadable indexes remain blocked from the normal reader and offer retry/lock only.
- The user may explicitly choose to continue after findings; only that choice permits the legacy story reader. If missing IDs are present, a second confirmation explains that the normal reader may generate IDs and write the updated index. If other malformed/duplicate records prevent decoding, the read may fail without completing migration.
- The legacy ID migration now updates only the `id` field on copies of the parsed source records, rather than rebuilding records from the `Story` model. Unknown top-level and nested JSON fields therefore survive the migration to the extent they survived Android JSON parsing. The migration applies existing deletion tombstones and uses a synchronous `commit()`; a failed commit aborts the read instead of reporting a successful migration. JVM tests cover unknown-field preservation, source immutability, tombstone filtering, and invalid migration inputs.
- Added a confirmation dialog and `ACTION_CREATE_DOCUMENT` flow with a generic filename. The app does not serialize or retain plaintext story metadata while the external picker is open.
- After the user selects a destination, the app requests fresh biometric/device-credential authentication, re-inspects the current encrypted index, and only then serializes the export in memory and writes it on an I/O dispatcher. This avoids carrying a plaintext payload across picker transitions or exporting a stale inspection report.
- Export inspection, serialization, and document writing use a process-lifetime I/O scope rather than the Activity lifecycle scope, so a configuration change does not cancel an in-progress write. This scope does not survive process death; a killed process can still leave an empty or partial provider document.
- Canceling the picker creates no export payload. Authentication cancellation, process interruption, or a failed write may still leave an empty or partial provider document; the UI warns the user to inspect it manually. The encrypted vault source remains unchanged.
- Added unit tests for startup routing so null/unreadable/anomalous inspection cannot silently enter `StoryHome`.
- Export every parsed record as structured JSON values, retaining unknown fields that survive parsing, source indices, primary status, and every independent finding. The export is not byte-exact and may not preserve duplicate object-key syntax.
- Use a user-selected Storage Access Framework destination; warn that the file contains readable private story metadata/character data, but excludes chats and separate memory documents. Never call it a complete backup. Account for Drive-like providers that may sync externally and for the fact that the picker can create an empty document before writing.
- Do not export secrets, keystore material, or unrelated preferences.
- Keep export separate from import and repair; the encrypted source index must remain unchanged. Review the normal startup `readStories()` path: it can perform legacy ID migration before the user reaches a recovery screen, so recovery inspection must be reachable before any mutating legacy read. The export path must also handle process death after document URI creation.

### Stage D: controlled repair
- Preserve the original encrypted value first.
- Generate stable IDs only in a separate, deterministic and tested migration step.
- Reject duplicate IDs until the user resolves ambiguity.
- Write a new encrypted index, read it back, strictly decode it, and verify record counts/IDs before offering replacement.
- Keep rollback material until the user confirms the repaired index opens successfully.

## Validation boundary

Pure JVM tests establish scanner classification only. Robolectric tests establish selected Android runtime behavior. Neither proves SharedPreferences crash durability, keystore behavior, process-death recovery, or physical-device correctness. Those require Android instrumentation and later S24 Ultra acceptance tests.


## Source fidelity note

The encrypted document is first preflighted with strict Android `JsonReader` through `END_DOCUMENT`, then materialized as a `JSONArray`; trailing content and comments are rejected rather than silently ignored. The scanner then receives an already parsed `JSONArray`. Its `parsedJson` field is produced by serializing each parsed value. This preserves a usable JSON representation of all parsed records, including unknown fields that survive parsing, but it does **not** preserve original whitespace, byte encoding, or duplicate-key syntax. `serializedJson` remains a compatibility field for quarantined records. The versioned export codec serializes `parsedJson` as a structured JSON value, not as a quoted JSON string, and includes an explicit non-byte-exact fidelity disclosure. It must not be described as a byte-for-byte backup. The encrypted SharedPreferences value is the byte-exact source and must remain untouched for any future forensic/export workflow.


### Stage B non-mutation guarantee

The inspection entry point synchronizes with the story-index lock, checks the preference value type, requires the existing Keystore key for decryption, parses the decrypted JSON, and then invokes the record scanner. It does not use `readStoriesStrict()`, because that method may perform legacy ID migration. It also does not use `getOrCreateKey()`; therefore an absent key cannot be silently replaced during inspection. The tests verify that missing and wrongly typed stored values are not rewritten, and that an unavailable Keystore key is reported without replacing the stored value.
