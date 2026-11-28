# Lattice 0.8.0 — in-app slides and progressive responses

Android package `app.lattice`, version code **8**; API 28 or newer.
Locally development-signed engineering preview, not a store publication.

## Changes

- In-app `.pptx` preview: slide-order text and embedded bitmap images, without
  requiring an office app. PDF preview remains in-app. Legacy `.ppt` needs an
  external viewer or conversion to `.pptx`.
- Frame-paced assistant text with a trailing gradient fade-in. Existing history,
  replacements and large resynchronizations are immediate; appended live text
  animates, and reduced motion disables the effect. Copy/share still use the
  authoritative complete message, not the presentation buffer.
- Cached chats display without a shimmer while refreshing silently. Genuinely
  empty initial loads retain the loading skeleton.
- Extended opaque/gradient top fade through the floating Chat/Work controls.
  Initial content starts below it; progressive growth follows the tail only
  while the reader is following latest.
- Nested Markdown links inside bold retain their labels and link actions,
  including the reported GitHub-account sentence.
- Includes the earlier disk-streamed downloads and clickable document-link
  follow-up, unlike the historical `delivery/phase7/` APK.

**Unchanged:** PDF model recognition, outgoing attachment payloads, backend,
authentication, normal-conversation retention and upload limits.

## Install safely

```sh
adb -s emulator-5554 install -r delivery/phase8/lattice-0.8.0-release.apk
```

Retain the original signing identity. Stop on a signature mismatch or downgrade;
never uninstall or clear data as a workaround. Keep the exact R8 mapping with the
APK. Release APK, isolated debug APK, source, evidence, notes, validation and
checksums are separate from all historical deliveries.

## Validation

Final synthetic emulator acceptance: **39/39 passed**, plus **15/15** targeted
tests. Each debug/release JVM run: 204 passed, 12 opt-in live tests skipped, zero
failures/errors. Lint has warnings but no errors. Signature, 16 KiB alignment,
release baseline assets and all 45 historical delivery hashes were checked.
Exact evidence is under `docs/verification/phase8-0.8.0/`. Post-package archive
and main-installation receipts are separate JSON files in `delivery/phase8/`.

## Limitations

This is a simplified PPTX preview, not PowerPoint layout fidelity. Masters,
themes, chart/SmartArt rendering, animations, audio/video, OLE objects, linked
media and unsupported image formats can differ or be omitted. Text is shown in
XML order within each slide, not reconstructed visual reading order. Strict
OOXML/encrypted/invalid or excessively complex presentations may not preview.
No external relationships are fetched and no slide content executes. ZIP/XML,
slide/text/image resource budgets bound parsing; these are preview limits, not
download or outgoing-attachment limits.

Preview text is limited to 16,000 characters/paragraph, 64,000 characters and
512 nonempty paragraphs/slide, and 500,000 characters/deck. Slides have at most
24 embedded images; individual images are decoded lazily as they enter view.

Synthetic debug feature tests and release-variant JVM tests do not establish
optimized-DEX feature acceptance. Real-server upload-directory/`sandbox:` reads,
real document providers, third-party legacy viewers, physical/OEM/lower-API and
accessibility acceptance remain unverified. See [Phase 8 verification](PHASE8_CHECKLIST.md).
