# Phase 3 atomic-draft, permission and viewport checkpoint

27 November 2026. **Provisional safety/regression evidence only.** This is not an optimized release, reference-fidelity acceptance, genuine-audio acceptance or a latency-improvement claim. Checkpoints1–3 are historical and must remain unchanged. Device runs use the separate debug/test packages on Android 16 ARM64 `emulator-5554` and the isolated synthetic fixture on port 4103; production `app.lattice` and genuine engines are not exercised.

## Atomic draft ownership and speech lifecycle

| Evidence prefix | Result | Meaning |
| --- | --- | --- |
| `phase3-dictation-unrendered-before-1` | 1 failure retained | Reproduces a final transcript overwriting an authoritative newer draft before Compose renders it |
| `phase3-dictation-unrendered-after-1` | 1 passed | The unchanged real-Binder regression rejects that stale final result after the atomic revision/CAS fix |
| `phase3-draft-commit-device-1` | 7 passed | Authoritative ownership, same-text ABA invalidation, one-use editable persisted insertion and unrelated preference updates |
| `phase3-dictation-device-5` | 11 passed | Synthetic SpeechRecognizer Binder/permission/lifecycle cases, including the unrendered race and strict full-IME editability |
| `phase3-permission-{profile,conversation,navigation}-device-1` | 1 passed each | Actual pending permission grants cannot start dictation after the original owner is invalidated |
| `phase3-permission-recreation-device-1` | 1 failure retained | `ActivityScenario.recreate()` waits for RESUMED while the real permission dialog holds PAUSED; harness failure, not evidence of a production defect |
| `phase3-permission-recreation-device-2` | 1 passed | Native activity recreation, observed replacement/destruction and still-pending actual permission grant |

All ten full-suite dictation captures and eight passing pending-permission captures were reviewed. Full-IME evidence records IME top 1848 px and composer bottom 1800 px. The synthetic suite asserts no automatic sends and stopped test-only microphone-type foreground hosts in all 11 cases. Pending-permission cases use fresh initially-ungranted installations, preserve intended drafts and assert zero recognizer starts, automatic sends and recognition errors. The failed recreation capture is retained separately.

These tests capture **no audio** and do not change the default recognizer. Fixed synthetic callbacks, RMS and platform service attribution cannot establish genuine microphone capture, recognition quality or transcription availability.

## Fresh JVM/lint and UI regressions

`phase3-jvm-post-draft-1` reports **148 tests across 21 suites: 136 passed, 12 opt-in real-engine skips, zero failures/errors**. Its fresh `--rerun-tasks` invocation executes all 49 tasks for JVM tests, lint and instrumentation compilation. The copied lint XML independently reports **27 warnings, zero errors**. Skipped real-engine cases are not successful integration coverage.

Both pre-header `phase3-{core,redesign,composer}-post-draft-device-1` and post-header `phase3-{core,redesign,composer}-post-header-device-1` pass **19/19**, **4/4** and **5/5** respectively. Composer runs enable the full-software-IME case and record exact restoration of the two temporary IME settings. Post-header XML/case names were independently parsed; all 16 core and three composer screenshots were reviewed. Redesign has no screenshots. Passing static/scoped functional tests do not establish motion cadence, touch latency or complete reference fidelity.

## Viewport progression, retained failures and header repair

- Initial compact device1 fails on a stale `Chat mode` selector. Initial landscape device1 fails because semantic scrolling leaves an action beneath the composer. Initial large-font device1 records landscape captures despite requesting portrait; its XML failure and runner dimension-validation error remain retained.
- The harness explicitly establishes natural portrait or left landscape and unfreezes rotation during cleanup. It preserves strict geometry and ≥180 dp / ≥20% window-height full-IME bounds, performs up to four actual finger swipes and activates a reachable action by touch rather than treating semantic scroll success as acceptance.
- Pre-header compact, true-landscape and actual 1.5× system-font device2 runs each pass **1/1**, with 11 captures apiece and exact settings restoration. All 33 captures were reviewed.
- Only the centre conversation-control row receives the existing local `GlassSurface` to prevent a visible label/content collision. The floating layout and interactions are preserved; no full-width solid app bar was introduced.
- Post-header `phase3-viewport-header-{compact,landscape,large-font}-device-1` each passes **1/1**, with 11 captures, `sourceUnchanged=true`, 95 recorded source hashes and exact restoration. All 33 captures were reviewed. The before/after image uses the same viewport but different scrolling-content positions; it is illustrative, **not** a pixel-matched motion comparison.

### Unexplained historical attachment menu

The original post-header compact `compact-keyboard.png` contains an unexpected attachment menu. It remains in the evidence and is **not clean keyboard-only evidence**. No cause has been established.

Test-only touch-geometry tracing and explicit menu-absence assertions now preserve screenshot/semantics and fail if touching the input opens that menu. Both `phase3-viewport-menu-trace-compact-device-{1,2}` pass **1/1** with 11 captures, stable source hashes and exact restoration. Each records two input touches, `attachmentMenus=0` before/after each, genuine full IME and clean keyboard captures. All 22 captures were reviewed. The stronger synchronization and diagnostics change the observation conditions; two non-reproductions do not establish whether the original cause was app behavior or test timing. No production composer change was made for this observation.

## Provenance and source boundaries

- `test-totals.json` is derived from copied XML, including failures and skips rather than only passing runs. `lint-totals.json` is derived from copied lint XML.
- `evidence/` retains selected suite XML, test-generated captures/observations, viewport manifests and Gradle run logs. Broad logcat, app data and credential stores are excluded. Raw outputs remain under `.test-runtime/`.
- `review/` contains the previously reviewed contact sheets, header illustration and independent verification reports. A reviewed contact sheet is not an additional test sample.
- `source/` and `source-sha256.json` identify the source/configuration/runner snapshot **at promotion**. This is not an archived release deliverable and does not retroactively prove the full source state of component runs that did not record per-run source hashes.
- Chronological boundaries: the before-race run predates the atomic fix; checkpoint3 is pre-fix; dictation/permission/JVM and post-draft regressions precede the header repair; post-header viewport/UI runs precede the latest test-only menu diagnostics. Viewport manifests retain their original source hashes. `source-boundaries.json` compares those recorded hashes with the promotion snapshot and preserves mismatches; it never rewrites historical manifests.
- `historical-checkpoints.json` records an independent validation of checkpoint1/2/3's 42/48/181 hashes. `SHA256.json` seals every file in this checkpoint except itself. A hash manifest is an integrity record, not a release signature.

## Remaining acceptance gaps

Send/storage/profile ownership review is unfinished. Genuine microphone capture/transcription, optimized release build, matched after-measurements, integrated reference recordings/comparisons and exact tested source/APK packaging remain open. No verified Phase 3 latency improvement exists; the two retained synthetic debug event-to-draw P95 samples (85.6/97.2 ms) exceed the <50 ms target and are not matched release benchmarks. Physical-device/TalkBack/OEM/API/120 Hz coverage and strict APK payload reproduction remain unmet. Production-ready/reference-accurate acceptance must not be inferred from this checkpoint.
