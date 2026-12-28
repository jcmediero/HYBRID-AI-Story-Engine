# Message archive schema 2 compatibility and recovery contract

Status: design contract only. No runtime behavior is changed by this document.

Branch: `docs/message-archive-schema2-compatibility-contract`
Reference implementation under review:
- Current PR #164 head: `4e782af34dd4c92018e969b4ad484e9ddbb1f9b3`
- Historical branch: `experiment/unbounded-narrative-archive` (head reviewed: `9f2c0883`)

## 1. Device evidence

Two affected histories were inspected on the user's Samsung device using the read-only Alpha86 diagnostic:

| Evidence | Long history | Short history |
|---|---:|---:|
| Manifest schema | 2 | 2 |
| Declared messages | 371 | 13 |
| Declared chunk references | 13 | 1 |
| References found in SharedPreferences | 0 | 1 |
| References found in private files | 13 | 0 |
| Missing references in inspected stores | 0 | 0 |
| Invalid file entries | 0 | 0 |
| Pending file transaction journal | no | no |

The diagnostic inspects manifest metadata and file-entry metadata. It does not decrypt chunk payloads, validate message JSON, or prove that declared messages are readable. The 371 and 13 values are manifest declarations, not yet verified message counts.

## 2. Confirmed format and storage differences

### Current PR #164

Files:
- `android-app/app/src/main/java/com/hybridai/storyengine/data/MessageArchiveLayout.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/EncryptedMessageArchiveStore.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/VaultStore.kt`

Observed behavior:
- `MessageArchiveManifest.CURRENT_SCHEMA == 1`.
- The current manifest model accepts only its current schema and has no `chunkFirstSequences` or `chunkLastSequences` fields.
- The current `VaultStore.messageArchive` uses `SharedPreferencesMessageArchiveStorage` directly.
- Current `EncryptedMessageArchiveStore.readManifest()` decodes the manifest and rejects schema 2.
- Current message serialization writes and reads message identity, role, text, timestamp, incomplete flag, segment kind, speaker, and sequence, but omits `privateReaders`.
- Current `VaultStore.deleteStory()` removes the manifest and SharedPreferences chunk keys. It does not remove files from the historical private chunk directory.
- When no manifest and no legacy `messages_<storyId>` blob exist, `ensureMessageArchiveLocked()` initializes an empty archive. This path must not be used as a recovery probe.

### Historical schema 2 branch

Files:
- `android-app/app/src/main/java/com/hybridai/storyengine/data/MessageArchiveLayout.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/EncryptedMessageArchiveStore.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/FileMessageArchiveStorage.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/HybridMessageArchiveStorage.kt`
- `android-app/app/src/main/java/com/hybridai/storyengine/data/VaultStore.kt`

Observed behavior:
- `MessageArchiveManifest.CURRENT_SCHEMA == 2`.
- Schema 2 adds `chunkFirstSequences` and `chunkLastSequences` arrays, one range per chunk when the index is present.
- The historical decoder permits those arrays to be absent. The historical reader then reads all chunks, rebuilds the ranges and publishes an upgraded manifest. A new compatibility reader must classify a missing range index separately, derive it in memory only after validating every chunk, and never persist it during a read.
- The historical `HybridMessageArchiveStorage` routes `messages_chunk_*` keys to private file storage and other archive metadata/manifests to SharedPreferences.
- Historical reads prefer the private-file value and fall back to SharedPreferences when the file value is absent.
- Historical `VaultStore.ensureMessageArchiveLocked()` invokes `migrateChunks(prefix)` before reading the manifest. That migration moves matching SharedPreferences chunks to files after read-back comparison and then removes the preference copies.
- Historical `FileMessageArchiveStorage` stores hashed `.entry` files containing logical key, type and value metadata. Its normal read methods replay `transaction.json`; a diagnostic or recovery inventory must not instantiate it merely to inspect state.
- Historical manifest reading may upgrade a schema 1 manifest by reading all chunks, computing sequence ranges and publishing a schema 2 manifest. Therefore, a historical normal read is not necessarily read-only.
- Historical message encoding/decoding includes `privateReaders`.

The two device reports are consistent with different valid storage placements under the historical hybrid design. They do not prove why the short history remained in SharedPreferences; that requires tracing the exact installed APK lineage and historical write/migration sequence.

## 3. Non-negotiable safety invariants

1. **No mutation during inspection or compatibility reads.** No migration, journal replay, schema upgrade, key creation, cleanup, or fallback-to-empty.
2. **Existing key only.** If the existing Android Keystore key is missing or inaccessible, stop. Never create a replacement key while inspecting or recovering an existing archive.
3. **Manifest is authoritative.** Never infer a valid archive from orphan chunk files. Conversely, never infer an empty archive merely because the manifest is absent.
4. **Read both historical stores.** Resolve chunk references across private files and SharedPreferences. If both contain a referenced key with identical ciphertext, record both locations. If they differ, fail closed and preserve both.
5. **Validate payloads, not filenames.** A found entry is not a valid chunk until its record metadata, ciphertext, authenticated decryption, JSON structure, message fields, sequence ordering and manifest invariants have been checked.
6. **Preserve message semantics.** `privateReaders` and any other supported message fields must survive decode/encode round trips. Unknown fields must either be preserved losslessly or cause a non-destructive read-only result; they must not be silently discarded during migration.
7. **No destructive cleanup in the recovery release.** Do not remove source files, preference values, legacy blobs, or journals as part of compatibility reading.
8. **No silent partial history.** If any referenced chunk is missing, malformed, undecryptable, duplicated, reordered, or inconsistent with the manifest, do not report the archive as fully recovered. A partial preview, if ever supported, must be explicitly labelled and must not become canonical state.
9. **Protect unsupported archives from ordinary mutations.** Until compatibility is established, disable or guard story deletion, message writes, archive replacement, and any path that could initialize an empty archive for an affected story.
10. **Keep the recovery code isolated from ordinary write paths** until the full compatibility test matrix passes.

