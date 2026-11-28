# Lattice 0.8.0 — Phase 8 verification

Locally development-signed engineering preview, package `app.lattice`, code 8.
This is bounded synthetic verification, not a store, real-server, physical-device
or optimized-DEX feature acceptance certificate. Source remains uncommitted and
unpushed. No historical deliveries have been replaced.

## Safety and scope

- Tests update only `app.lattice.debug` and its test package in place, launching
  synthetic ComponentActivity content rather than the main authenticated app.
  Network fixtures are in-process loopback MockWebServer instances.
- No uninstall, data clear, saved-profile export, production-credential read,
  normal-conversation deletion, real-server upload or backend change is used.
  PDF model recognition and outgoing attachment payloads are unchanged.
- The main package remains 0.7.0 until archive verification succeeds. Installation
  is then `adb -s emulator-5554 install -r` with the retained signing identity.
  Package version, APK hash, UID and first-install time are checked, without
  launching its authenticated UI or inspecting private databases/settings.
- All 45 historical delivery hashes, including Phase 5 and Phase 7, are frozen
  in `packaging/historical-delivery-sha256.json` and rechecked after installation.
  Private keys, credentials, local.properties, runtime logs, engine data and
  build caches are excluded from the source/evidence archives.

## Verified builds

Debug build 5 and release build 2 both pass their JVM and lint tasks. Each variant
discovers 216 JVM tests across 34 suites: **204 passed, 12 skipped, zero failures
or errors**. The skipped cases are opt-in live-server suites, not synthetic
feature passes; `tests/jvm-skips.json` lists them. Debug lint has 37 warnings;
release lint has 25 warnings; neither has an error or fatal finding.

The test-only build 6 refreshes the Android test APK after the exact multi-line
user-message selector correction. See `tests/test-apk.json`. Both product APKs
pass `apksigner verify` and 16 KiB ZIP alignment. The release is non-debuggable,
retains certificate SHA-256
`d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91`, and
contains nonempty baseline profile assets. Exact hashes/sizes are recorded in
`release/apk-inspection.json`.

## Device acceptance

Final targeted run 5 passed **15/15** tests; the final full synthetic run passed
**39/39**, with zero failures or skips. Both used the exact debug and test APK
hashes recorded in `tests/targeted-device.json` and `tests/full-device.json`.
All 45 historical delivery files remained unchanged. Failed attempts remain in
`tests/retained-failures/`; none are presented as passing runs. The full passing
run includes the new accessibility-jump ownership regression.

Covered production composables and policies include:

- Declared-order PPTX paragraphs and embedded images, unsupported-file errors,
  explicit retry, cleanup/cancellation, parser limits and no external fetches.
- PDF rendering/retry, large files, exact downloads, staged writes, redirect
  refusal, truncated-body handling and exact-origin credential isolation.
- Progressive reveal/gradient pixel changes, immediate initial history,
  replacement/resynchronization rules, cached-chat shimmer suppression, empty
  loading skeletons and extended top-fade pixel checks.
- Tail-follow between network packets, settled reader-position retention,
  manual/explicit bottom resumption and accessibility-style index jumps.
- Authenticated galleries with 1, 2, 3, 4, 7, 10 and 100 images, lazy composition,
  right-aligned partial rows and last-image viewer opening.

## Evidence and packaging

`tests/device.json` records the Android 16/API 36, arm64, 16 KiB-page emulator,
1280 × 2856 at density 480. Screenshots are synthetic feature evidence, not
latency samples, private-app screenshots or full-screen layout certification.
`screenshots/stream-fading.png` and `stream-settled.png` show the same text before
and after alpha settles; pixel assertions establish the difference.

`packaging/build-inputs.json` freezes 197 source/test/tool/build files without
self-hashing the documentation. The append-only delivery is
`delivery/phase8/lattice-0.8.0-*`. `tools/verify-phase8-delivery.py` independently
checks exact archive membership/content/CRC, tested APK hashes, source inputs,
historical hashes and the acceptance receipt. Post-package archive verification
and installation receipts live **outside** the immutable archives, under
`delivery/phase8/`, avoiding self-hash cycles and retrospective evidence edits.
Their names are `lattice-0.8.0-archive-verification.json` and
`lattice-0.8.0-installation.json`; the latter is created only after an in-place
installation and package-continuity verification. This pre-package report does
not claim those later operations have already happened.

## Limits and unverified areas

PPTX is a bounded OOXML text/bitmap preview, not a PowerPoint layout engine.
See [release notes](../../RELEASE_0.8.0.md) and [checklist](../../PHASE8_CHECKLIST.md)
for budgets and omissions. Real-server upload-directory/`sandbox:` reads remain
unverified. Real document providers, third-party legacy PPT viewers, physical/OEM
and lower-API devices, full accessibility acceptance, performance/long-session
memory and optimized-DEX feature behaviour are not established by these tests.
Earlier intermittent PDF render/retry timeouts remain unexplained by later
passes. UID/first-install continuity demonstrates an in-place update, not a
byte-for-byte audit of private authentication/settings/history.
