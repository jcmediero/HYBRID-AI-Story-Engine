# Story index recovery: explicit export contract

## Status and scope

This document specifies Stage C, the first user-facing recovery operation, on top of the read-only inspection API from Stage B.

This stage is **export only**. It must not repair, migrate, replace, delete, or rewrite the encrypted `stories` preference. It must not be wired to automatic startup recovery. It does not attempt to export unrelated preferences, Android Keystore keys, model files, logs, or diagnostics.

The export is a user-controlled plaintext recovery package. It can contain private story metadata and character data. **It does not include chat messages, message chunks, or the separate story-memory documents in this first version.** It is therefore not a complete story backup and must never be described as one. The UI and JSON manifest must state these exclusions prominently and warn users not to uninstall, clear app data, or otherwise remove the app while relying on this export to preserve conversations. The app manifest currently sets `allowBackup=false`; this export must not imply Android backup covers the omitted data.

## Preconditions

1. The user explicitly opens a recovery/export action. No automatic export or background upload is permitted.
2. The app runs `VaultStore.inspectStoryIndexForRecovery()` and receives `Scanned`.
3. `Missing` and `Unreadable` are distinct outcomes. Neither may be represented as an empty successful export.
4. The inspection report is held only for the current operation. Do not cache it in preferences, logs, analytics, crash reports, or routine diagnostics.
5. After the user confirms the plaintext warning and completes fresh app authentication, the user chooses the destination through Android's Storage Access Framework (for example, `ACTION_CREATE_DOCUMENT`). Do not request broad storage permission and do not write to an app-chosen public path. `ACTION_CREATE_DOCUMENT` may create an empty destination document as part of returning the URI, before the app writes any bytes.

## Export format

Use one UTF-8 JSON document with a versioned, self-describing envelope. Avoid a ZIP dependency in this first iteration.

Suggested top-level shape:

```json
{
  "format": "hybrid-ai-story-index-recovery",
  "formatVersion": 1,
  "exportKind": "recovery-inspection",
  "createdAt": "2026-01-01T00:00:00Z",
  "source": {
    "kind": "encrypted-vault-story-index",
    "wasModified": false,
    "originalEncryptedValueIncluded": false,
    "includedData": ["story-index-metadata", "story-character-catalog"],
    "excludedData": ["chat-messages", "message-chunks", "story-memory", "segmented-memory", "narrative-memory", "personality-memory", "activity-log", "diagnostics"]
  },
  "summary": {
    "recordCount": 0,
    "validCount": 0,
    "needsIdMigrationCount": 0,
    "invalidCount": 0,
    "duplicateIdCount": 0
  },
  "records": [],
  "sourceFidelity": {
    "byteExact": false,
    "duplicateObjectKeysMayHaveBeenLost": true
  }
}
```

The date above is illustrative only; implementation must use the actual UTC export time. Counts must be derived from the report, never maintained independently. In this envelope, `invalidCount` counts only records classified `INVALID`; `duplicateIdCount` counts only `DUPLICATE_ID`. A record with both duplicate identity and malformed schema has primary status `DUPLICATE_ID` and contributes to `duplicateIdCount`, while its `INVALID_SCHEMA` finding remains in the record. The scanner may expose a separate schema-issue count for diagnostics, but it is not part of this summary.

Each record must preserve its original zero-based array index, a primary status, and every applicable finding. Findings are serialized in stable enum order. `status` is a compact summary, not a complete diagnosis. `findings` is authoritative for combined problems: a duplicate record with a malformed schema has `DUPLICATE_ID` status plus both `DUPLICATE_ID` and `INVALID_SCHEMA` findings; a record with a missing ID and malformed schema has `INVALID` status plus `MISSING_OR_BLANK_ID` and `INVALID_SCHEMA`. Do not let one finding mask another. `invalidCount` counts only records whose primary status is `INVALID`; `duplicateIdCount` counts records whose primary status is `DUPLICATE_ID`.

