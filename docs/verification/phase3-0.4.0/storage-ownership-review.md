# Post-checkpoint4 send/storage/profile ownership review

27 November 2026. Scoped source review and deterministic regression ledger; **not release acceptance**. Checkpoints1–4 remain historical and unchanged. Current raw evidence is under `.test-runtime/`; the first Room after-fix run is `phase3-history-storage-device-1` with 101 recorded source/configuration hashes and `sourceUnchanged=true`. The completed broader post-storage batch is independently verified below; earlier runs retain their original source boundaries.

## Reviewed boundaries

| Boundary | Current implementation | Evidence and limits |
| --- | --- | --- |
| Submit ownership | `ChatViewModel.send()` captures the connection epoch, view generation, draft key/revision and a unique token before publishing the optimistic row. `PendingSends` releases a guard only for its owning token. Server activity is separate from pending HTTP acknowledgment. | Existing delivery and storage tests exercise held/dropped acknowledgment, navigation/profile changes and completion before acknowledgment. Historical runs do not attest the latest source. |
| Recovery before network | The first delivery record is persisted before draft consumption or session creation; the possibly-submitted marker is persisted before prompt POST. An exact acknowledged ID stays in memory even when its persistence fails. Delivery review is explicit; it is not a retry queue. | `Phase3SendStorageTest` has eight injected-boundary cases using real DataStore for successful writes. Constructor injection is not a production runtime fault switch. |
| Draft ownership | `DraftStore` serializes dispatched writes and clear, invalidates read/consume/restore revisions on clear, and preserves newer pending edits after failed writes. Navigation flushes the old key. Dictation commits against authoritative `ChatState` revision/owner via compare-and-set, not a possibly stale rendered snapshot. | The seven draft-commit cases and existing delivery/dictation cases cover the scoped behaviors; this is not all-process-death or all-device acceptance. |
| Profile/session UI ownership | Connection/profile replacement increments the epoch and view generation and clears pending-send/event state. Profile restoration and session reads check ownership after suspending. Send recovery writes retain their original scope; old recovery completion cannot replace the new profile's editor. | The strengthened paused-recovery profile test waits for actual old recovery settlement before checking the second draft and zero POSTs. |
| Exact message identity | `OutgoingMessages` uses the POST's exact acknowledged ID and preserves the original Compose key. It does not collapse turns by text/time/order. Unseen authoritative user IDs are deferred only while a genuine in-flight request owns its guard; an uncertain ledger does not hide server history. | Existing early-snapshot and dropped-ack cases remain necessary; no heuristic identity matching or automatic network retry was added. |
| DataStore content writes | `Settings.writeDraft()` and `Settings.delivery()` check the latest durable `cache` preference inside the same final DataStore transaction as the write. `SettingsSendPersistence` delegates to those guarded methods. The production source search found no alternate direct `settings.put("draft…")` path. | The two retained DataStore before-fix failures and passing eight-case storage suites demonstrate the original defects and scoped fixes. Non-content profile/model/pin metadata still persists intentionally. |
| Room content writes | All production session/message DAO mutations are contained in `LocalCache`. The application owns one cache instance, supplies the durable preference callback, and shares one write/clear mutex. Authoritative cache writes still exclude pending delivery rows. | The retained held-history failure and four-case after-fix suite use real Room/DataStore. This is a logical persistence/privacy guarantee, not forensic secure erasure. |
| Event/HTTP ordering | The send path waits for a current ready SSE generation and rechecks it immediately before the prompt POST. HTTP history reconciliation preserves newer live text and exact pending identities. Structural/terminal events, not each token, schedule full-history reconciliation. | Review confirms the existing mechanisms; current-source device results and optimized release/network measurements are separate acceptance requirements. |

## Three demonstrated post-checkpoint4 defects

1. **Paused recovery-ledger write:** `phase3-storage-disable-before-1` restores prompt text after disable-and-clear. Fixed by the final DataStore preference check in `Settings.delivery()`.
2. **New-session next-draft migration:** `phase3-storage-migration-before-1` persists a newer draft after storage is off. Fixed by the guarded `Settings.writeDraft()` used by `SettingsSendPersistence`.
3. **In-flight history response:** `phase3-history-storage-before-3` restores Room message text after disable-and-clear has finished. Fixed at the cache boundary, rather than relying on the preference captured before the HTTP request.

The Room guarantee has two orderings: a write that already holds the mutex completes before clear; a late write must acquire that mutex and read the durable preference again. The preference write and Room transaction are **not** a single cross-database transaction. Tests assert emptiness after clear completes, not that a pre-admitted write can never occur during the disable operation.

## First Room after-fix result

`phase3-history-storage-device-1`: **4 tests, 4 passed, zero failures/errors/skips**:

