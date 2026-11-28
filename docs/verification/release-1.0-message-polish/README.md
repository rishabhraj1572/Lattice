# Lattice 1.0 — message-polish verification

Date: 28 November 2026. Status: passed with the limitations below.

This is a fresh engineering-preview delivery for the response pulse, reference-led user bubbles, and installation-local unread dots. It does not replace or rewrite any historical delivery. The production package remains `app.lattice`, version name `1.0`, version code `10`, signed with the existing local-development identity.

## Delivered behavior

- Only the pre-response busy placeholder becomes one blue circle. It grows and shrinks with reverse repetition, a 650 ms tween per direction, `FastOutSlowInEasing`, and scale 0.55–1.0. Maximum diameter is 18 dp within a 24 dp canvas. There is no accompanying “Processing…” label or response skeleton.
- Existing history/message-fetch skeletons and the active Thinking/response-activity presentation remain in place. Thinking takes over from the pulse when response activity exists.
- User bubbles use light fill/text `#ECF2FE` / `#171717`, and dark fill/text `#020562` / `#F2F4FF`. Pulse colors are `#3566EF` in light mode and `#9AB8FF` in dark mode. Existing bubble geometry and message actions are preserved.
- History rows show an 8 dp `#3566EF` dot for unread incoming replies on this installation only. The dot is independent of the existing approval/running indicator; approval retains precedence over running on the same row.
- Existing history is initially adopted without dots. Subsequent assistant text, file, and error replies can become unread; own sends, tool/reasoning-only activity, and configuration rows do not qualify.
- Local acknowledgement requires foreground/resumed, unobscured display at the conversation tail while loading/execution is idle. It clears only matching pending reply fingerprints, not a newer racing revision. Opening a conversation alone does not clear its dot.
- The scoped local ledger contains identifiers, timestamps/flags, and SHA-256 fingerprints, not plaintext replies. It uses `LocalCache.scope(profile)` and `deviceReads.$scope` preferences. Application-scoped serialized writes survive ViewModel recreation. No server-side read-receipt request was added.

## Verification results

| Check | Result | Evidence |
| --- | --- | --- |
| Debug JVM tests | 36 suites, 251 cases: 238 passed, 13 skipped; no failures/errors | `build-checks/debug-unit-xml/`, `build-checks/unit-summary.json` |
| Release JVM tests | 36 suites, 251 cases: 238 passed, 13 skipped; no failures/errors | `build-checks/release-unit-xml/`, `build-checks/unit-summary.json` |
| Debug/release lint | Each: 38 warnings, zero fatal/error findings | `build-checks/lint-results-*.xml`, `build-checks/lint-summary.json` |
| Optimized release assembly | Passed | `build-checks/` build transcripts |
| Final synthetic device suite | 72/72 passed, zero skipped | `tests/synthetic-final-attempt-4/` |
| Sync, deletion, filtering, mode policy, remembered Chat approval | 24/24 passed, zero skipped | `tests/sync-policy-attempt-1/` |
| Immediate camera attachment regression | 3/3 passed, zero skipped | `tests/camera-attempt-1/`, `fixture-camera-attempt-1/` |
| Packaging helper tests | 9/9 passed; four scoped Python tools compile | `build-checks/packaging-helper-tests.txt`, `packaging/tooling-validation.json` |
| APK identity, signing, alignment | All three APKs passed signature and 16 KiB alignment checks | `packaging/package-verification.json`, `packaging/raw/` |
| Staged release and R8 mapping | Exact tested artifact hashes; mapping ID present in staged release DEX | `packaging/staged-preinstall-verification.json` |
| Production-package in-place update | One `adb install -r` succeeded; exact staged release installed and resumed | `installation/` |
| Historical preservation | All 108 baseline delivery files unchanged | `preservation-before.json`, `packaging/source-review.json` |

The final device acceptance totals 99 checks across three non-overlapping runs. The 72-case synthetic suite includes all seven new feature UI checks, 12 isolated GET-only unread ViewModel checks, Thinking regressions, and existing file/loading/gallery checks. Fourteen local-ledger cases are included in each JVM variant. The GET-only unread fixtures reject mutations and assert zero such requests on cleanup.

The 24-case fixture regression includes all `Phase5SyncTest` methods plus Chat/Work policy enforcement, remembered affirmative Chat approval from another screen, instruction-catalog filtering in both modes, and cross-client deletion reconciliation. The three camera checks cover permission denial/grant, recreation/rotation, immediate attachment, cancellation, and rejection of stale results after navigation. Camera permission preparation affected `app.lattice.debug` only.

## Visual review

