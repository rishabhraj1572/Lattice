# Revision verification — Lattice 0.2.0

Verification date: **27 November 2026, Asia/Calcutta**. This report describes versionCode **2** / versionName **0.2.0**, not the retained historical 0.1.0 preview. Android/Perfetto filenames can use UTC. All device acceptance here uses one API-36 arm64 emulator; no physical-device result is implied.

## Connectivity and safety boundaries

- Official OpenWork source inspected at `d77b4bb4fcb0f9c1e5ef92cfab2d86fd088e2532`; pairing implementation at `4617210822bdbb31e5749751afbfb4584ccedac8`. The supported single-use link is a credential exchange, not an API base.
- A fresh explicitly supplied link was redeemed **once**. Credential saving is encrypted and precedes discovery; redirects/retries are disabled for pairing. Independent host and Android read-only acceptance reached genuine routed **V2 2.4.0**, discovered **seven projects/workspaces**, and read conversation inventory (**16 sessions** in the latest Android observation). **No genuine-account message bodies, prompts, tools or mutations** were used. See `verification/revision/live-android-readonly.json` and the related sanitized connectivity reports.
- All prompt, execution, policy, notification, failure and lifecycle scenarios used isolated engines or the external synthetic fixture on loopback **4103**. Existing authenticated engines on 54980/55005 were not changed. Synthetic responses are not represented as live inference.
- V2 Chat uses session-scoped **deny-all**, Work **ask-all**, with backend read-back before send, not a prompt or a `plan` agent. Isolated official V2 policy checks passed **2/2** without inference or tool execution. **V1 sending is deliberately blocked** because equivalent deny/ask enforcement was not demonstrated; its inventory/history adapter remains available.
- Credentials, pairing links, QR payloads and private conversations are excluded from delivered logs/captures/source. Populated connection/scanner surfaces are secure, entry data is consumed without replay, and raw entry secrets are not saved into instance state. This is scoped engineering verification, not an independent security audit.

## Functional and platform acceptance

| Suite / check | Actual retained outcome | Scope |
|---|---|---|
| Offline JVM | 96 discovered, **84 executed**, 12 opt-in live cases skipped, zero failures/errors | Parsers/security/resolver/policy/streaming/Markdown/cache/task-watch reducers; `verification/revision/tests/jvm-results.json` |
| Post-form-repair Compose | **18/18**, 110.304 s | Native CRUD/branching, mode guards, high-rate and delayed-snapshot races, exact final corrections, cancellation, scrolling ownership and TCP recovery |
| Isolated official V2 policy | **2/2** | Session deny/ask persistence and evaluator; no inference or tools |
| Genuine Android read-only connectivity | Passed | Supported pairing/discovery/inventory, not genuine-account execution |
| Separately configured platform runs | **20 passing cases across 12 invocations** | Notification 7+1+1; entry 3; two restart stages; camera/settings/torch; secure window; real Photo Picker; reduced motion; default/large full IME |
| Final-code Baseline Profile generation | **1/1** | Original-name unminified nondebuggable target, 26,459 rules / 1,412 app rules |
| Build and lint | Debug, release and optimized benchmark builds passed; both lint tasks **0 errors / 25 warnings** | Version 0.2.0; warnings retained, not hidden |
| Actual shipping release smoke | Passed | Manual synthetic connection, code/table rendering, partial streaming/Stop, final correction without stale delta, Chat deny-all read-back and 300-message view |
| Fresh optimized Macrobenchmark | **2/2** invocation passed; performance finding unresolved | Five cold starts and three history-drawer scrolls; significant frame deadline overruns, not a smoothness pass |
| Packaging allowlist unit checks | **3/3** | Private/runtime/binary exclusions, required source/evidence, deterministic ZIP/mode checks; separate archive acceptance checks symlink/parent refusal |
| Clean extracted-source offline build | Passed: **224/224 tasks executed**, 3m 4s | Fresh development key; debug/release/Android-test/benchmark APKs; 84 JVM executed / 12 live cases skipped; zero failures/errors |
| Clean-build lint and release comparison | **0 errors / 6 warnings** each; **149/149 release payload entries match** outside signatures | Earlier build retains 25 warnings; offline run lacks only 19 version-hint occurrences; debug byte reproducibility not proved |

These are separate invocations, not one combined all-tests suite. Acceptance-test elapsed times are **not application latency measurements**. Older resolver/connection UI acceptance is recorded in the checklist; do not add overlapping cases into an inflated grand total. Current sanitized case names/counts are under `verification/revision/tests/`.

Actual force-stop/new-PID recovery retained the server task, Work/model/effort and unsent draft, restored exact final text, and produced no duplicate sends or remote interruptions. Notification tests included an actual shade tap; alerts contain generic status only. The visible, opt-in connection-scoped data-sync monitor is bounded to one hour; stopping it or reaching Android's tested shortened timeout does not cancel remote work. This is **not push or guaranteed delivery after force-stop/eviction**.

## Visual inspection and corrected findings

Official mobile references and their rollout/platform caveats are documented in `verification/revision/visual/README.md`. Lattice retains its branding and native Kotlin/Compose UI, rather than copying OpenAI identity or embedding a web client.

