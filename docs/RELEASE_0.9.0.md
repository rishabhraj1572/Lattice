# Lattice 0.9.0 — smoother streaming and Markdown previews

Android package `app.lattice`, version code **9**; API 28 or newer. Locally
development-signed engineering preview, not a store publication.

## Changes

- Assistant text arrives with a slower, frame-paced reveal, including large
  bursts; settled history and replacement behavior remain immediate.
- Generated Markdown (`.md`) links appear as file cards with bounded, in-app
  previews. Markdown is rendered as plain document content; malformed UTF-8,
  NUL bytes, oversized files, and excessive text/line counts are rejected.
- Removes the inline assistant message-row Share button. The overflow menu's
  separate **Share text** action remains available.

**Unchanged:** PDF model recognition, outgoing attachment payloads, backend,
authentication, normal-conversation retention, and upload limits.

## Install safely

```sh
adb -s emulator-5554 install -r delivery/phase9/lattice-0.9.0-release.apk
```

Retain the original signing identity. Stop on a signature mismatch or downgrade;
never uninstall or clear data as a workaround. Keep the exact R8 mapping with the
APK. Release APK, isolated debug APK, source, evidence, notes, validation and
checksums are separate from all historical deliveries.

## Validation

Synthetic emulator, JVM, lint, signature, alignment, package continuity and
archive results are recorded under `docs/verification/phase9-0.9.0/` and in the
separate post-package receipts in `delivery/phase9/`.

## Markdown preview limits

The local preview is limited to 256 KiB, 100,000 decoded UTF-16 characters and
fewer than 5,000 newline characters. UTF-8 decoding is strict; NUL-containing
documents are rejected. This is a bounded Markdown rendering, not a general
HTML/webview execution surface.

## Limitations

The release is a development-signed engineering preview, not a store build.
Matching-source synthetic debug tests and release JVM/lint checks do not establish
optimized-DEX feature acceptance, real-server compatibility, or physical/OEM
device acceptance. See [Phase 9 verification](PHASE9_CHECKLIST.md) for exact
results and known limitations.