- `VALID`: include `parsedJson` as a structured JSON object under `record`, preserving unknown fields that remain in the parsed object. A decoded `Story` may be included only as a derived convenience view, never as the authoritative export payload. The current Android JSON parse has already normalized the source and may have discarded duplicate object keys; this output is not byte-exact.
- `NEEDS_ID_MIGRATION`: include the parsed object under `record`, with a `MISSING_OR_BLANK_ID` finding. Do not generate an ID.
- `INVALID`: include the parsed value under `record` plus all findings and a safe issue message. If Android JSON cannot serialize one parsed value (for example, a non-finite numeric value), set `record` to JSON `null`, set `recordUnavailable: true`, and include the `UNREPRESENTABLE_VALUE` finding. Keep scanning neighbouring records.
- `DUPLICATE_ID`: include the parsed object under `record` plus all findings and a safe issue message. Do not include the duplicate identifier as separate metadata in this first version.

Example record:

```json
{
  "sourceIndex": 3,
  "status": "INVALID",
  "findings": ["INVALID_SCHEMA"],
  "issue": "El registro no supera la validación estricta.",
  "record": {"title": "..."}
}
```

The sample story and timestamp are placeholders, not literal export values.

### Source fidelity

`parsedJson` is produced after parsing and re-serializing a JSON value. It is not the original byte sequence and may not preserve whitespace, encoding, or duplicate-key syntax. It is populated for every parsed record so unknown fields that survive parsing remain exportable.

The envelope includes a `sourceFidelity` disclosure stating that the export is not byte-exact and duplicate JSON object keys may already have been lost during Android JSON parsing. The exact encrypted SharedPreferences string remains the authoritative source snapshot inside the app and must remain unchanged throughout export. Stage C should not include that ciphertext in the default recovery JSON: it is tied to the device's Keystore key, is not a portable backup, and could mislead users into thinking the export can be restored on another installation. A separately designed forensic export may be considered later, with an explicit explanation that the ciphertext is not independently decryptable.

## Privacy and security requirements

- Show a clear confirmation immediately before export: the file contains readable story metadata and character data, but does not contain conversations or narrative-memory documents. The chosen destination may be outside the app's private storage. Require fresh app authentication immediately before exporting plaintext if the app's existing unlock session is not sufficiently recent.
- The recovery gate must run after app authentication and before `StoryHome` invokes the normal `readStories()` path. Missing or fully valid indexes may proceed normally; anomalous indexes require an explicit choice to export or continue; unreadable indexes must not automatically enter the normal reader.
- The app itself must not upload or transmit export data and must not invoke a cloud API, analytics, telemetry, or external export service. However, the user may select a document provider such as Drive whose own app/service synchronizes the chosen document. Warn that destination-provider behavior is outside the app's control; do not promise that selecting a destination is offline.
- Do not include API keys, model configuration secrets, Keystore material, unrelated preferences, activity logs, or diagnostic reports.
- Do not log serialized story content, output JSON, destination URI, or exception messages that may contain user data.
- User-facing failures must use generic messages. Keep technical causes in non-sensitive internal classifications only.
- Do not silently overwrite an existing user document. Let the Storage Access Framework's create-document flow handle naming and destination selection. Use a generic suggested filename that contains no story title, character name, or other user content.
- Do not claim that a successful write is a restorable backup. The file is an inspection/recovery export, not an import or repair format.

## Writing and failure semantics

1. Build the export from an immutable snapshot of the inspection report.
2. Serialize and validate the complete JSON document before opening the destination stream. Check that the generated envelope parses and its counts match the records.
3. Open only the URI returned by the user's document picker.
4. Write UTF-8 bytes and flush/close the stream. Treat a null output stream, thrown I/O exception, or incomplete write as failure.
5. Do not mutate the source index on either success or failure.
6. If the destination provider leaves a partial document after failure, report that the export did not complete and explain that the user may delete the incomplete file. Do not claim the provider's partial output was removed unless deletion was verified.
7. Only show success after the stream has closed without an error. Success means the provider accepted the write; it does not prove the user can later reopen the document.
8. Keep the report and serialized payload out of long-lived state. Release references when the operation completes or is cancelled.