## 4. Read-compatibility design

Implement a dedicated, side-effect-free compatibility reader rather than relaxing the current schema check globally.

### Manifest decoding

- Accept schema 1 and schema 2 explicitly.
- Schema 1 has no sequence-range index.
- For schema 2, validate any supplied first/last sequence arrays for cardinality, positivity, strict monotonicity and non-overlap against decoded chunks.
- If both schema 2 range arrays are absent, derive ranges in memory only after every referenced chunk has been decoded and validated. Do not write an upgraded manifest during reading.
- If only one range array is present, or either supplied array is malformed or has inconsistent cardinality, fail closed.
- Preserve the original encrypted manifest and its exact plaintext representation during the read-only phase.
- Do not auto-upgrade schema 1 to schema 2 during a read.
- Reject unsupported future schema values without mutation.

### Chunk resolution

- Read the exact logical key referenced by the manifest from both historical locations.
- Do not replay `transaction.json` during inventory or validation. If a journal exists, inspect and validate it separately on a copy or in a pure simulation; never apply it to the live directory as part of diagnosis.
- If only one store has the key, read that copy.
- If both stores have byte-identical ciphertext, the duplicate is redundant evidence, not an error.
- If both stores differ, report a conflict and stop. Do not silently prefer either copy during recovery.
- Do not search arbitrary filenames or infer ownership from substring matches.

### Chunk and archive validation

For every referenced chunk:
- Verify the file-entry hash maps to the expected logical key when file-backed.
- Verify the entry type is exactly the expected string type.
- Decrypt with the existing key only.
- Parse the complete JSON document strictly.
- Decode every message without lossy defaults for required fields.
- Preserve `privateReaders` and supported fields.
- Check message IDs and sequence values for the archive's documented uniqueness/order invariants.
- Check each chunk's declared sequence range when schema 2 provides one.
- Check chunk size rules and cross-chunk ordering.
- Compare the sum of decoded message counts with `messageCount`.
- Check `nextSequence` is not behind the newest message.
- Produce a report distinguishing: located, decryptable, structurally valid, semantically valid, and fully consistent.

The 371-message archive should validate to exactly 371 messages across 13 chunks if its manifest and payloads are consistent. The 13-message archive should validate to exactly 13 messages in its one chunk. These are expected test assertions, not assumed facts.

## 5. Migration protocol (later phase, not part of read compatibility)

Migration must be explicit, separately versioned and reversible:

1. Freeze ordinary writes and deletion for the selected story.
2. Capture a source inventory without replaying journals.
3. Preserve a recoverable copy of the encrypted source stores and manifest. Where a live copy cannot be made safely in-app, stop and request a supported backup route; do not pretend a diagnostic report is a backup.
4. Validate every source chunk and the complete archive before preparing output.
5. Write to a new namespace/directory and a new manifest format. Never overwrite source keys in place.
6. Read back the prepared destination using a fresh reader and validate all messages and metadata again.
7. Publish one small authoritative pointer/commit record only after destination verification.
8. Restart the process and verify the published archive again.
9. Retain all source data through at least one subsequent verified application start and until a separate cleanup release with explicit user confirmation.
10. If any step fails, leave the original manifest and source stores untouched and keep the story in a recoverable state.

A cross-store migration cannot claim atomicity merely because SharedPreferences `commit()` is synchronous: file storage and SharedPreferences do not share one transaction manager. The design must use staging, immutable outputs, a single publication point and idempotent recovery states.

## 6. Required test matrix

### JVM tests
- Schema 1 and schema 2 manifest decoding, including missing, malformed, duplicate and mismatched range arrays.
- Exact 371-message / 13-chunk and 13-message / one-chunk fixtures.
- File-only, preference-only, identical dual-copy and conflicting dual-copy chunk resolution.
- Missing key, wrong file record key, wrong type, corrupt JSON, invalid ciphertext and malformed message fields.
- `privateReaders` round-trip and preservation of supported/unknown fields.
- Duplicate message IDs, duplicate/non-increasing sequences, cross-chunk gaps/overlaps, incorrect range indexes, wrong counts and stale `nextSequence`.
- Read-only guarantees: byte-for-byte unchanged manifest, entries, preferences and journal.
- No fallback-to-empty when manifest is missing but chunks or legacy data exist.
- No deletion/cleanup when any source or destination validation fails.

### Android instrumentation tests
- Real Android Keystore key lookup and decryption for both schema fixtures.
- Real app-private file directory plus SharedPreferences hybrid resolution.
- Update-path test from an APK that actually wrote schema 2, not merely a synthetic JVM fixture.
- Process death at every staging/publication boundary.
- Disk-full, file sync, atomic rename, SharedPreferences commit failure and key-unavailable scenarios.
- Restart verification proving originals remain readable after every injected failure.

CI compiling an instrumentation APK is not equivalent to executing these tests on Android. Report both states separately.

## 7. Immediate implementation sequence

1. Add a protective read-only state for unsupported or inconsistent archives; guard delete/write/empty initialization for those stories.
2. Add a pure schema 1/2 manifest decoder and message codec preserving `privateReaders`.
3. Add a read-only dual-store resolver that never replays the file journal.
4. Validate both actual device fixtures using copied/synthetic test data and Android Keystore instrumentation.
5. Only after these pass, design a separate migration implementation and review it adversarially with Gemini and Claude.

No source archive data is to be modified by steps 1-4.
