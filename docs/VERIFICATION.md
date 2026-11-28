# Verification and measured results

> **Historical 0.1.0 report.** Measurements and test totals below describe the prior engineering preview, not revision 0.2.0 acceptance. Current results are in [REVISION_CHECKLIST.md](REVISION_CHECKLIST.md) and [verification/revision/PLATFORM.md](verification/revision/PLATFORM.md). Do not reuse the old performance values or the old account-connectivity limitations as current results.

Verification date: **27 November 2026, Asia/Calcutta**. Raw Android/benchmark timestamps use UTC and therefore some filenames/test XML show **26 November 2026**. These are the same verification window, not an attempt to label an older run as new.

## Environment and isolation

- macOS arm64 host; JDK 21; pinned versions in [build instructions](BUILD_AND_CONNECT.md).
- Android `Pixel_9_Pro` AVD, Android 16/API 36, `sdk_gphone16k_arm64`, 4 virtual CPU cores and approximately 3.16 GB reported RAM.
- Dedicated V1 1.18.33 engine on host loopback 4101; dedicated V2 2.2.6 engine on loopback 4102. Dedicated test credentials and isolated storage, not the owner's active account.
- External deterministic fixture on **127.0.0.1:4103**, accessed by emulator as `10.0.2.2:4103`. It is not production inference and is not bundled in the shipped app.
- Existing authenticated OpenWork engines/sessions were not changed or used. Public live-model checks submitted synthetic prompts/files only.

## Final test outcomes

| Suite / check | Final outcome | Retained evidence |
|---|---|---|
| JVM contract/parser/security/form/bounded-reader tests | 27 passed | `verification/tests/jvm-TEST-*.xml` |
| Opt-in isolated live tests | 10 passed | Same XML; LiveContract 3, LiveInference 2, LiveInput 3, LiveAdvanced 2 |
| Total JVM/live | **37 passed, 0 failures/errors/skips** | `verification/tests/final-tests-build.log` |
| Compose native UI/recovery | **10 passed, 0 failures/errors/skips** | `verification/tests/ui-TEST-*.xml`, `final-ui-captures.log` |
| Out-of-process restoration | **1 passed, 0 failures/errors/skips** | `verification/tests/restoration-TEST-*.xml`, `restoration-corrected.log` |
| Macrobenchmarks | **2 completed successfully** | Raw JSON/messages and eight Perfetto traces under `verification/benchmarks/` |
| Build / lint | `assembleDebug`, `assembleRelease`, `lintDebug` passed | `final-tests-build.log`; pinned-dependency version suggestions are not masked as errors |
| Optimized release install/smoke | Passed | `verification/release/release-smoke.json`, screenshots 11–14 |
| APK signature/profile/provisioning inspection | Passed | `verification/release/apk-inspection.json`, signature/badging/manifest dumps |
| Fresh source-archive offline rebuild | Debug/release passed; 27 unit tests passed, 10 live tests intentionally skipped; lint 0 errors / 4 warnings | `verification/packaging/clean-source-build.json`, build log, test XML, lint XML |

The final runs were sequential, not one combined 48-test invocation. Re-running JVM tests without both opt-in variables intentionally skips the live tests and cannot be reported as 37 non-skipped tests.

### What the checks actually exercised

- V1/V2 detection, wire models/payloads, pagination cursors, URL/auth/redirect policy, form conditions and input validation, rendering parser, and bounded attachment input including short/zero reads and size limits.
- Isolated real-engine session lifecycle, server-advertised free-model replies, nonempty forks, real V2 cross-client rename events/authoritative read, form settlement, permission ask→once→removed, model/agent changes, text attachment preservation, cancellation, and a command returning `LATTICE_COMMAND_OK`.
- Native UI home/history search, model/agent/variant selection, streamed send, rename/archive/restore/delete, permission/form submission, large-history dark appearance, cached HTTP-503 reconnect, non-destructive edit branch, remote deletion, and genuine TCP/SSE-drop recovery with missed cross-client changes and no duplicate message IDs.
- Actual restoration: instrumentation lives in another package, enters a draft in the real editable field, waits for disk persistence, records the target PID, makes the fixture offline, force-stops the target, confirms absence of a PID, launches `MainActivity`, checks draft/cached content/offline state, and verifies a distinct new PID.

The initial restoration failures were caused by UI Automator attempting `SET_TEXT` on the Compose descriptive wrapper. A pre-death assertion proved the draft had never been entered. Targeting the unique `android.widget.EditText` fixed the **test**, and the genuine process-death test then passed without changing production persistence. `final-benchmark.log` retains that superseded failure for audit; `restoration-corrected.log` and the final restoration XML are the current outcome.

## APK inspection

| APK | Bytes | MiB | SHA-256 |
|---|---:|---:|---|
| Release | 3,712,667 | 3.54 | `4a5af7df840711ce85edff0c2146dabfaede0b451fcfd55c868659c581aa2d4b` |
| Debug | 67,833,430 | 64.69 | `31bd450aabc9eeb0bb4f8065fa04b7a82b350927a2e103f0215fd1040da5089e` |

Release is R8/minified/resource-shrunk and nondebuggable, signed with a local-development RSA-3072 key. Debug uses its development signature and separate package. `apksigner verify --verbose --print-certs` passed for both. The source archive intentionally omits the release key. Source rebuilds are not promised to reproduce byte-identical APK/signature output.

Packaged manifest/DEX inspection found no `BenchmarkSetupActivity`, benchmark-fixture profile, or test-fixture URL in either production variant. Release contains compiled profile assets: **6,230-byte `baseline.prof` and 701-byte `baseline.profm`**. The original-name input profile contains **25,317 rules, 1,091 app rules**, generated from the unminified baseline build. This proves packaging/collection, not a measured speedup versus a no-profile control.

