# Phase 9 — 0.9.0 verification

Source changes remain uncommitted and unpushed. The 0.9.0 delivery is append-only
under `delivery/phase9/`; all 58 pre-existing delivery files are protected by
`.test-runtime/phase9-before.json` and `docs/verification/phase9-0.9.0/packaging/historical-delivery-sha256.json`.

## Scope and boundaries

- Slower frame-paced progressive response reveal, with a deterministic large
  burst regression test.
- Generated `.md` links become file cards and use the existing scoped file-read
  path. In-app rendering rejects files over 256 KiB, malformed UTF-8, NUL bytes,
  more than 100,000 characters, or 5,000 or more newline characters.
- The visible assistant message-row Share button is removed. Overflow **Share
  text** remains.
- No changes to PDF recognition, attachment payloads, authentication, backend,
  or conversation retention.

## Validation status

This record is finalized after successful tests and builds. See
`verification/phase9-0.9.0/README.md` and `validation.json` for the exact device,
JVM, lint, APK, packaging, and continuity receipts. No production credentials,
private app data, real server, or main-app UI are used for feature validation.

Debug/test APK updates are in place only. Release installation is held until the
independent archive verifier passes. The final update uses `adb install -r`; no
uninstall or data clear is permitted. UID and first-install continuity establish
package continuity, not a byte-for-byte private-data audit.

## Post-package receipts

- `delivery/phase9/lattice-0.9.0-archive-verification.json` records exact archive
  membership/content/CRC, tested APK hashes, source-input and historic-delivery
  checks.
- `delivery/phase9/lattice-0.9.0-installation.json` records package version,
  installed APK hash, UID and first-install continuity after the in-place update.

These receipts are outside immutable archives and must not be inserted into the
packaged evidence after sealing.

## Reproduce

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline
python3 tools/run-phase7-tests.py phase7-phase9-fresh-run
./gradlew :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease --offline
python3 tools/test-package-delivery.py
python3 tools/package-delivery.py
python3 tools/verify-phase9-delivery.py
```

Packaging is append-only and refuses to overwrite an existing version. Keep all
historical deliveries unchanged.
