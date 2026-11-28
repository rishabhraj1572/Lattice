# Lattice 1.0

Android package `app.lattice`, version code **10**; Android API 28 or newer.
Locally development-signed release APK, with R8 optimization and resource
shrinking enabled. This is not a store publication or production signing key.

## Changes

- Tool instructions and catalogs stay out of Chat and Work answers, activity
  details, find results, generated-file extraction, and copy/share output. Raw
  messages remain available internally for synchronization and caching.
- Background history updates reconcile conversations deleted elsewhere without
  flashing loading indicators, including when the final history row disappears.
  Explicit refresh, search, initial loading, and pagination retain their feedback.
  An explicit pull that overlaps a silent update keeps its progress indicator
  through the coalesced replacement read.
- The in-app camera attaches a successful capture immediately, without a separate
  confirmation screen. Draft ownership checks reject stale captures.
- Chat asks for tool approval and remembers affirmative decisions for the
  server-defined matching request patterns. Work allows tools without approval
  prompts. Session policy version 2 is verified before sending; older policies
  migrate on the next send. Unsupported servers continue to fail closed.
- Includes the earlier streaming reveal, Markdown file cards, and in-app document
  previews. Existing conversation data is not intentionally cleared or reset.

The release validation also corrects a timing-dependent active-session test:
the parallel details GET can be cancelled before reaching the server. The test
now exercises a mismatched policy, checks the active-session rejection, and
permits only the expected GET requests; production policy code is unchanged by
this test correction.

## Install safely

```sh
adb -s emulator-5554 install -r delivery/1.0/lattice-1.0-release.apk
```

Use the release APK to update `app.lattice` in place. The debug APK has the
separate package `app.lattice.debug`. Retain the existing signing identity; stop
on a signature mismatch or downgrade rather than uninstalling or clearing data.

## Verification and delivery

- [Scoped validation and limitations](verification/release-1.0/README.md).
- `delivery/1.0/` contains release/debug APKs, the exact release R8 mapping,
  allowlisted source, scoped evidence, release notes, validation, and checksums.
- The sealed archives describe pre-install verification. The separate
  `lattice-1.0-installation.json` receipt records the packaged APK's installation,
  version/hash checks, install-identity continuity, and launch result afterward.
- Historical deliveries, including `delivery/phase9/`, are preserved unchanged.

## Remaining limitations

Synthetic debug UI tests and release JVM/lint checks are not complete acceptance
of every optimized-release feature. Emulator camera evidence does not measure
physical optics or process-death restoration. No new physical-device, OEM,
lower-API, accessibility, or real-server end-to-end acceptance is claimed.
Real-server upload-directory/`sandbox:` compatibility remains unverified.
UID and first-install continuity are not a byte-for-byte private-data audit.