## Delivery and clean-source verification

`tools/package-delivery.py` copied the verified APKs and R8 mapping and generated the allowlisted source ZIP, checksums, and manifest under `delivery/`. Copied APK sizes/hashes match the table above, and `apksigner verify` passed again for both delivered APKs. The archive inventory contains the Gradle wrapper/build files, production and test sources, Room schema, tools, documentation, screenshots, and retained evidence, but no signing keys, local settings, research/engine directories, build caches, or APKs. A high-confidence private-key/token pattern scan found no matches; this is not a comprehensive secret audit.

A fresh extraction, without copied project build outputs, generated its own temporary development key and ran:

```sh
./gradlew --offline --no-build-cache --rerun-tasks --console=plain :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug
```

The build completed successfully in **1m 23s, 108 actionable tasks executed**, using JDK 21 and already-cached Gradle/Maven dependencies. It passed **27 offline unit tests**, with **10 live tests intentionally skipped** because both opt-ins were unset; this does not replace the earlier 37-tests/no-skips isolated-engine run. Lint reported **0 errors and 4 warnings** (two API-gated attributes, Compose modifier parameter ordering, and legacy backup-rule guidance; `allowBackup=false` remains set). Existing compiler deprecation and native-library stripping warnings were not hidden.

All **60 rebuilt release ZIP entries outside `META-INF`** matched the delivered release, including DEX, manifest, resources, and compiled Baseline Profile assets. Signing identities differ by design; byte-identical signed APKs are not promised. Final packaging adds documentation/evidence updates only, with the tested non-documentation source/build/tool fingerprints checked unchanged. Raw log, test XML, lint XML, and input fingerprints are retained under `verification/packaging/`. The original signing key, APKs, existing engines, and device state were not modified by this check.

## Performance — measured, not targets

Measurement target: optimized, nondebuggable `app.lattice.benchmarktarget`, release-derived settings, Macrobenchmark `CompilationMode.Partial(BaselineProfileMode.UseIfAvailable)`. Fixture setup is outside timed sections. Emulator and low-battery benchmark guard errors were explicitly suppressed. CPU was not locked, and sustained-performance mode was off. Do not compare these directly with controlled physical-device numbers.

### Cold startup, 5 iterations

| Metric | Measured result |
|---|---:|
| Time to initial display, median | **166.94625 ms** |
| Minimum / maximum | **125.824292 / 228.221083 ms** |
| Individual runs | 133.268375, 228.221083, 169.888583, 125.824292, 166.94625 ms |
| Startup CPU frame P50 / P95 / P99 | 35.42 / 104.83 / 135.95 ms |
| Startup frame overrun P95 / P99 | **140.51 / 148.52 ms** |

**Interpretation:** initial display is relatively quick on this emulator, but launch frames show substantial deadline overruns. This is not a blanket “jank-free startup” result. Initial display is not synchronized conversation readiness, model-first-token latency, warm startup, or end-to-end send completion. None of those additional latencies was measured here.

### History scroll, 240 synthetic sessions, 3 iterations

Each iteration opens native history, then performs four down/up scroll pairs. The test normalizes drawer state between warm iterations so it cannot silently measure a closed/no-op drawer.

| Metric | P50 | P95 | P99 |
|---|---:|---:|---:|
| CPU frame duration | **2.867604 ms** | **6.83372645 ms** | **16.39457446 ms** |
| Frame overrun | See raw JSON | **−6.2713103 ms** | **1.82344968 ms** |

Negative overrun means the sampled frame finished ahead of its deadline. Three iterations are useful smoke evidence, not a statistical performance guarantee. The separate 300-message UI scenario verifies navigation/rendering but is not the measured history-scroll workload.

Raw data: `verification/benchmarks/app.lattice.benchmark-benchmarkData.json`, two benchmark message files, and eight `.perfetto-trace` files. Benchmark filename timestamps are UTC.

### Release memory, actual installed release APK

Measured via `adb shell dumpsys meminfo app.lattice`, three snapshots roughly one second apart per scenario after settling. Same process after onboarding, opening rich content, and sending one fixture prompt; no forced GC. The 300-message screen contains text fixture content, not large decoded image attachments.

| Scenario | Median PSS | PSS range | Median RSS |
|---|---:|---:|---:|
| Idle home | **49.11 MiB** | 46.07–49.13 MiB | 157.89 MiB |
| 300-message conversation open | **50.11 MiB** | 50.09–54.05 MiB | 159.13 MiB |

Raw snapshots and computed values: `verification/release/memory-*.txt`, `memory-summary.json`. KiB from `dumpsys` was divided by 1,024. These are process snapshots, **not peak memory, a leak study, Java heap size alone, battery use, or a physical-device limit**.

## Visual review

Ten refreshed UI screenshots were inspected as a contact sheet after all UI tests passed. Light/dark system-bar contrast and dismissal of the emulator's floating keyboard toolbar were checked. Four additional actual optimized-release captures document onboarding, connected home, rich content, and large history. The fixture is clearly synthetic. See [screenshot index](screenshots/README.md).

## Still unverified

Actual owner's account/laptop-phone synchronization, production OpenWork proxy auth, physical devices and API-28 runtime, arbitrary future contracts, real audio output/input, image model semantics, accessibility/large-screen behavior, full-content startup/stream latency, long-running memory/battery behavior, and production signing/distribution. No measured value in this report should be substituted for those missing checks.
