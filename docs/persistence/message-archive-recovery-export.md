# Message archive recovery export contract

Status: design only. This document does not authorize implementation, export, repair, migration, or modification of a user's vault.

## Purpose and separation from the story-index export

The existing story-index recovery export is a metadata inspection document. It intentionally excludes conversations and memory documents. It must remain unchanged.

This contract describes a separate, opt-in export for one message archive after the read-only authenticated archive inspector has returned `VALIDATED`. Its purpose is to let the user preserve the readable contents of a verified conversation before any separately reviewed recovery or migration work.

The export is not an import format, not a repair operation, and not proof that the app can restore the archive. No import or repair behavior is implied.

## Eligibility

- Export is available only for an explicitly selected story and only when `inspectMessageArchiveForRecovery(storyId)` returns `VALIDATED`.
- The returned message list must be non-null and its size must equal both `verifiedMessageCount` and `declaredMessageCount`.
- The verified chunk count must equal the manifest chunk count.
- Every message must already have passed the strict archive decoder and whole-archive checks: message count, chunk count, chunk sizing, strict sequence ordering, next-sequence bound, and optional schema-2 range indexes.
- Any other status, including missing manifest, unavailable key/storage, pending journal, missing chunk, conflicting copies, malformed entry, decryption failure, or invalid payload, disables export. Do not salvage or export a verified prefix.
- A later validation failure must abort the complete export. Partial message export is forbidden in this first version.

## Snapshot and consistency

- Capture an immutable snapshot of the validated `ChatMessage` list while holding the same `memoryUpdateLock` used by the inspector.
- The snapshot must be detached from mutable collections. Copy `privateReaders` defensively while preserving its exact semantic distinction: `null` means no explicit private-reader list, while an empty list remains an empty list.
- Do not reread chunks after releasing the lock. Serialize only the immutable snapshot that passed validation.
- Do not expose a public method that accepts an arbitrary list and labels it as verified. Keep the export entry point coupled to a successful inspection result or a dedicated validated-snapshot type that cannot be constructed by UI callers.
- Do not retain the plaintext snapshot or serialized payload in long-lived ViewModel, saved state, preferences, logs, analytics, crash reports, or clipboard history.

## Format

Use a versioned UTF-8 JSON envelope with a stable format identifier, for example:

```json
{
  "format": "hybrid-ai-message-archive-export",
  "formatVersion": 1,
  "exportKind": "verified-conversation-inspection",
  "createdAt": "2026-12-30T12:00:00Z",
  "source": {
    "kind": "encrypted-message-archive",
    "wasModified": false,
    "originalEncryptedValueIncluded": false,
    "schemaVersion": 2,
    "declaredMessageCount": 2,
    "verifiedMessageCount": 2,
    "verifiedChunkCount": 1
  },
  "messages": [
    {
      "id": "message-id",
      "role": "assistant",
      "text": "Example text",
      "timestamp": 1767096000000,
      "isIncomplete": false,
      "segmentKind": "narration",
      "speakerName": "",
      "speakerId": "",
      "sequence": 1,
      "privateReaders": null
    }
  ],
  "sourceFidelity": {
    "messageTextPreserved": true,
    "messageOrderPreserved": true,
    "privateReaderNullVersusEmptyPreserved": true,
    "encryptedSourceIncluded": false
  }
}
```

The example values are illustrative only.

- Preserve message order exactly as validated. Do not sort by timestamp; sequence is authoritative.
- Preserve every supported `ChatMessage` field, including message ID, role, text, timestamp, incomplete flag, segment kind, speaker name, speaker ID, sequence, and private-reader scope.
- Do not synthesize missing IDs, timestamps, speakers, sequence numbers, or privacy metadata.
- Preserve `privateReaders: null` versus `privateReaders: []` from the validated `ChatMessage` snapshot. Do not apply additional normalization, trimming, deduplication, or reinterpretation during export. The current legacy decoder already filters blank reader names and removes duplicate reader names before producing the validated in-memory message; therefore this export preserves the decoder's validated representation, not the original raw JSON representation of that field. Disclose this limitation in `sourceFidelity`.
- Export message text as readable plaintext. Never describe this file as encrypted or private once it leaves app-private storage.
- Do not include raw ciphertext, Keystore keys, aliases, manifest archive IDs, chunk storage keys, unrelated preferences, story-index records, model settings, API keys, activity logs, or diagnostics.
- The filename suggestion must be generic and contain no story title, character name, message text, or other user content.

## Privacy and consent

