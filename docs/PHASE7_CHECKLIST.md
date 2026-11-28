# Phase 7 — scoped fixes and acceptance

**Historical 0.7.0 record.** Current 0.8.0 behaviour and verification are in
[Phase 8](PHASE8_CHECKLIST.md); it supersedes the cached-shimmer and external-only
PPTX behaviour described below. Historical delivery files remain unchanged.

Started 2026-11-28. Source changes are uncommitted and unpushed. Version 0.7.0 is a
locally signed, packaged engineering preview, not full production acceptance.
`delivery/phase5/` remains historical and must not be replaced. The unchanged
`delivery/phase7/` package predates the download/loading/fade follow-up below;
current source and verified debug/release outputs are newer than that historical
release. The corrected main-app installation is recorded separately below.

## Scope

- Right-aligned user attachment galleries, including incomplete rows.
- Markdown delimiter/alignment parsing with escaped-pipe/code-span handling and
  shared column widths; delimiter rows are not rendered as content.
- Hat-and-glasses incognito icon for Temporary Chat. Existing server-retention
  disclosures and best-effort cleanup semantics remain unchanged.
- Reader-owned scrolling: follow the tail only while following latest; dragging
  upward or a semantic/search jump claims the position. Jump to latest or
  manually reaching the bottom resumes following.
- Animated shimmer for history and chat loading; replaced by real content.
- Follow-up: retain conversation shimmer through cache loading until the owned
  message snapshot completes or fails, and fade scrolling content below floating
  controls without intercepting input.
- File downloads through Android's document picker, in-app PDF preview, and
  presentation handoff to the user's installed viewer.
- Versioned attachment/dictation education acknowledgements persisted locally;
  disclosures remain available through Add → Attachment limits / Dictation privacy.
- **Explicitly excluded:** item 8, model recognition of attached PDFs. No outgoing
  attachment payload/MIME-contract change, backend change or recognition claim.

## File behaviour and safety

- Uploaded file cards expose Download and, for PDF/PPT/PPTX, Preview. The image
  viewer exposes Save image using the same save path.
- Generated PDF/PPT/PPTX cards come from explicit assistant Markdown links or
  structured message/tool file references, never bare paths in prose. Fenced,
  inline and indented code examples and escaped links are excluded.
- PDF/PPT/PPTX Markdown labels are clickable and open native Preview/Download
  actions, including the screenshot-style `sandbox:` reference.
- Inline base64 and app-owned prepared files can be saved. Server `file:` paths
  are never treated as phone paths. Workspace paths use only advertised V2
  `/api/fs/read/*` with the conversation directory. The sole outside-workspace
  exception is an explicit `/tmp/opencode/uploads/<UUID>/<filename>` reference,
  including `sandbox:`/server `file:` forms: the exact UUID directory is sent as
  `location[directory]` and only the filename is appended to the read endpoint.
  Traversal and other cross-workspace lexical paths are blocked. Server-side
  symlink confinement remains the server's responsibility.
- Explicit HTTPS URLs can be downloaded without inventing routes. Credentials
  are attached only to the configured server's exact scheme/host/port. Redirects
  are refused. Local HTTP is allowed only for an explicitly enabled local server.
- Document reads/previews are cancellable, disk-backed and have no byte cap or
  total call-duration cutoff; the socket read timeout still detects stalls.
  Inline base64 is streamed from the existing string without another full-size
  encoded buffer. Upload limits and bounded image decoding are unchanged.
  Available device storage, server and document-provider constraints still apply.
- A complete source is staged before opening the chosen output. A failed/cancelled
  source read removes the staging copy and does not truncate an existing output.
  Cancellation joins the callback writer before cleanup. Failure during final
  provider writing can leave a partial destination; the error says so. Saves are
  not an atomic transaction with document providers.
- PDF preview renders lazily in-app; page bitmaps are capped at 1200 × 2000.
  Closing/cancelling or failed preparation removes the private preview copy.