- Already-in-flight held history cannot restore durable text after disable-and-clear, while the two currently displayed server messages remain visible.
- Late session/message writes are rejected for both the original and a second profile scope when storage is disabled.
- Re-enabling storage allows a fresh authoritative refresh to cache again.
- Clear waits for an already-admitted write and leaves no message rows afterward.

The original held-response test issues no prompt POSTs and requires no live event subscription. Test cleanup changes only the isolated debug installation, clears its test Room cache, and restores its cache preference. It never clears production `app.lattice` data.

## Fixture and harness evidence

`tools/fixture_server.py` adds test-only one-shot held snapshots, explicit release and a pending count. Reset invalidates/drops old held responses. Six fixture unit tests pass, including concurrent control/read progress and reset invalidation.

Retain both unsuccessful harness attempts:

- `phase3-history-storage-before-1`: no Gradle/test execution; the sibling `<prefix>-source.json` collided with the fresh-prefix guard. Per-run records now use `.test-runtime/phase3-source-records/<prefix>.json`.
- `phase3-history-storage-before-2`: instrumentation compilation failed on the test-only `true.j()` call; no test XML. It was corrected to `JsonPrimitive(true)` before the genuine before3 defect reproduction.

Neither is a production failure or an additional execution of the held-history assertion. `phase3-history-storage-independent-verification-1.json` independently parses before3 and the first after-fix XML and verifies all 42/48/181/575 historical checkpoint hashes.

`phase3-send-storage-device-1` separately retains five cases with one over-strict assertion failure: `expected:<[]> but was:<[Submitted · syncing…]>`. An exact acknowledgment is already known while the authoritative snapshot may still be pending; the corrected test accepts blank or confirming but never uncertain delivery, and retains exact ID/stable key/one POST checks. Run2 passes 5/5 and the strengthened runs3/4 pass 8/8. This is a harness expectation correction, not a fourth demonstrated production privacy defect.

## Completed current-source regression batch

`phase3-post-storage-batch-1.json` contains 12 sequential completed runs. `phase3-post-storage-independent-verification-1.json`, generated by the read-only `tools/verify-phase3-post-storage.py`, independently verifies all before/after/current source-map entries, non-overlapping recorded times, case names and XML counts without replaying tests:

- Fixture: **6 passed**.
- Fresh JVM: **148 tests across 21 suites, 136 passed, 12 opt-in real-engine skips, zero failures/errors**; all 49 Gradle tasks executed, including lint and Android-test compilation.
- Fresh debug lint: **27 warnings, zero errors**. The copied release-lint XML is older than this invocation and excluded.
- Device: **74 passed**, zero skips/failures/errors: history4, storage8, delivery7, core19, draft-commit7, full-IME composer5, full-IME dictation11, redesign4, sidebar5 and preferences4.
- All runs match the same **101 selected source/configuration files**, before and after, and the current files at verification. This is not complete release-source provenance or retroactive attestation for older runs.
- All 41 current-source images were visually reviewed in seven contact sheets: core16, composer3, dictation10, sidebar3 and preferences9. Full-IME keyboard top1848 px exceeds composer bottom1800 px throughout idle/listening/transcribing/editable scenes. Synthetic sidebar component captures and static visual review do not establish reference-motion fidelity.
- All 11 synthetic speech summaries record zero automatic sends, inactive services and zero callback errors. No audio recognition acceptance follows. Full-IME runner completion includes exact finally-restoration checks; a separate locked read-only snapshot matches both saved originals (1/0) and the unchanged default Google recognizer.

The current preferences timing output contains **one send with five incremental reports**, not five samples. Final feedback-state latency0.248292 ms, optimistic draw14.782167 ms and received-to-draw P9534.473542 ms over21 coalesced draw observations are synthetic/debug diagnostics. Draw submission is not physical presentation and does not cover every event or offscreen content. Earlier 85.6/97.2 ms P95 observations remain historical evidence; no matched optimized-release improvement is established.

## Remaining limits

This review is scoped to the composer send/recovery/draft/history paths and their profile ownership; it is not a blanket audit of every command, regeneration, branching or server implementation. Deleting cached rows does not promise encrypted message storage, WAL-page zeroization or forensic secure erasure. Explicit clear while caching remains enabled does not prohibit later fresh server reads from being cached. Server histories and settings needed for connectivity remain server-owned or intentionally persisted.

The completed batch and scoped review support the stated regression boundaries only. Genuine microphone/transcription, optimized release, matched after-measurements, integrated reference motion comparison and exact tested artifact packaging remain open. No Phase 3 latency improvement, production-ready/reference-accurate acceptance, physical/TalkBack/OEM/120 Hz coverage or strict APK payload reproduction is established.