Immediately before opening the destination picker, show a clear confirmation that:
- the file contains the complete readable conversation, including private dialogue and any content the user may have marked for restricted readers;
- the file is plaintext and anyone with access to the chosen destination may read or copy it;
- the app itself does not upload the file, but the selected document provider may synchronize it according to that provider's own behavior;
- the export is an inspection/preservation file and cannot currently be imported to restore the story;
- the original encrypted archive is not changed.

Require fresh app authentication immediately before exporting plaintext if the current unlock session is not sufficiently recent. The user must explicitly confirm the export and select the destination through the Storage Access Framework. Never auto-export, auto-share, or copy to clipboard.

No app-level network request, cloud API, analytics, telemetry, or external export service may be used. Do not promise that the selected provider is offline or private.

## Destination and write semantics

- Use `ACTION_CREATE_DOCUMENT` and only write to the exact URI returned by the user's picker.
- Do not request broad storage permissions.
- Serialize and validate the complete envelope in memory before opening the destination stream.
- Validate the serialized JSON by parsing it again and checking the format/version, message count, and all field-presence/nullability invariants.
- Write UTF-8 bytes, flush, and close. A null stream or any write, flush, or close exception is failure.
- If read-back is supported by the provider, compare the exact bytes and report verified success. If read-back is unavailable, report only that the provider accepted the write, not that the file was independently verified.
- Never silently overwrite an existing document. Do not attempt to delete a partial document after failure unless deletion is explicitly implemented and verified.
- The export must not call any VaultStore write, migration, repair, delete, journal-replay, key-creation, or archive replacement method.
- Source manifest, chunk entries, journal, SharedPreferences values, and Keystore state must remain unchanged on success, failure, and cancellation.

## Failure behavior

- Any non-`VALIDATED` inspection status produces no export payload and no destination write.
- Any mismatch between the validated snapshot and declared counts fails closed.
- Serialization or envelope-validation failure occurs before the destination is opened.
- Destination failures report that export did not complete and that a partial destination document may remain. Do not claim that it was deleted.
- Cancellation before the stream is opened causes no destination write.
- Keep user-facing errors generic and safe. Do not include exception messages, ciphertext, message text, identifiers, destination URI, or serialized content in logs.

## Required tests

### JVM tests
- Stable format identifier and version.
- Only a fully validated inspection can produce an export snapshot.
- Message order and all fields are preserved exactly.
- Null and empty `privateReaders` remain distinct; the export adds no normalization beyond the current decoder's documented filtering of blank and duplicate reader names.
- Unicode, line breaks, quotes, and JSON-special characters in message text round-trip exactly.
- Empty validated archives produce a valid empty export with zero messages; missing manifest is not treated as an empty validated archive.
- Declared message count, verified message count, and serialized message count must agree.
- A non-validated status, null message list, or count mismatch fails closed and cannot produce a payload.
- Envelope round-trip validation catches missing fields and incorrect types.
- Export does not mutate the source inspection result or message objects.

### Android/Robolectric tests
- UTF-8 output is exact and the stream is closed.
- Null output stream and write, flush, and close failures return failure.
- Read-back exact-byte match returns verified success; unavailable read-back returns accepted-but-unverified; byte mismatch is not reported as verified.
- User cancellation before opening the stream produces no write.
- Export path never invokes a VaultStore write, migration, repair, delete, or journal replay method.
- Encrypted manifest and chunk values plus private-file entry bytes are unchanged before and after success and every failure path.
- No broad storage permission is requested.

### Instrumentation and physical-device acceptance
- Exercise the Storage Access Framework with a real provider on an emulator and the Samsung S24 Ultra.
- Verify that the selected document can be reopened and parsed.
- Verify cancellation, provider failure, low storage, and process interruption do not mutate source values.
- Confirm the consent screen accurately describes plaintext contents and provider synchronization.
- Confirm the app reports the distinction between verified read-back and provider-accepted-but-unverified writes.

## Explicit non-goals

- Importing the export or restoring a conversation from it.
- Repairing, migrating, rewriting, deleting, or replacing any source archive.
- Exporting an unverified prefix or salvaging malformed chunks.
- Exporting raw ciphertext or Keystore material.
- Exporting all stories or the entire vault in one action.
- Automatically uploading, sharing, emailing, or copying the export.
- Claiming the export is a complete story backup: story metadata and memory documents are outside this message-only format.

## Exit criteria

This stage is complete only after the format contract, immutable validated-snapshot boundary, codec tests, Android document-write tests, privacy review, and source-non-mutation tests pass. CI compilation alone is not device acceptance.

Any import, repair, migration, or archive replacement must be designed and reviewed as a separate stage and requires explicit user authorization before touching real user data.