- Presentations are **not rendered natively**: Android's chooser receives a
  read-only, single-file `content:` URI, not authentication headers. Cached
  handoff copies remain until next app-start cleanup so a viewer can finish
  reading. Third-party viewer behaviour and copies are outside Lattice's control.
- Unsupported `sandbox:` paths still fail explicitly; no alternate endpoint or
  arbitrary filesystem root is guessed. Missing files, unadvertised endpoints,
  malformed PDFs, insufficient storage and unavailable viewers have visible
  failure states. No automatic download retry or message send.
- The public API documents location-relative binary `/api/fs/read/*` responses,
  **not a `sandbox:` contract or upload-directory availability**. The narrow
  upload mapping is covered by synthetic fixtures only; real-server compatibility
  remains unverified. This follow-up does not use production credentials/data,
  change a backend or change outgoing PDF attachments/model recognition.

## Current-source follow-up verification

The download/loading/fade follow-up is newer than the unchanged historical
0.7.0 release. Latest debug build evidence:
`.test-runtime/phase7-download-fixes-build-6.log` and
`.test-runtime/phase7-download-fixes-build-6-summary.json` (including source
fingerprints and exact APK hashes).

| Check | Result |
|---|---|
| JVM tests | 33 suites; 208 discovered, 196 passed, 12 skipped; zero failures/errors; build 6 reused up-to-date results |
| Debug application and instrumentation APK assembly | Passed |
| Debug lint | Zero errors; 37 warnings |
| Latest follow-up emulator suite | 31/31 passed on API-36 arm64 in 123.747 s; `.test-runtime/phase7-download-fixes-5/summary.json` and `instrumentation.log` |
| Historical delivery checksums | All five Phase 5 and all six Phase 7 published payloads match |

| Current-source suite | Passed |
|---|---|
| `Phase7UiTest` | 7/7 |
| `Phase7FilesTest` | 15/15 |
| `Phase7LoadingTest` | 5/5 |
| `Phase7WarningsTest` | 2/2 |
| `Phase5GalleryTest` | 2/2 |

The passing emulator run used the exact build-6 application and test APK hashes.
All 150 recorded source/build/runner fingerprints still match. The invalid-PDF
retry passed again, but the original run-1 timeout remains unexplained; a passing
rerun is not a proven fix for that intermittent failure. Final cross-checks are in
`.test-runtime/phase7-download-fixes-final-verification.json`.

Earlier follow-up attempts are retained, not silently overwritten:

- `phase7-download-fixes-1`: 24/25 passed; the invalid-PDF test timed out waiting
  for “Retry preview”. The cause is not established.
- `phase7-download-fixes-2`: focused retry plus four isolated loading tests, 5/5
  passed. This does not establish a fix for the earlier intermittent timeout.
- `phase7-download-fixes-3`: full earlier follow-up suite, 29/29 passed; predates
  the final loading failure-ownership guard and two added regression tests.
- `phase7-download-fixes-4`: **failed, not acceptance**. JUnit rejected all 15
  file tests because `inlineAndPreparedDocumentsStreamWithoutTheDownloadCap`
  inferred a Boolean return from its last deletion expression. The other 16
  tests passed; the runner reported 17 entries including one initialization
  failure. Build 6 gives the test an explicit `Unit` return and replaces that
  deletion expression with an assertion that saving preserves the prepared source.

The latest suite additionally covers prepared/inline downloads above 20 MiB,
cancelled staging-copy removal and an unrelated local action failure during
message loading. Loading tests construct a separate application with a fresh
UUID-owned preferences/attachment root and in-memory Room database; normal
saved settings and history are not opened. The runner updates debug/test APKs
in place only: no production launch/install, uninstall, app-data clear, real
backend request, prompt or conversation deletion. No commit or push is made.

New source does not imply acceptance of the historical release binary. The
follow-up release build and in-place installation below are verified, but feature
tests against optimized DEX, real server upload-location reads, actual system
document providers, installed third-party viewers, physical/lower-API devices and
accessibility acceptance remain unverified for this follow-up.