Toolbar-only keyboard captures were rejected. Real full-keyboard review found large-text pending-form overlap; requests were moved into bounded scrollable content above the pinned composer. Final default/1.5× text walkthroughs passed **32.290 / 32.277 s**, asserting a real IME inset ≥180 dp and ≥20% window height, focused-field geometry, app-bar bounds and scroll-to-Submit. The ambiguous harness title selector was corrected to the unique history-button anchor. Keyboard, font, stylus, camera, notification-timeout and animation settings were restored after their respective tests.

Inspected refreshed home/history/keyboards/forms/activity captures, actual notification shade, six shipping-release captures, and decoded recording frames at **2, 6, 10, 14, 18, 22, 26 and 30 seconds** from each of two walkthroughs. Video review is **sampled, not every frame**. Welcome/form content and code blocks scroll intentionally; the reports distinguish this from clipping defects.

## Release evidence and measurements

The actual optimized release is **4,082,947 bytes (3.89 MiB)**; debug is **69,046,901 bytes (65.85 MiB)**. Signatures, version/debug/backup flags, profile assets and absence of fixture provisioning were inspected with installed SDK `apksigner` and `aapt`. The unavailable `apkanalyzer` path was replaced; no installation or successful result is claimed for that failed call. See `verification/revision/release/README.md` and `apk-inspection.json`.

Actual release process median PSS: **49.84 MiB idle**, **51.27 MiB with 300 messages open**, three snapshots per scenario. These are not peak-memory or leak-study results. Startup/history-scroll use the separately installed optimized benchmark target; their workload, raw measurements, traces and limitations belong in `verification/revision/performance/`, not in historical 0.1.0 tables. Profile packaging is verified; a speedup versus no-profile control is not measured.

Fresh cold initial-display median is **849.68 ms** (five runs, 568.64–1,099.16 ms). History-drawer CPU frame **P95 113.72 ms**, frame overrun **P95 128.81 ms**; **457/471 captured frames** have positive overruns. Startup also has substantial overruns (P95 **446.08 ms**). The test invocation passed, but no smooth-performance budget is satisfied or implied. The emulator environment is uncontrolled and not representative of physical devices; these findings remain unresolved, with all eight traces retained. See `verification/revision/performance/README.md` for complete percentiles, workload and limitations.

## Source archive and delivery verification

The source ZIP was extracted into a fresh isolated directory with no project outputs/caches/local settings/signing key copied. A new development release key was generated; Gradle ran with `--offline --no-build-cache --rerun-tasks` and live/inference opt-ins unset. All **224 tasks executed**, the build succeeded in **3m 4s**, and **84/84 executed JVM cases** passed (12 deliberately skipped live cases). This reuses installed SDK/JDK and cached dependencies, not a hermetic new machine.

Both clean-build lint variants had **0 errors / 6 warnings**. Comparison against the earlier 25 warnings found only **19 absent dependency/version-hint occurrences**, no new issues. An initial report verifier expected 25 and stopped after the successful build; completed outputs were validated read-only without repeating it. Earlier warnings remain visible in the original APK report.

The freshly signed rebuilt release matches **all 149 non-signature ZIP payload entries** of the original tested release, with a distinct certificate as expected. Debug differs in two DEX entries despite identical class-descriptor sets; its semantic/byte reproducibility is not proved, and the delivered debug remains the original tested APK. Details, per-file input fingerprints and recovery are in `verification/revision/packaging/README.md` and JSON reports.

Final source/evidence archives are regenerated to include verification documentation. Their hashes differ from the extraction-time ZIP recorded in `clean-rebuild.json`; **all 70 non-documentation input hashes remain unchanged**. The source excludes keys, runtime credentials/logs, local settings, research, caches and APKs. Revision evidence is also supplied separately (47 images, two walkthrough recordings, eight benchmark traces). Exact known-private-value/key-block scans are scoped checks, not an independent security certification. Versioned delivery metadata preserves the six historical 0.1.0 files.

Final archive CRCs, exact allowlisted membership/current-file contents, executable wrapper mode, manifest/checksum values and inspected-APK hashes passed verification: **237 source entries / 94 revision-evidence entries**. Deliverables are the seven `delivery/lattice-0.2.0-*` paths in the root README. The engineering-preview packaging gate is complete; performance, platform and security limitations below remain open.

## Explicit remaining limitations

- Physical optical camera scanning, API-28–35 runtime, TalkBack/accessibility services, landscape/tablet/foldable layouts, OEM background endurance and sustained battery/network testing.
- Actual microphone/dictation and TTS audio, complex provider-specific execution, arbitrary proxy/server versions, and genuine-account private-content/concurrent-mutation acceptance.
- Full-content startup/readiness, first-token/end-to-end stream latency, physical-device no-profile comparisons, peak memory/leaks and statistical endurance claims.
- Debug APK byte reproducibility: two clean-build DEX entries differ; class inventories match but semantic equivalence/root cause are not proved. Shipping release payload equivalence is separately verified.
- V1 Chat/Work sending; verified-domain automatic App Links; always-on push; production signing/distribution and independent dependency/privacy/security certification.
- Full CommonMark/math/Mermaid/artifact rendering, attachment download/reopening, orchestration trees and proprietary ChatGPT voice/video/image services are not claimed.

See `COMPATIBILITY.md` for the exact implemented/verified/limited/unsupported distinctions. The local development release identity is not a production distribution key. Historical artifacts and `VERIFICATION.md` remain intact and explicitly separate.
