# Lattice 1.0 verification

Scope: version name **1.0**, version code **10**, main package `app.lattice`.
The release APK is optimized, resource-shrunk, non-debuggable and signed with
the existing local-development identity. It is not a store publication.

## Build checks

Final command, with JDK 21 and `LATTICE_LIVE_TESTS=1`:

```sh
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest \
  :app:lintDebug :app:lintRelease :app:assembleDebug \
  :app:assembleRelease :app:assembleDebugAndroidTest --console=plain
python3 tools/test-package-delivery.py
```

- Each JVM configuration: **35 suites, 236 cases, 231 passed, five skipped,
  zero failures/errors**. The five skipped cases require opt-in inference/input
  tests; they are listed explicitly in `tests/jvm-skips.json`.
- Debug/release lint: **zero errors/fatal issues, 38 warnings each**. Warning
  categories and report hashes are retained in `tests/jvm-lint.json`.
- Packaging-tool tests: **nine passed**, in `tests/packaging-tests.json`.
- `release/apk-inspection.json` records actual APK versions, SHA-256 hashes,
  signatures, 16 KiB alignment checks, baseline assets, and the release mapping.
  The R8 mapping identifier is checked against the packaged release DEX.
- `packaging/build-inputs.json` seals source, build, test and tool inputs;
  documentation is excluded from that aggregate to avoid self-hashing.

## Emulator evidence

`tests/device-tests.json` and the accompanying final instrumentation transcripts
record fresh execution against the final **1.0-debug** APK, not historical APKs.
The fixed refresh tests are also run independently before the complete regression
suite. Counts and results are taken from runner output, not just ADB exit status.

The selected regression suites exercise Chat/Work policy and remembered approval
behavior, tool-catalog filtering, silent deletion reconciliation, synchronization,
attachment ownership, and picker lifecycle. Camera tests exercise in-app preview,
permission denial/grant, rotation/activity recreation, immediate attachment,
JPEG decoding, cancellation and stale-draft rejection. They assert the debug
package and use the isolated fixture on port 4103, not a production backend.

Screenshots in `screenshots/` come from these final synthetic debug runs. The
camera's original permission grant and user-set/user-fixed flags are restored
after its ordered tests. Public emulator configuration is recorded in
`tests/device.json`.

## Failures retained, not hidden

`tests/attempts.json` records earlier attempts and their disposition. Raw build
logs remain under `app/build/reports/validation/release-1.0/` locally.

1. The first JVM run failed because the active-session test required both
   parallel GET requests to reach the mock server. The details request can be
   cancelled after the active-session rejection. The corrected test uses a
   mismatched policy and verifies rejection plus expected GET-only traffic;
   production policy code was not changed for that test correction.
2. The first emulator regression run passed 46 of 47 cases and exposed explicit
   refresh overlapping a silent deletion read. The handoff now sets both progress
   flags and preserves them through the queued replacement read. A deterministic
   held-read regression was added, and both APKs were rebuilt afterward.

The first failed emulator transcript is retained separately as
`tests/regression-first-attempt.txt`. It is not counted as final acceptance.

3. On the final rebuilt binaries, all 48 selected regressions passed. The camera
   suite initially passed capture and stale-draft checks but failed to find its
   expected permission-denial dialog control. A camera-only retry reset the
   debug package's CAMERA user-set/user-fixed flags without clearing app data;
   all three camera tests then passed on the same binaries. The prior grant and
   flags were restored. Both transcripts and `tests/camera-retry.json` are kept;
   no production code was changed for this retry.

## Packaging and installation boundary

The archives and base validation are sealed **before** the main-app update.
`packaging/preflight.json` records the installed 0.9.0/code-9 package identity
and SHA-256 hashes of all **69 historical delivery files**.

After independent archive verification, install the packaged release using:

```sh
adb -s emulator-5554 install -r delivery/1.0/lattice-1.0-release.apk
```

The separate `delivery/1.0/lattice-1.0-archive-verification.json` and
`delivery/1.0/lattice-1.0-installation.json` receipts record archive checks and
the subsequent installation/launch result. Supplemental receipt checksums are
separate so the sealed archives and original manifest do not need rewriting.
The install receipt checks version/code, installed APK hash, UID and first-install
continuity, and launch/process state. It is the authority for the final install
status; a pre-install validation file is not itself proof of installation.

No uninstall, app-data clear, signing-key replacement, commit or push is part of
this release workflow. This checkout has no root `.git`, so repository status
cannot be independently established with Git.

## Limitations

- Local-development signing, not a store release or production signing identity.
- Debug synthetic UI tests plus release JVM/lint are not complete optimized-DEX
  feature acceptance. The final main-release launch is only a smoke check.
- No new real-server inference, physical/OEM device, lower-API, accessibility or
  standard-/large-text visual acceptance run is claimed by this release record.
- Emulator camera results do not establish physical optics or process-death
  restoration. Upload-directory/`sandbox:` real-server compatibility is unverified.
- UID/first-install continuity is not a byte-for-byte audit of private app data.