### Corrected main-app installation

After the user reported that all three issues persisted, package metadata showed
the foreground activity was `app.lattice/.MainActivity`. Its installed APK hash
still matched the old `delivery/phase7/lattice-0.7.0-release.apk`. The earlier
follow-up installation had updated only `app.lattice.debug`, which was the wrong
package for the app the user was opening. No further source changes were needed
for this installation correction; all 150 source/build/runner fingerprints still
matched the passing build-6 synthetic suite.

| Check | Corrective release result |
|---|---|
| Build | `:app:testReleaseUnitTest :app:assembleRelease :app:lintRelease --offline` succeeded; R8 minification/resource shrinking enabled |
| Release-variant JVM tests | 33 suites; 208 discovered, 196 passed, 12 skipped; zero failures/errors |
| Release lint | Zero errors/fatal issues; 25 warnings |
| APK identity | Nondebuggable `app.lattice`, version 0.7.0/code 7 |
| Signature | Verified; same historical signing certificate |
| Alignment | 16 KiB alignment check passed |
| In-place update | `adb -s emulator-5554 install -r app/build/outputs/apk/release/app-release.apk` succeeded; installed APK hash matches the new build |
| Package continuity | UID 10221 and first-install timestamp `2026-11-28 03:11:36` unchanged; no uninstall/data clear |
| Historical files | Every recorded file in `delivery/phase5/` and `delivery/phase7/` unchanged |

Corrective APK: `app/build/outputs/apk/release/app-release.apk`; SHA-256:
`8efdddc5796a37a3c01ba69c92488ddbed417bc2f3a9e3375487ab743a6d7f0a`.
It is a current Gradle output, not a replacement for either historical delivery.
The signing certificate SHA-256 remains
`d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91`.

Local evidence:

- `.test-runtime/phase7-followup-release-build-1.log`
- `.test-runtime/phase7-followup-release-build-summary.json`
- `.test-runtime/phase7-followup-release-signature.txt`
- `.test-runtime/phase7-followup-release-alignment.txt`
- `.test-runtime/phase7-followup-production-before.json`
- `.test-runtime/phase7-followup-production-install.json`
- `.test-runtime/phase7-followup-production-install.log`

Reopening the main Lattice app now uses the follow-up binary. This corrective
step did not launch production for feature testing, read/export private app data,
use saved credentials/conversations for validation, submit prompts or modify a
backend. Unchanged UID/first-install time verifies package continuity, not a
byte-level comparison of private settings/history. Release JVM tests do not
execute optimized DEX; the 31/31 synthetic feature tests used the matching debug
source, not this release APK. Real-server download compatibility remains
unverified. PDF model recognition and outgoing attachment payloads are unchanged.
No commit or push was made.

## Historical pre-release debug verification

Pre-release build: `.test-runtime/phase7-build-11.log` and its machine-readable
`.test-runtime/phase7-build-11-summary.json`.

| Check | Result |
|---|---|
| JVM tests | 32 suites; 204 discovered, 192 passed, 12 skipped, zero failures/errors |
| Debug application and instrumentation APK assembly | Passed |
| Debug lint | Zero errors; 37 warnings |
| Focused emulator tests | 20/20 passed on API-36 arm64; `.test-runtime/phase7-device-3/summary.json` and `instrumentation.log` |
| Historical Phase 5 published checksums | All five payloads match; `.test-runtime/phase7-phase5-integrity.json` |

The final emulator rerun used the exact APK hashes recorded by the build summary.
Failed iterations are retained in `.test-runtime/phase7-*`, not represented as
successful acceptance: run 1 passed 9/17 (test-fixture DNS/selector failures), and
run 2 passed 19/20 (the real camera/document-provider authority collision). A
distinct read-only document provider fixed that collision; the passing rerun also
checked presentation MIME fallback, refused writes/deletion and copy retention.

