# Lattice 0.9.0 — Phase 9 verification

Locally development-signed engineering preview, package `app.lattice`, version
code 9. Source changes are intentionally uncommitted and unpushed. Release
artifacts are append-only under `delivery/phase9/`; the 58 historical delivery
files are hashed before packaging and checked again by the package verifier.

## Scope and safety

- Slower frame-paced assistant text reveal, including large bursts; prior content
  and replacement behavior remain immediate.
- Generated `.md` links open a bounded in-app Markdown preview. Strict UTF-8,
  NUL, byte, character and newline limits are covered by tests.
- The assistant message-row Share button is absent; overflow **Share text** is
  retained.
- No backend, authentication, PDF recognition, attachment-payload or normal
  conversation-retention changes were made.
- Synthetic tests update only `app.lattice.debug` and its test package. They use
  local MockWebServer fixtures and do not launch the authenticated main app.
  No production credentials or private app data were read; no uninstall or data
  clear was performed.

## Results

The final debug and release JVM runs each discovered 225 tests: **213 passed, 12
skipped, zero failures or errors**. The skipped tests are opt-in live-server
tests, not synthetic feature passes. Debug lint reported 38 warnings and release
lint 26 warnings; both had zero errors/fatal findings.

The final full synthetic emulator run passed **45/45**, with zero failures or
skips, against the recorded debug and Android-test APK hashes. It checks the
streaming, share-action and Markdown preview regressions alongside existing
synthetic UI/file suites. All 58 historical delivery files remained unchanged.
An earlier exploratory run exposed a stale debug/test APK pairing and a
transient PPTX retry timeout; the rebuilt final run passed completely. Those
runtime logs are intentionally excluded from release archives.

Both product APKs and the Android-test APK passed signature verification and
16 KiB alignment checks. The release is non-debuggable, includes nonempty
baseline profile assets, and retains the installed package's local development
certificate. Exact build hashes and inspection details are in
`release/apk-inspection.json` and `validation.json`.

## Installation gate and continuity

The main package stayed at 0.8.0 during validation and packaging. The only
permitted production-package action is the later in-place update:

```sh
adb -s emulator-5554 install -r delivery/phase9/lattice-0.9.0-release.apk
```

No uninstall or clear-data fallback is allowed. After independent archive
verification, `delivery/phase9/lattice-0.9.0-installation.json` records the
installed version, APK hash, UID and first-install time. UID/first-install
continuity demonstrates an in-place update; it is not a byte-for-byte audit of
private databases or app settings.

## Evidence and limits

`screenshots/markdown-preview.png` is captured from the synthetic preview. The
device was an Android 16/API 36 arm64 emulator with 16 KiB pages, 1280 × 2856
display and 480 density. This is not physical/OEM device acceptance, live-server
compatibility, optimized-DEX feature acceptance, or a store-signing result.
Markdown is a bounded plain-document preview, not an HTML/WebView execution
surface. Other unverified areas include real-server file reads, third-party
viewers, lower API/OEM devices, and long-session performance.

`packaging/build-inputs.json` freezes the build/source/test/tool inputs without
self-hashing documentation. `packaging/historical-delivery-sha256.json` freezes
the prior 58 delivery files. `tools/verify-phase9-delivery.py` independently
checks archive membership and contents, checksums, APK metadata/signatures/
alignment, tested APK hashes, source-input hashes, and historical deliveries.
Post-package archive and installation receipts remain outside the immutable
archives to avoid self-hash cycles.
