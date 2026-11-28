# Build, install, connect, and reproduce

## Toolchain

| Component | Pinned value |
|---|---|
| Gradle wrapper | 8.13, distribution SHA-256 checked in wrapper properties |
| Android Gradle Plugin | 8.13.2 |
| Kotlin / Compose compiler plugin | 2.2.21 |
| KSP | 2.2.21-2.0.4 |
| Compose BOM | 2025.12.01 |
| SDK | compile/target 36; minimum 28 |
| Gradle JVM used in verification | JDK 21; source/target bytecode 17 |
| Device used | Pixel_9_Pro AVD, Android 16/API 36, arm64 |

These versions are deliberately pinned, not asserted to be the newest available. Keep the wrapper checksum and review upgrades explicitly.

## Build from this tree or the source archive

The current release is **1.1 / code 11**. Use its tagged source or the original
`lattice-1.1-source.zip` release asset. Historical Phase 7 and other deliveries
describe their own binaries and remain unchanged. The Git tree omits large raw
historical evidence; see [publishing scope](PUBLISHING_1.1.md).

1. Install Android Studio, JDK 21, Android SDK Platform 36, Build Tools 36.0.0, and Platform Tools. For UI tests install an API-36 emulator image and create/start an AVD.
2. Open the project root in Android Studio. Set the Gradle JDK to 21 and the SDK path through Android Studio or `ANDROID_HOME`. `local.properties` is machine-specific and intentionally excluded from the source archive.
3. Generate a development signing key if building release. The script preserves an existing key and never overwrites it.

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export ANDROID_HOME="$HOME/Library/Android/sdk"
bash tools/generate-local-signing.sh
bash ./gradlew :app:assembleDebug :app:assembleRelease :app:lintDebug
```

For the current debug/release JVM and lint checks, run:

```sh
bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:lintRelease
```

On other platforms set `JAVA_HOME`/`ANDROID_HOME` to their local paths and use `gradlew.bat` on Windows. On Unix, `bash ./gradlew` works without an executable bit; run `chmod +x gradlew` first if using the direct `./gradlew` form shown in historical commands. Release signing reads `.signing/lattice-local.jks`, alias `lattice`, and the optional `LATTICE_STORE_PASSWORD` / `LATTICE_KEY_PASSWORD` environment variables. The development-only fallback password is `local-development-only`. **No signing key is included in the source archive.** A newly generated key cannot update an APK signed with the delivered key. Preserve/provide the same signing identity to update in place; do not uninstall or clear an existing production install to resolve a signing or test-package conflict.

Build outputs:

- `app/build/outputs/apk/debug/app-debug.apk` — `app.lattice.debug`, debuggable.
- `app/build/outputs/apk/release/app-release.apk` — `app.lattice`, R8/minified/resource-shrunk, nondebuggable.
- `app/build/outputs/mapping/release/mapping.txt` — keep with any release you distribute for crash deobfuscation.
- `app/build/reports/lint-results-debug.html` — lint report.

Install only the variant you intend:

```sh
"$ANDROID_HOME/platform-tools/adb" install -r lattice-1.1-release.apk
"$ANDROID_HOME/platform-tools/adb" shell am start -n app.lattice/.MainActivity
```

Debug and release can coexist. Benchmark targets use `app.lattice.benchmarktarget` and must not be distributed as the app.

## Connect to an engine you control

Use **Paste link**, **Scan QR**, or **Connect manually**. A complete supported `https://YOUR-HOST/auth/connect/ONE-USE-CODE` link is an **OpenCode pairing entry**, not an API base or an OpenWork workspace-discovery request. Tunnel hosts are one possible transport, not a required domain. JSON QR payloads with `code` and `urls` are also supported. Lattice requests JSON, redeems once without redirects/retries, saves the returned token encrypted as the Basic password for user `opencode`, sets service `OpenCode`, and then discovers that engine. Camera and gallery QR decoding are native; flashlight/settings recovery are available when supported. Do not put a real link or QR payload in screenshots, logs or test commands. See [the version-pinned connection audit](verification/redesign-0.3.0/CONNECTIONS.md) for expiry, storage and transport boundaries.

