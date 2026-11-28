# Shipping APK acceptance — 0.2.0

27 November 2026 (Asia/Calcutta). Actual locally signed, R8-minified/resource-shrunk `app.lattice` release on the API-36 arm64 emulator. This is separate from debug instrumentation and the release-derived benchmark target.

## APK and lint inspection

- Both debug and release signatures verify with SDK `apksigner verify --verbose --print-certs`.
- SDK `aapt dump badging` and `aapt dump xmltree APK AndroidManifest.xml` verified versionCode **2**, release version **0.2.0**, debug version **0.2.0-debug**, the separate debug package, nondebuggable release, shell profiling and `allowBackup=false`. `apkanalyzer` is not installed; its failed invocation installed nothing and was replaced with `aapt` inspection.
- Release size: **4,082,947 bytes (3.89 MiB)**. Debug: **69,046,901 bytes (65.85 MiB)**. Exact SHA-256 values are in `apk-inspection.json` and delivery metadata.
- Release profile assets: `baseline.prof` **5,108 bytes**, `baseline.profm` **774 bytes**. Neither production APK contains the benchmark setup component/DEX markers or fixture URL. Debug contains its normal Compose tooling components; release does not.
- Final `lintDebug` and `lintRelease` each completed with **0 errors and 25 warnings**. Retained issue IDs/messages are in `apk-inspection.json`; dependency-version suggestions are reported, not silently suppressed or treated as an instruction to upgrade this tested build. Other warnings include API-gated attributes, the unverified App Link handler, modifier ordering, legacy backup guidance and a KTX suggestion. Existing compiler icon deprecations are not hidden.
- The wildcard tunnel HTTPS handler is not a verified Android App Link: Lattice does not control every tunnel host's domain association. Explicit open-with behavior/browser routing depends on Android and the originating app. Manifest/entry tests are not a universal automatic-link-opening guarantee.

## Actual release smoke

`adb install -r` succeeded without clearing existing application data. Inspected the existing welcome/manual-connection state before entering only the isolated fixture address. No real credential or private message was entered, captured or read.

1. Native manual connection to external `10.0.2.2:4103`, no authentication, explicit private-development HTTP opt-in. Loaded the synthetic history.
2. Opened **Code, tables & streaming** and checked native Kotlin/code/table rendering plus the fixture disclaimer.
3. Sent exactly one synthetic prompt in a new session. Held the server at intermediate text: partial output and the enabled Stop control were visible, with Chat/Work changes disabled. Released text/final gates; authoritative correction rendered, deliberately late stale delta did not, Send returned, and the server contained one user plus one assistant message. Read back the Chat deny-all session rule. Zero remote interruptions.
4. Opened the **300-message performance fixture**, independently checked the server's 300 messages and observed **Synthetic answer 150** at the tail.

`release-smoke.json` records the result and terminal server-text hash. This is synthetic release acceptance, **not genuine-account inference or private-content synchronization**. Exact terminal-text/race/cancellation regression coverage is also retained in the debug Compose/unit suites.

## Captures inspected

Directly inspected `01-release-onboarding.png` at readable resolution and `02`–`06` in a readable contact sheet: connected home, native rich content, held incremental text/Stop, corrected terminal text, and the final large-conversation turn. System bars/composer remain distinct and usable. The rich/large views are intentionally at the response tail, so prior content or the first response header can be partly offscreen. No new layout defect was found. These static captures do not measure animation smoothness; full-IME/large-text visual acceptance is documented separately in `../visual/README.md`.

## Memory snapshots

Same installed release process after onboarding, rich rendering and one fixture send; no forced GC. Three-second settling period, then three `dumpsys meminfo` snapshots approximately one second apart per scenario. No large decoded images.

| Scenario | Median PSS | PSS range | Median RSS |
|---|---:|---:|---:|
| Idle/new-conversation home | 49.84 MiB | 45.27–49.86 MiB | 159.64 MiB |
| 300-message conversation | 51.27 MiB | 51.26–52.19 MiB | 161.17 MiB |

Raw snapshots and calculations are `memory-*.txt` and `memory-summary.json`. These are process snapshots, **not peak memory, a leak/battery study, heap-only measurements or physical-device guarantees**. Startup/history-scroll measurements use the separate optimized benchmark target and are reported in `../performance/`.