`visual-final-attempt-4/` is the authoritative final feature capture. The light/dark bubbles, pulse expansion/contraction, corrected dark history, and tail-read boundary were inspected. The dark history capture has the correct dark Surface and shows the unread dot beside an approval row, a separate running row, and an ordinary read row.

The deterministic pulse check measured exact accent-color areas of **648 → 2,188 → 648 pixels**. These are pixel-area measurements, not device-independent diameters. The test also verifies that the pulse disappears when a reply arrives and is replaced by Thinking rather than duplicating it. See `visual-final-attempt-4/pulse-pixels.json` and `packaging/visual-review.json`.

Fixture screenshots in `fixture-sync-policy-attempt-1/` and `fixture-camera-attempt-1/` are synthetic debug evidence. No screenshot of private production-package content was taken.

## Retained attempts and limitations

`build-checks/initial-build.txt` retains an unsuccessful development compile caused by an ambiguous `LocalLifecycleOwner` reference and downstream type errors. The subsequent `review-build.txt` records successful debug/release compilation and JVM checks; `lint-release-build.txt` records successful lint and optimized release assembly. The initial build is not counted as passing acceptance.

All attempts are retained, not presented as passing acceptance:

1. `feature-attempt-1`: 13/14 passed. A deletion fixture matched `/api/session/active` too broadly; the fixture was corrected.
2. `synthetic-attempt-2`: 70/72 passed. The new history test incorrectly expected both approval and running icons on one row. An existing PPTX embedded-image preview check also timed out.
3. `preview-diagnostic-attempt-3`: 8/8 passed after correcting only the new history fixture. It includes all seven feature UI tests and the previously timed-out PPTX method. Production preview code was not changed.
4. `synthetic-final-attempt-4`: the full 72/72 passed, followed by the passing 24-case sync/policy and three-case camera runs.

`visual-attempt-1/` is retained preliminary evidence, not the final dark-history rendering. Its dark-history fixture issue is superseded by `visual-final-attempt-4/`.

The 13 skipped JVM cases in each variant are live-backend/inference/contract checks; their names are recorded in `build-checks/unit-summary.json`. They are not counted as passed. Lint warnings remain recorded and were not suppressed for this change.

Feature acceptance used production composables in isolated debug instrumentation and synthetic loopback servers, not genuine backend inference. The optimized release received package/signature/mapping inspection and in-place install/resumed-launch smoke only. Physical-camera optics, release-build feature instrumentation, process-death durability, cross-device read synchronization, and reproducible-build equivalence were not established. The camera scene is the emulator's synthetic scene.

## Installation and preservation

The staged release APK SHA-256 is:

```text
dc6f79a288ebf6ba8ecfdbcf77428ecfce966554cdb8a6e444d2963d6e00c58e
```

The release certificate SHA-256 remains:

```text
d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91
```

The emulator was updated exactly once from the staged release using `adb -s emulator-5554 install -r`. There was no uninstall, data clear, or signing/version change. UID `10221` and Android's first-install timestamp `2026-11-28 03:11:36` are unchanged. The installed base APK hash matches the staged release, and `.MainActivity` resumed with a running process. Private profiles, credentials, databases, and message content were not read to prove continuity; these receipts establish package continuity, not byte-for-byte private-data inspection.

Only five pre-existing production files changed from the preservation baseline, plus the new `DeviceReadLedger.kt`. The full production diff, source review, and a 179-file post-build input inventory are in `packaging/`. No root Git repository exists, and nothing was committed or pushed.

## Delivery and integrity verification

Delivery folder: `delivery/1.0-message-polish/`. Prefix: `lattice-1.0-message-polish-`.

Artifacts are `release.apk`, `debug.apk`, `android-test.apk`, `release-mapping.txt`, `release-notes.md`, `validation.json`, `source.zip`, and `evidence.zip`, accompanied by `SHA256SUMS.txt` and `manifest.json`.

`tools/package-message-polish.py stage` creates a new destination and copies only the verified APKs/mapping. `seal` requires the successful installation receipt and final validation, then creates the source/evidence archives. It refuses an existing sealed or unknown delivery. Signing keys, local SDK/signing configuration, runtime data, build caches, research, nested deliveries, and APKs are excluded from the source archive.

After sealing, run `python3 tools/verify-message-polish.py archive`. The independent verifier checks exact archive membership/content/CRC, exclusions, checksums, APK identity/signatures/alignment, tested hashes, mapping hash, build-input inventory, historical files, and the install-continuity record. Its final receipt is deliberately outside the sealed archives at `.test-runtime/message-polish-archive-verification.json`, avoiding a self-hash cycle. A private-key-block scan is performed; production credentials were not read for a credential scan.
