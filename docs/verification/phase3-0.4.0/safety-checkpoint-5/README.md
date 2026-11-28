# Phase 3 storage ownership and current-source regression checkpoint

27 November 2026. **Provisional regression evidence, not release acceptance.** Checkpoints1–4 remain historical and unchanged. This checkpoint adds the three post-checkpoint4 storage privacy races, their scoped fixes, retained harness failures and the completed current-source regression batch. It does not contain a new optimized APK or establish a Phase 3 latency improvement.

## Demonstrated defects and precise fixes

| Retained before-fix run | Result | Scoped fix |
| --- | --- | --- |
| `phase3-storage-disable-before-1` | One genuine failing test | Check the latest cache preference in the final DataStore delivery transaction so a paused recovery write cannot restore prompt text after disable/clear |
| `phase3-storage-migration-before-1` | One genuine failing test | Route draft migration through the final transaction-time `Settings.writeDraft()` guard |
| `phase3-history-storage-before-3` | One genuine failing test | Admit Room writes against the durable cache preference inside the cache's write/clear mutex, including responses requested before disable |

The first Room after-fix suite passes4/4. The expanded send-storage runs3/4 each pass8/8; run4 waits for old recovery settlement before asserting profile isolation. Cache preference updates and Room writes are **not a cross-database transaction**. Clear waits for already-admitted writes; later writes must recheck admission. This is a logical content-persistence boundary, not encryption, WAL zeroization or forensic erasure. Fresh server reads may be cached after an explicit clear if caching is still enabled.

## Retained harness failures

- `phase3-send-storage-device-1`: 5 cases, 4 passed/1 failed. The test incorrectly required an empty delivery label before the exact acknowledged message's history snapshot arrived. Blank or `Submitted · syncing…` is legitimate; uncertain delivery is not. Run2 corrects the expectation without discarding exact-ID/stable-key/one-POST checks and passes5/5. This is not a fourth production privacy defect.
- `phase3-history-storage-before-1`: exit2 at the fresh-prefix guard; no Gradle or test XML. A sibling source-record filename collided with the run prefix. Its original source record is retained; no missing stdout is invented.
- `phase3-history-storage-before-2`: exit1 during test compilation on `true.j()`; no device test XML. The test-only call was corrected to `JsonPrimitive(true)` before the genuine before3 reproduction.

## Completed batch and independent verification

The 12-run `phase3-post-storage-batch-1` is finished; it was **not replayed** for verification. Its independently parsed results are:

- Fixture: **6/6 passed**.
- Fresh JVM: **148 tests /21 suites; 136 passed, 12 opt-in real-engine skips, zero failures/errors**. All49 Gradle tasks executed for JVM/lint/Android-test compilation. Skipped real-engine cases are not passing integration coverage.
- Fresh debug lint: **27 warnings, zero errors**. The copied release-lint report is older than this run and is retained only as explicitly excluded stale evidence.
- Device: **74/74 passed**, zero skips/failures/errors: history4, storage8, delivery7, core19, draft-commit7, full-IME composer5, full-IME dictation11, redesign4, sidebar5 and preferences4.
- All12 per-run before/after maps and current files match **101 selected source/configuration files**; recorded run intervals do not overlap. Device case names match those attested sources. This selected map is not complete release-source provenance.

`review/phase3-post-storage-independent-verification-1.json` records assertions, parsed cases, source boundaries, input hashes, restored settings and historical checkpoint verification. `test-totals.json` derives totals from promoted XML, including the four retained failing cases rather than hiding them. Fixture tests are log-based and listed separately; contact sheets are not extra executions.

## Reviewed current-source visual and speech evidence

All **41 captures in seven sheets** were visually reviewed: core16, composer3, dictation10, sidebar3 and preferences9. Full-IME dictation records keyboard top1848 px and composer bottom1800 px through idle/listening/transcribing/editable states. Both full-IME runners verify exact finally-restoration; an independent locked read-only snapshot matches the saved originals (`show_ime_with_hard_keyboard=1`, `stylus_handwriting_enabled=0`) and unchanged Google default recognizer.

All11 synthetic speech summaries record zero automatic sends, inactive services and zero callback errors. These use fixed SpeechRecognizer Binder callbacks and capture **no genuine audio**. Sparse synthetic sidebar scenes and static capture review do not establish real-time motion cadence, touch latency or complete reference fidelity. The unexplained historical compact attachment-menu capture remains unresolved; later clean captures do not explain its cause.

The preferences timing file is **one synthetic debug send with five incremental reports**. Final feedback-state latency0.248292 ms, optimistic draw14.782167 ms and received-to-draw P9534.473542 ms cover21 coalesced draw observations. These describe Compose draw submission, not physical presentation, every event or offscreen content. Historical85.6/97.2 ms P95 observations remain valid historical evidence. No matched optimized-release comparison follows from the new single send.

## Integrity and provenance

- `evidence/` retains original XML, selected synthetic observations/captures, Gradle logs, per-run source records and the original batch ledger. Broad logcat and app/credential stores are not promoted. Raw evidence remains under `.test-runtime/`.
- `review/` retains the reviewed image index/sheets, scoped ownership review, live checklist snapshot and independent reports.
- `source/` and `source-sha256.json` identify a **promotion-time selected source/configuration/runner snapshot**, not a release-source archive or proof of older runs' exact sources.
- `source-boundaries.json` compares each available per-run source map with that snapshot and explicitly lists historical runs without per-run attestations. It never replaces or rewrites an original record.
- `historical-checkpoints.json` revalidates42/48/181/575 hashes in checkpoints1–4.
- `SHA256.json` seals every file here except itself. It is an integrity ledger, not a release signature. Do not modify this checkpoint after sealing.

## Still open

Genuine microphone capture/transcription, isolated optimized release observation, matched after-measurements, integrated reference motion recording/comparison and exact tested APK/source packaging remain open. Production `app.lattice`/live tasks and genuine engines were not exercised by this synthetic batch. Production-ready/reference-accurate acceptance, physical/TalkBack/OEM/API/120 Hz coverage and strict APK payload reproducibility remain unestablished.