The app cannot promise atomic replacement semantics for arbitrary document providers. That is another reason this operation must create a new document rather than overwrite the encrypted source.

## User experience states

- **Ready to inspect**: user starts the operation.
- **Scanned**: show counts by classification and a concise explanation of what will be included.
- **Consent**: explain that all parsed records are exported as readable structured JSON, with clear findings for records that cannot be used directly.
- **Destination selection**: after fresh authentication, the user selects a document name and provider through `ACTION_CREATE_DOCUMENT`.
- **Writing**: prevent duplicate submissions and allow cancellation only before the output stream is opened, unless the provider's cancellation semantics are proven safe.
- **Completed**: report that the export file was written; source index remains unchanged.
- **Failed/cancelled**: report no source mutation and avoid asserting that a partial destination document was deleted.

For `Missing`, explain that there is no story index to export. For `Unreadable`, explain that the index could not be safely decrypted or parsed and remains untouched. Do not offer plaintext record export for either case.

## Required tests

### Pure/JVM tests
- Envelope format name and version are stable.
- All four scanner classifications map to the correct export representation.
- Source indices and input order are preserved, including gaps in valid records.
- Valid records are structured objects, not JSON strings.
- Every representable record is exported as a structured JSON value, not a quoted JSON string. Non-object values retain their JSON value type. A value that cannot be safely represented is retained as an explicit `recordUnavailable: true` marker rather than aborting or silently disappearing.
- No IDs are generated for `NEEDS_ID_MIGRATION`.
- Counts match actual records and classification totals.
- Empty scanned arrays produce a valid empty export, distinct from `Missing`.
- Unknown fields in every representable record are retained in the structured export.
- Duplicate-ID detection is exact-string matching in the current scanner. IDs with leading/trailing whitespace are not trimmed or silently normalized.
- Records may carry multiple findings (for example, duplicate identity and malformed schema) without one masking the other. `UNREPRESENTABLE_VALUE` is an explicit content-fidelity finding; it prevents a record from being exported as a usable JSON value.
- Duplicate JSON object keys may already be lost during Android JSON parsing; the export must explicitly disclose this fidelity limitation.
- If a value has already been materialized in the parsed array but cannot be serialized, it cannot abort the entire scan or disappear without `UNREPRESENTABLE_VALUE` and `recordUnavailable: true`; neighbouring records remain independently classified. Values rejected by Android's parser before materialization are whole-document failures and are not eligible for per-record salvage.
- Malformed internal report data fails closed rather than silently dropping a record.
- The source-fidelity disclosure explicitly marks the export as non-byte-exact and warns about duplicate object-key loss.
- Export serialization does not mutate the report or source objects.

### Android/Robolectric tests
- The document output abstraction writes UTF-8 exactly and closes the stream.
- Null stream and write/flush/close failures return failure.
- The export action never calls a VaultStore write or migration method.
- User cancellation before opening the stream produces no destination write.
- No broad storage permission is requested.

### Instrumentation / device acceptance
- Exercise the Storage Access Framework against a real provider on an emulator and the S24 Ultra.
- Verify a user-selected document can be reopened and parsed.
- Verify cancellation, provider failure, low storage, and process interruption do not mutate the source index.
- Compare the encrypted preference value before and after every outcome.
- Confirm the confirmation screen accurately warns about plaintext story content.

## Explicit non-goals

- Importing an export.
- Claiming this metadata export preserves chat messages or narrative-memory documents.
- Generating replacement IDs.
- Resolving duplicate IDs.
- Automatically discarding invalid records.
- Replacing the encrypted index.
- Exporting a ciphertext-only forensic snapshot.
- Exporting the entire vault or any unrelated app data.
- Uploading or sharing the export automatically.

## Exit criteria

Stage C is complete only when the format contract, serialization tests, Android document-write tests, privacy review, and source-non-mutation tests pass. Physical-device acceptance remains a separate gate; CI compilation of instrumentation tests is not execution evidence.

Stage D repair must be designed and reviewed separately. It must not be smuggled into this export implementation.
