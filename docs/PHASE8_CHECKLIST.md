# Phase 8 — 0.8.0 verification

Source changes are uncommitted and unpushed. Historical deliveries, including
`delivery/phase5/` and `delivery/phase7/`, must remain byte-identical. The initial
baseline covers all 45 existing delivery files and the installed main package in
`.test-runtime/phase8-before.json`.

## Scope and boundaries

- Simplified in-app PPTX text/images, declared slide order and visible failure /
  explicit retry. Legacy PPT retains single-file read-only viewer handoff.
- Local-only OOXML parsing: no extraction, external media, macros or DTDs. Limits:
  10,000 ZIP entries; 250 slides; 2 MiB/XML part; 32 MiB total XML reads; 100,000
  XML tokens/part; depth 128; 500,000 total text characters; 64,000 text characters
  and 512 nonempty paragraphs/slide; 16,000 characters/paragraph; 24 images/slide;
  8 MiB/image input; sampled bitmaps at most 1200 × 1600. Paragraphs and images
  are individually lazy, rather than decoding every image in a composed slide.
- Cached messages shown before draft restoration/network refresh; no cached
  shimmer. Empty initial loads and stale-load ownership stay covered.
- Extended fade: normal header is opaque through 72 dp and fades out at 120 dp;
  the list starts below it. The overlay does not own pointer input.
- Progressive live-text reveal with a 180 ms trailing glyph alpha gradient;
  initial history/replacements appear immediately. Bursts adapt their reveal
  speed; a backlog over 12,000 characters is treated as a resynchronization.
  Nonappending replacements never leak the old presentation buffer. Reduced
  motion is respected; full source remains authoritative for copy/share.
- Tail-follow tracks layout changes between packets, without reclaiming the
  position from a reader. Nested bold/link/code markup retains semantics.
- No PDF-recognition, outgoing payload, authentication or backend changes.

## Validation status

- [x] Debug build 5 and release build 2: JVM/build/lint passed. Each variant has
  216 discovered tests across 34 suites: 204 passed, 12 opt-in live tests skipped,
  no failures/errors. Debug lint: 37 warnings; release lint: 25; no errors/fatals.
- [x] Both APK signatures and 16 KiB ZIP alignment verified; release is code 8,
  non-debuggable, retains the original certificate and includes baseline assets.
- [x] Targeted run 5: 15/15 passed, no skips. Final full run: 39/39 passed, no
  skips. All 45 historical hashes unchanged; no main-app launch/install during
  tests. Failed attempts and unexplained intermittent PDF timeouts stay recorded.
- [x] Seven final synthetic screenshots, exact APK/test hashes, source-input
  freeze and packaging unit tests (9/9) are retained in
  [the verification report](verification/phase8-0.8.0/README.md).

No production data or credentials are used for feature validation. Debug/test
APKs and the main release package are updated in place only; no uninstall/data
clear is permitted. After this pre-package record is frozen, authoritative
post-package results are written separately to:

- `delivery/phase8/lattice-0.8.0-archive-verification.json` — independent exact
  archive/content/CRC/checksum/source-input and historical-integrity checks.
- `delivery/phase8/lattice-0.8.0-installation.json` — main `app.lattice` in-place
  installation result, installed hash/version, UID and first-install continuity.

These later receipts are outside the immutable archives; do not rewrite packaged
evidence to add a post-install claim. Installation is held until archive checks
pass. UID and first-install continuity do not inspect or certify private data.

## Known limitations

See [release notes](RELEASE_0.8.0.md). PPTX preview is not a PowerPoint renderer;
master/layout fidelity, linked media and unsupported image formats are omitted.
Real-server upload-directory reads remain unverified. Earlier intermittent PDF
retry timeout is not explained by later passing tests. JVM tests do not execute
optimized DEX, and matching-source debug tests do not imply optimized feature
acceptance. Unchanged UID/first-install time proves package continuity, not a
byte-for-byte audit of private authentication/settings/history.

## Reproduce

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline
python3 tools/run-phase7-tests.py phase7-phase8-fresh-run
./gradlew :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease --offline
python3 tools/test-package-delivery.py
python3 tools/package-delivery.py
python3 tools/verify-phase8-delivery.py
```

Packaging is append-only and refuses to overwrite an existing version. Use a
fresh destination/version for a new delivery, never delete historical artifacts.