| Focused suite | Passed |
|---|---|
| `Phase7UiTest` | 5/5 |
| `Phase7FilesTest` | 11/11 |
| `Phase7WarningsTest` | 2/2 |
| `Phase5GalleryTest` | 2/2 |

Pre-release 0.6.0-debug APK: `app/build/outputs/apk/debug/app-debug.apk` (not the
0.7.0 optimized release binary). Its SHA-256 is
`9ce9d8bbd6c56e1b26f2cc4ee6e1b807ca6bf667e5ec26aef3076d11f4af541d`.
The passing runner receipt records unchanged Phase 5 delivery hashes, no
production installation/launch, no uninstall/data clear, and synthetic loopback
networking only. No commit or push was made.

Reproduce the local checks:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline
python3 tools/run-phase7-tests.py phase7-fresh-run
```

The device runner only updates `app.lattice.debug` and its test APK in place on
`emulator-5554`; it does not uninstall, clear app data or launch production.
Tests use production composables with synthetic state, loopback MockWebServer,
test-owned temporary preference stores and intercepted picker/viewer results.
They do not open saved profiles, send real prompts, start microphone recognition
or change production authentication/history. Each receipt hashes Phase 5
delivery files before and after execution.

## Historical optimized 0.7.0 release and emulator update

At the user's request, version code was increased to 7 and the existing local
signing key was retained. Release output is separate in `delivery/phase7/`.

| Check | Result |
|---|---|
| Release build | R8 minification/resource shrinking passed; nondebuggable APK |
| Release-variant JVM tests | 32 suites; 204 discovered, 192 passed, 12 skipped; zero failures/errors |
| Release lint | Zero errors; 25 warnings |
| APK signature | Verified; certificate matches installed 0.6.0 |
| APK alignment | 16 KiB alignment check passed |
| In-place install | `adb -s emulator-5554 install -r` succeeded; installed binary hash matches delivery |
| Package identity | UID 10221 and first-install timestamp unchanged; no uninstall/data clear |
| Startup smoke | MainActivity resumed; optimized app process present; initial crash buffer had no fatal exception |
| Historical Phase 5 | All files unchanged from pre-update hashes |

Release APK: `delivery/phase7/lattice-0.7.0-release.apk`; SHA-256:
`0a4dfa1cc7aa7222169cc3b971158e7ac2afdb0189ef5c7566630d46bcfccd2f`.

Local raw receipts are `.test-runtime/phase7-release-build-2.log`,
`phase7-release-build-summary.json`, `phase7-release-install-summary.json` and
`phase7-release-smoke-summary.json` in `.test-runtime/`. The first build invocation
timed out; its log is retained, and the subsequent invocation completed
successfully. A distributable summary is in
`delivery/phase7/lattice-0.7.0-validation.json`.

Release-variant JVM tests do not execute R8-optimized DEX. The optimized APK had
a startup smoke check, not a rerun of the 20 debug feature tests against release.
Private app storage/credentials were not read, exported or byte-compared;
unchanged package identity is not full preservation acceptance. The settled UI
showed an existing conversation and unsent draft; no message was submitted. Local
smoke screenshots are excluded from the distributable source archive.
No real prompts were sent and no app settings were deliberately changed.

### Coverage boundaries

- JVM: parser, generated references, workspace/URL/filename policy, isolated
  preference-store reopen and connection-reset acknowledgement retention.
- Device: gallery geometry and decoding, actual table layout, shimmer movement,
  scroll ownership, acknowledgement gates, PDF rendering/retry/cancellation,
  byte-exact save, picker cancellation, failure and read-only presentation intent.
- Intercepted picker/viewer tests validate Lattice's contract, **not** an actual
  system document-provider save or a third-party presentation rendering result.
- The local release build/install/startup checks above do not establish genuine
  backend generation/download, genuine speech recognition, physical/OEM,
  lower-API, accessibility or public-store acceptance.
- Historical Phase 5 preservation/keyboard/audio limitations remain open; Phase 7
  synthetic results do not supersede them.
