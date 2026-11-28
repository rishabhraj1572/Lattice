# Lattice 0.7.0 — Phase 7

This describes the unchanged historical package in `delivery/phase7/`, not the
newer download/loading/fade source follow-up. That follow-up removes the document
read cap and adds narrow upload-path handling; it is **not included in this APK**.
See [current-source scope and verification](PHASE7_CHECKLIST.md).

Android package `app.lattice`, version code **7**. This is a locally
development-signed engineering preview, not a Play Store publication or a claim
of full production acceptance. Android API 28 or newer is required.

## Changes

- Right-aligned user attachment/photo galleries, including incomplete rows.
- Correct Markdown table delimiters, shared column widths and text alignment.
- Hat-and-glasses incognito icon for Temporary Chat.
- Reader-owned scrolling: incoming content does not pull a reader away from
  earlier messages; reaching the bottom or Jump to latest resumes following.
- Animated chat/history loading skeletons.
- Remembered attachment/dictation warning acknowledgements, with disclosures
  still accessible through Add.
- Uploaded-file/image saving, generated PDF/PPT/PPTX file cards, in-app PDF
  preview and read-only presentation-viewer handoff.

**Excluded:** model recognition of attached PDFs. Outgoing attachment payloads
and backend behaviour were not changed for PDF recognition.

## Files and installation

Release files are placed under `delivery/phase7/`, separately from the immutable
Phase 5 delivery. Keep the release R8 mapping with the exact APK for crash
deobfuscation. No signing keys, credentials or application data are distributed.

Use an in-place update; do not uninstall or clear app data:

```sh
adb -s emulator-5554 install -r delivery/phase7/lattice-0.7.0-release.apk
```

The existing installation must use the same signing certificate. If Android
reports a signature mismatch or a version downgrade, stop rather than removing
the installed app. The update is not a backup or a byte-for-byte preference
preservation certificate.

## Verification and limitations

The Phase 7 implementation passed 20/20 focused synthetic emulator tests before
the version-only release bump. The 0.7.0 R8/resource-shrunk release build passed
192 release-variant JVM tests with 12 explicit skips and no failures/errors.
Release lint reported zero errors and 25 warnings. Signature and 16 KiB alignment
checks passed; the signature matches the emulator's previous 0.6.0 installation.

The exact release APK was installed in place on `emulator-5554` (Pixel_9_Pro,
API-36 arm64), retaining UID 10221 and its original first-install timestamp.
MainActivity resumed and the optimized process launched without an initial fatal
exception. No uninstall, data clear, credential export, real prompt or deliberate
settings change was performed. Private app storage/credentials were not read or
byte-compared; local UI screenshots are not distributed. The settled UI showed
an existing conversation and unsent draft without submitting it. Phase 5 delivery
hashes are unchanged.

The JVM tests do not execute optimized DEX; release smoke is startup-only, not
a rerun of the 20 focused debug feature tests against release. See
`lattice-0.7.0-validation.json` in the release folder for the distributable receipt.

Release APK SHA-256:
`0a4dfa1cc7aa7222169cc3b971158e7ac2afdb0189ef5c7566630d46bcfccd2f`.

File reads are bounded to 20 MiB. Workspace files require an advertised V2 read
endpoint; unsupported `sandbox:` references are not translated into guessed
routes. Presentations need a compatible installed viewer; they are not rendered
natively. Intercepted picker/viewer tests are not acceptance of real system
document providers or third-party rendering.

Genuine backend generation/download, real spoken-audio recognition,
physical/OEM/lower-API/accessibility acceptance and public-store distribution
remain outside this release's demonstrated scope. Historical Phase 5 acceptance
limitations remain open. See [the Phase 7 checklist](PHASE7_CHECKLIST.md).