For a direct engine or compatible explicit proxy, enter the engine/API base address, **not** the desktop UI page, the server's Basic/Bearer credential if needed, and an optional absolute **server-side** project directory. Secrets are encrypted locally with Android Keystore. Cookie/OAuth browser scraping is not supported. Previously consumed or expired pairing links require a new link from the host; do not keep retrying them.

**Current mode boundary:** V2 Chat uses session-scoped ask-all tool rules; Work uses allow-all rules, read back before send. Affirmative Chat approvals are remembered for the server's matching request patterns; Work tools do not require approval prompts. These are backend permissions, not an operating-system sandbox. V1 inventory/history remains readable but sending deliberately fails closed under the compatibility safety policy. Mode/model/effort changes are blocked while that conversation is running. Older phase reports describe the policies of those earlier versions.

### Local development without exposing the engine to the LAN

Start a dedicated engine using its installed CLI's supported `serve --hostname 127.0.0.1 --port <port>` command. Do not replace or restart an already-running user service. Set the engine's server authentication using that installed version's documented mechanism.

For a USB-connected device, forwarding a loopback engine avoids opening a public listener:

```sh
"$ANDROID_HOME/platform-tools/adb" reverse tcp:4102 tcp:4102
```

Use `http://127.0.0.1:4102` on that device. On the standard Android emulator, a host loopback listener is reachable as `http://10.0.2.2:4102`. Explicitly enable **Allow unencrypted HTTP on a private IP** only for this controlled development path. HTTP exposes credentials and content to the network path; it is not production transport security.

### Remote access

Use a reachable HTTPS endpoint with a valid certificate, preferably over a private VPN or authenticated TLS reverse proxy. Do not bind an unauthenticated engine to the public internet. Lattice does not bypass certificates, follow pairing redirects or perform OAuth/browser-cookie login. Pairing authenticates to the OpenCode engine; explicit OpenWork host profiles use the separate flow below.

### Explicit OpenWork proxy

For an OpenWork host, choose server type **OpenWork**, enter its base URL and a supported client credential (Bearer in the pinned upstream), then select an advertised workspace. Lattice reads `/workspaces` and constructs the V2 engine base below. A direct preselected compatible proxy can instead be entered as an explicit OpenCode profile.

```text
https://YOUR-HOST/workspace/WORKSPACE-ID/opencode2
https://YOUR-HOST/workspace/WORKSPACE-ID/opencode
```

The pinned upstream exposes these mounts; native automatic workspace selection uses `opencode2`. Historical pairing inventory established seven engine projects, not seven OpenWork workspaces. Phase 4 additionally uses the existing My Openwork profile for explicitly authorized dedicated real test sessions; those results do not authorize modifying unrelated conversations or settings. Arbitrary proxy deployments still require a compatible contract. Cookie-only or OAuth-only deployments are not supported by the native profile flow.

## Test without a real account

Run the external synthetic fixture in one terminal:

```sh
python3 tools/fixture_server.py
```

It binds **127.0.0.1:4103 only**, has no provider key, and supplies 240 synthetic sessions, a 300-message history, permissions/forms, streaming, and transport-fault controls. It is never embedded in a production APK. UI tests use `10.0.2.2`, so the checked-in test configuration is for an Android emulator, not a physical-device network test.

