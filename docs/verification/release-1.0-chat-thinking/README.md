# Lattice 1.0 — clean Chat activity verification

Scope: the Chat-only Thinking presentation update, with package `app.lattice`,
version name **1.0**, version code **10**, and the existing local-development
release signing identity retained. Earlier release evidence remains historical;
this folder describes only checks performed for the current update.

## Implementation and regression coverage

Only `ActivityCards.kt` and `LatticeApp.kt` change in production. Chat renders
ordered reasoning/tool activity under one default-collapsed Thinking row, omits
tool-only assistant rows and their gaps, and retains the final answer and
response-level errors outside the group. Work still renders its inline tool
timeline. The search jump's row count uses the same visibility condition as the
conversation list.

`ChatThinkingUiTest` exercises the production conversation composables with
synthetic state: six-tool grouping and spacing, live progress and failed tools,
saved expansion state, unchanged Work tool placement, input/retry boundaries,
visible response errors, truthful timing labels, and search after hidden rows.
A JVM regression checks ordered grouping without mutating tool payloads or the
final answer. Data/storage, transport, history reconciliation, camera, approval
policy, filtering, app identity, signing, and icon source files are unchanged.

## Build and package checks

The authoritative build is `build/search-safe-build-result.json`, with the
complete Gradle transcript beside it. It runs debug/release JVM tests,
debug/release lint, debug/release assembly, and debug instrumentation assembly.

- Each JVM variant: **237 tests**, **224 passed**, **13 skipped**, no failures or
  errors. Skipped tests are not counted as passes.
- Each lint variant: **0 errors**, **38 warnings**. This is not a warning-free
  release.
- Release: non-debuggable, R8-optimized/resource-shrunk APK; signature and 16 KiB
  alignment verified; exact mapping ID found in the packaged DEX.
- Packaged icon is byte-identical to the prior icon-refresh vector, with a white
  background and black mark; baseline profile assets remain present.
- Release signing certificate SHA-256:
  `d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91`.

Exact artifact hashes, metadata, source-input hashes, and raw verifier output are
in `packaging/`. The preflight records all **91** existing delivery-file hashes;
those files are verified unchanged, not overwritten.

## Device runs and retained unsuccessful attempts

All instrumentation uses the isolated `app.lattice.debug` UID, synthetic state
or loopback MockWebServer fixtures, and no saved production profile. APKs are
updated in place with `install -r -t`, never uninstalled or cleared.

The authoritative final run is `tests/synthetic-ui-final/summary.json`; its
APK hashes identify the exact tested build. **All 53 tests passed**, including
all eight Thinking regressions, with zero failures or skips. Both previously
timed-out preview tests passed in this final complete run. No file-preview
production code, test implementation, or timeout was changed. Earlier attempts are retained, not
substituted for final acceptance:

- Attempt 1: **51/52 passed**. The existing PDF render/close cleanup test timed
  out after 8 seconds. All seven then-present Thinking tests passed.
- The PDF test passed unchanged in an isolated retry using those same installed
  APKs; no preview implementation or timeout was changed.
- Attempt 2: **51/52 passed**. A different existing PPTX retry test timed out
  after 8 seconds. That run used the earlier APKs. The search-row correction and
  eighth Thinking test were added while it ran; its scope-correction receipt
  makes this distinction explicit.
- These early preview timeouts are not diagnosed as a production defect or
  silently treated as passes. Their full instrumentation output is retained.

## Visual checks

The synthetic screenshots show a clean collapsed Chat row, all six tools nested
inside the expanded row, a final answer visible after a failed tool is hidden,
and Work's unchanged inline tool timeline. These are debug-composable screenshots,
not screenshots of a real backend or optimized-release feature acceptance.

## Delivery and acceptance limits

The new delivery is `delivery/1.0-chat-thinking/`. Its source archive contains
complete application/test/build/tool source, top-level Markdown documentation,
and this current verification scope. Historical screenshot/evidence trees are
not duplicated; they remain in earlier deliveries and the working tree. Local
signing keys, credentials, `local.properties`, runtime data, research dumps,
build caches, and private databases are excluded.

The first packaging attempt was rejected because the generic source filter
also excluded copied reports under this scope's `build/` directory. The final
archives explicitly include that current evidence directory, not actual build
caches. `packaging/archive-attempt-1-scope-failure.json` records the caught issue;
the rejected package is retained only in runtime reports and was not installed.

The core package validation is sealed before production installation. A separate
`lattice-1.0-installation.json` records installation, installed APK hash, retained
UID/first-install time, and optimized-release launch smoke testing. That receipt
does not claim byte-for-byte private-data preservation or full optimized-release
feature acceptance. No real-server conversation is sent for acceptance, and no
new physical-device, lower-API, OEM, or comprehensive accessibility acceptance
is claimed. No commit or push is performed.