In another terminal, with one emulator attached:

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.LatticeUiTest,app.lattice.RedesignUiTest
./gradlew :benchmark:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.benchmark.ProcessRestorationTest
./gradlew :benchmark:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.benchmark.LatticeBenchmark
```

Run device jobs **sequentially**. AGP can uninstall test targets and replace additional-test-output directories. Preserve successful raw traces/screenshots before another run. The benchmark module explicitly suppresses emulator/low-battery environment guards; remove those suppressions when moving to controlled physical-device performance validation.

An emulator restart is not automatically state preserving: `-no-snapshot-save` still permits loading an old Quick Boot snapshot. When a cold restart is needed without rolling back the current state, explicitly use both `-no-snapshot-load -no-snapshot-save`, never wipe-data, and verify expected packages/UID-scoped state before continuing. Phase 4 retained a restart incident in its evidence; its old production profile is unavailable after that snapshot load, so in-place preservation is not certified.

Do not blindly run every instrumentation method together: `ProcessRecoveryTest` requires two separate invocations with actual force-stop between; camera denial needs CAMERA revoked first; reduced motion needs animation scales zero before launch; notification denial/shortened-timeout methods require distinct setups. Preserve/restore all device settings. See the revision platform report and each test's header. A generic connected-test invocation is not equivalent to this acceptance matrix.

### Real isolated V1/V2 checks (explicit opt-in)

The live tests are hard-scoped to loopback ports **4101** (V1) and **4102** (V2), with **test-only** Basic username `opencode` and password `lattice-test-only`. Provision separate engine data/config/cache/home/workspace directories; do not point these ports at production data or reuse an existing active engine. The verified installed binaries were OpenCode 1.18.33 and OpenCode V2 2.2.6.

`LATTICE_LIVE_TESTS=1` enables real contract/lifecycle/form/permission/model checks. `LATTICE_INFERENCE_TESTS=1` additionally submits fixed public synthetic prompts/attachments to the server-advertised `opencode/big-pickle` model and invokes a project-local command. The model was advertised as free during verification; availability and pricing are not guaranteed. Inspect the server-advertised model and approve any external inference cost before rerunning. No user/provider credential is required by this project's test code.

Provision `.opencode/commands/lattice-public-check.md` in the **isolated V2 workspace only**, selecting that model and asking for the exact text `LATTICE_COMMAND_OK` without tools, before enabling the command test. The installed-version command syntax is shown in `docs/verification/lattice-public-check.md`; do not add this command to an unrelated workspace.

```sh
LATTICE_LIVE_TESTS=1 LATTICE_INFERENCE_TESTS=1 ./gradlew :app:testDebugUnitTest --rerun-tasks
```

The live suite creates dedicated sessions and deletes them in cleanup. It does not discover or authenticate to the user's active OpenWork engine. The 37-tests/no-skips result is historical 0.1.0 evidence, not the current revision total. For revision permission acceptance without inference, use `LATTICE_LIVE_TESTS=1 ./gradlew :app:testDebugUnitTest --tests '*LiveModePolicyTest' --rerun-tasks`. The historical V1 sending tests must not be interpreted as current mode-safe sending support.

## Phase 4 production-UID audit and real tests (explicit authorization only)

The `audit` variant is nondebuggable, unminified, locally release-signed and uses `app.lattice`, so instrumentation can use the installed app's Keystore without exporting credentials. Build debug and audit test targets in **separate** Gradle invocations:

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
./gradlew :app:assembleAudit :app:assembleAuditAndroidTest -PlatticeTestBuildType=audit
```

Install audit and its test APK with `adb install -r`, preserving production data. Only conflicting instrumentation packages (`app.lattice.test` / `app.lattice.debug.test`) may need removal; never remove the production app. `Phase4ServerAuditTest` exports public schema/redacted facts. `Phase4BaselineTest`, `Phase4RealContractTest`, `Phase4ForkReadTest` and `Phase4OwnedReadTest` require production UID plus `-e phase4Real true`; `Phase4RealImagesTest` additionally requires `-e phase4Images true`. Contract/image tests accept `-e phase4Model console-xing/gpt-6.1-sol` to select the advertised model without modifying saved preferences; absent that argument, a saved advertised model is required, never an unknown server-default fallback. These use the uniquely named existing My Openwork profile inside the UID, write only owned sessions and must never replay an uncertain mutation. Check each retained receipt before rerunning. Do not run them against an account without explicit permission.

Fixture camera process death uses a separate benchmark target. Real audio, lower APIs, physical/OEM/TalkBack/120 Hz and matched OpenWork latency require additional hardware/evidence; emulator success is not those criteria. The current evidence report separates transport admission, observed idle, client draw submission and physical presentation.

## Baseline Profile regeneration (isolated target)

Use the unminified, nondebuggable `baseline` target so collected rules retain original class names:

```sh
./gradlew :benchmark:connectedBaselineAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.benchmark.BaselineProfileGenerator
```

Copy the generated `*-baseline-prof.txt` from the `baseline` additional-test-output directory into `app/src/main/baseline-prof.txt`, then rebuild release and benchmark. Do not use an obfuscated collection. Inspect the rebuilt release for compiled `assets/dexopt/baseline.prof` and `baseline.profm`; current rule/asset counts belong in the revision measurement report, not the historical 0.1.0 counts.

## Package existing verified builds

After completing the Phase 5 checks above, run from the project root:

```sh
python3 tools/test-package-delivery.py
python3 tools/verify-phase5-delivery.py --snapshot
python3 tools/package-delivery.py
python3 tools/verify-phase5-delivery.py
(cd delivery/phase5 && shasum -a 256 -c lattice-0.6.0-SHA256SUMS.txt)
```

The packager refuses stale-version APK metadata and consumed product inputs newer than the APKs, copies existing debug/release APKs and release mapping, then creates allowlisted source and `phase5-0.6.0` evidence ZIPs, checksums and a manifest under `delivery/phase5/`. Debug staleness excludes `app/src/main/baseline-prof.txt`, which debug does not package; release still requires it to predate the build. Historical artifacts are preserved. The packager does not build, sign, install or contact an engine. Source includes scripts, wrapper, production/test sources, Room schema, tools, docs and retained public evidence. It excludes signing keys, machine-local settings, research dumps, engine data, build caches, raw runtime logs/databases and APKs; explicitly sanitized public receipts are included as `.txt`/`.json`. Rebuilds need the documented SDK/JDK/dependencies and a development signing key; a fresh key cannot update the existing installation.

Before the Phase 5 snapshot/package, record genuine launcher/basic-UI acceptance of the exact optimized release hash in `docs/verification/phase5-0.6.0/release/smoke.json`; compilation or an instrumentation dispatch is insufficient. The snapshot refuses replacement and freezes non-documentation inputs plus earlier deliveries/seals. Finish product/test/tool changes before freezing; a later input change invalidates the freeze and requires explicit review rather than silently overwriting it.

Earlier extracted-source results are historical, not Phase 5 acceptance. Fresh archive membership and binary checks belong in `verification/phase5-0.6.0/`. Debug byte reproducibility and semantic equivalence of differing DEX files are not claimed.

### Phase 5 opt-in recovery and preservation checks

`Phase5ImageRecoveryTest` uses only `app.lattice.debug`, a synthetic loopback fixture and two separate instrumentation invocations with an actual `adb shell am force-stop app.lattice.debug` between. Run `prepareImagesAndDraft` first, then `verifyImagesAfterForceStop`, both with `-e phase5Recovery true`. Never force-stop, clear or uninstall production for this fixture test. The saved marker must report a different PID and zero prompt requests.

`Phase5PreservationRunner` is an Android-SDK-only verify-only runner for the existing production-UID capture. It avoids the AndroidX tracing dependency that failed against the optimized app. Its witness refuses an existing after-file and must not be blindly rerun or used to overwrite the private baseline. The captured successful witness is already retained under the Phase 5 evidence. The private preference/manifest snapshot stays inside the installed UID, never in an archive.

For all instrumentation, inspect terminal status codes and the final runner receipt: `adb` host exit 0 alone does not mean the tests passed. The final 74-test suite had one explicit IME skip; its separate opt-in full-IME run failed with zero bottom inset and is not a pass.
