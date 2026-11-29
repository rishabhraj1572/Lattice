<a href="docs/assets/lattice-icon-16x9.mp4"><img src="docs/assets/lattice-icon-16x9.gif" width="800" alt="Animated Lattice app icon — OpenCode on Android"></a>

# Lattice

**A native Android client for OpenCode.** Bring conversations, server-side tools, files, and long-running work into a focused Kotlin and Jetpack Compose interface—without a WebView or a separate Lattice backend.

[![Release v1.1](https://img.shields.io/badge/release-v1.1-2563EB?style=flat-square&logo=github&logoColor=white)](https://github.com/rishabhraj1572/Lattice/releases/tag/v1.1)
[![Android 9 or newer](https://img.shields.io/badge/Android-9%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](docs/BUILD_AND_CONNECT.md)
[![Kotlin 2.2.21](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack_Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](app/src/main/java/app/lattice/ui)
[![Contributions welcome](https://img.shields.io/badge/contributions-welcome-0F766E?style=flat-square&logo=github&logoColor=white)](CONTRIBUTING.md)

[Download v1.1](https://github.com/rishabhraj1572/Lattice/releases/tag/v1.1) · [Release notes](docs/RELEASE_1.1.md) · [Build and connect](docs/BUILD_AND_CONNECT.md) · [Contribute](CONTRIBUTING.md) · [Agent guide](AGENT.md)

> **Engineering release:** v1.1 is locally development-signed, not a Play Store or production-distribution release. Lattice is independently branded and is not an official OpenCode, OpenWork, OpenAI, or ChatGPT app. You connect it to a compatible engine that you control.

## First public release

**v1.1 is Lattice's first public release** (`versionName = "1.1"`, `versionCode = 11`). It brings native Chat and Work conversations, file and camera attachments, recovery, and light/dark themes to Android.

| Included in v1.1 | What to expect |
|---|---|
| Honest activity timing | Completed Chat groups show **Thought for X seconds** using complete server-reported reasoning intervals, counting overlaps once. Complete response timing is an explicitly labelled fallback; missing timing stays **duration unavailable**. |
| Fresh cold launches | A cold launch opens a new conversation without deleting history, scoped drafts/files, recovery records, preferences, or local unread state. Resume/recreation retain the chat; explicit task notifications still open their target. |
| Theme-aware bottom fade | A non-interactive fade follows the measured composer boundary while preserving keyboard resizing, reader-owned scrolling, and jump-to-latest behavior. |

Work runs without approval prompts, Chat remembers affirmative approvals for matching server patterns, camera captures attach immediately, and unread acknowledgement is **strictly device-local**. Lattice sends no server-side read receipts. See the [v1.1 release notes and acceptance limits](docs/RELEASE_1.1.md).

## What Lattice does

- **Native conversations.** Streaming responses, Markdown, code, tables, searchable history, and reader-owned scrolling with an explicit jump to the latest message.
- **Chat and Work modes.** V2 Chat asks for tool approval and remembers affirmative decisions for matching server request patterns. Work allows tools without approval prompts. The session policy is read back before sending; these permissions are not an operating-system sandbox.
- **Clear activity, not invented reasoning.** One expandable activity group per logical Chat response. Completed rows show **Thought for X seconds**, preferring complete server-reported reasoning intervals. A response-time fallback is explicitly disclosed; missing timing stays **duration unavailable**.
- **A fresh start without losing context.** Cold launches open a new conversation. History and conversation-specific drafts/files remain available; background resume and configuration recreation keep the current chat.
- **Files and camera, built in.** Photos, file selection, immediate in-app camera attachment, image galleries, PDF previews, simplified PPTX previews, and Android document-picker saving.
- **State that survives interruptions.** Scoped drafts and prepared files, durable delivery recovery, incremental SSE synchronization, authoritative reconnect reconciliation, and optional bounded task monitoring.
- **Light and dark, keyboard aware.** A compact composer and theme-aware bottom fade follow the measured composer boundary. Unread acknowledgement stays on the device; Lattice sends no server-side read receipts.

## Screenshots

Real captures from the v1.1 verification run, resized only for documentation. Conversation and activity content is synthetic test data, not a live model demonstration. The new-chat capture is from the installed optimized release; the other captures are from the verified debug/test APKs on an API-36 emulator.

| New conversation | Light conversation | Dark conversation |
|:---:|:---:|:---:|
| <img src="docs/screenshots/v1.1/new-chat.png" width="260" alt="Lattice v1.1 new-conversation screen with Chat and Work modes and an empty composer"> | <img src="docs/screenshots/v1.1/chat-light.png" width="260" alt="Light-theme conversation with completed activity labels and a compact composer"> | <img src="docs/screenshots/v1.1/chat-dark.png" width="260" alt="Dark-theme conversation with readable messages and a bottom scroll fade"> |

| Activity detail | Docked keyboard | Immediate camera attachments |
|:---:|:---:|:---:|
| <img src="docs/screenshots/v1.1/activity-detail.png" width="260" alt="Isolated activity test surface showing the response-time disclosure and six grouped tool steps"> | <img src="docs/screenshots/v1.1/keyboard.png" width="260" alt="Multiline draft above a genuinely docked Android keyboard"> | <img src="docs/screenshots/v1.1/camera-attachments.png" width="260" alt="Two emulator camera photos attached immediately while the unsent draft remains editable"> |

The activity-detail image intentionally shows an isolated test surface rather than the complete app shell. Camera images are from the emulator, not physical-camera testing. [Screenshot provenance](docs/screenshots/v1.1/README.md) records the original captures and hashes.

## Install v1.1

1. Open the [v1.1 release](https://github.com/rishabhraj1572/Lattice/releases/tag/v1.1) and download **`lattice-1.1-release.apk`**.
2. Check it against `lattice-1.1-SHA256SUMS.txt` from the same release.
3. Install on Android 9 / API 28 or later. With ADB:

```sh
adb install -r lattice-1.1-release.apk
```

| Release identity | Value |
|---|---|
| Version | `1.1` / code `11` |
| Application ID | `app.lattice` |
| Release APK SHA-256 | `a4b45a5039359ca62237622d1ec73c726855b41260068c4a57ec78c47da09dbd` |
| Signing | Existing local-development identity; not a production signing service |

**Preserve installed data and signing identity.** An in-place update requires the same certificate. Do not uninstall or clear app data to work around a signing conflict. A release built with a newly generated development key cannot update the supplied APK. Debug builds use the separate `app.lattice.debug` package.

The release bundle also includes debug/test APKs, the exact R8 mapping, validation, checksums, and the sealed source/evidence archives. The original archives are retained as built; they are distinct from GitHub's automatically generated source ZIPs.

## Connect your engine

- Use **Paste link**, **Scan QR**, or **Connect manually**. Supported one-use pairing links authenticate to an OpenCode engine; they are not desktop-page URLs or OpenWork workspace-discovery links.
- For manual connection, provide the reachable engine/API base, its supported credential, and optionally the absolute **server-side** project directory.
- An explicit **OpenWork** profile uses a separate workspace-discovery flow. Compatible contracts are required; browser-cookie/OAuth scraping is not supported.
- Prefer HTTPS with a valid certificate or a private VPN. Never expose an unauthenticated engine to the public internet. Private-IP HTTP is an explicit development-only option.

See [Build and connect](docs/BUILD_AND_CONNECT.md) for emulator/USB networking, pairing boundaries, and isolated test setup. V1 inventory/history is readable, but V1 sending remains deliberately disabled under the compatibility safety policy.

## Build from source

### Toolchain

| Component | Project requirement |
|---|---|
| JDK | 21; Java/Kotlin bytecode target 17 |
| Android SDK | Platform 36, Build Tools 36.0.0, Platform Tools |
| Android versions | Minimum API 28; compile/target API 36 |
| Gradle / AGP | Wrapper 8.13 / Android Gradle Plugin 8.13.2 |
| Kotlin | 2.2.21 |

Open the **repository root** in Android Studio, not only `app/`. Configure the SDK through Android Studio, `ANDROID_HOME`, or an untracked `local.properties` file. Dependency versions are pinned, not claims about the newest available versions.

```sh
git clone https://github.com/rishabhraj1572/Lattice.git
cd Lattice

# Set JAVA_HOME to JDK 21 and ANDROID_HOME to your Android SDK.
# Required only for a locally signed release build; preserves an existing key.
bash tools/generate-local-signing.sh

bash ./gradlew :app:assembleDebug :app:assembleRelease
bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
bash ./gradlew :app:lintDebug :app:lintRelease
```

On Windows, use `gradlew.bat`. Signing keys, local SDK configuration, credentials, caches, and delivery archives do not belong in Git. The generated key is for local development only; keep it private.

### Synthetic UI testing

```sh
# Terminal 1: loopback-only fixture; no provider key required.
python3 tools/fixture_server.py

# Terminal 2: one Android emulator, with device jobs run sequentially.
bash ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.LatticeUiTest,app.lattice.RedesignUiTest
```

This is a basic synthetic test invocation, **not** the complete v1.1 acceptance matrix. Recovery, camera, notification, and keyboard cases require their documented separate OS-state setups. Live-backend tests are opt-in; never point them at production data or enable inference costs without explicit approval.

## Verification and known limits

The [v1.1 verification record](docs/verification/release-1.1/README.md) separates accepted runs, failed attempts, installation evidence, and unverified behavior:

| Check | Recorded result |
|---|---|
| Final debug/test APK device acceptance | **126 checks across ten groups** |
| JVM tests, each debug/release variant | **245 passed**, 13 opt-in live-backend skips; zero failures/errors |
| Lint, each debug/release variant | Zero fatal/errors; **38 retained warnings** |
| Optimized release | In-place emulator install, launch, package/signature/hash checks; UID and first-install time preserved |

These results do not establish live-backend inference, physical-camera optics, OEM/TalkBack coverage, store readiness, or reproducible builds. An intermittent PPTX image-loading timeout and earlier camera-fixture/emulator failures remain documented; passing reruns did not establish their root causes or production fixes.

Other important boundaries:

- Backend/model attachment support and real-server upload-directory/`sandbox:` compatibility are not guaranteed. Client preparation limits are not backend limits.
- Temporary Chat avoids normal local history/cache and content-bearing recovery, but the server still receives the content. Server cleanup is best effort, not guaranteed ephemerality.
- Credentials are encrypted with Android Keystore; the conversation cache is **not encrypted by this app**. This is not end-to-end encryption or biometric app locking.
- Dictation is implemented, but genuine microphone transcription remains unverified. There is no established continuous voice-conversation feature.
- Background task monitoring is optional and bounded; it is not a push-notification service.

## Project map

```text
app/                Android app, native UI, transport/storage, JVM and device tests
benchmark/          Isolated benchmark and process-restoration targets
gradle/             Pinned Gradle wrapper
tools/              Synthetic fixture, verification, and append-only release tools
docs/               Build, architecture, security, compatibility, and release notes
docs/screenshots/   Reviewed README images and their provenance
CONTRIBUTING.md     Contributor setup, testing, pull requests, and safety rules
AGENT.md            Working rules for coding agents and contributors
```

## Contributing

Contributions to documentation, tests, accessibility, compatibility, and the native Android experience are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) for setup, coding conventions, safe test workflows, bug reports, and the pull-request checklist. Start from `main`, keep changes focused, and discuss larger behavior or dependency changes before implementation.

Please preserve installed data, signing identity, historical evidence, and strictly device-local unread acknowledgement. Never include credentials or real pairing payloads in issues, screenshots, or pull requests. [AGENT.md](AGENT.md) contains the detailed behavioral invariants for human and automated contributors.

## Further reading

- [Contribution guide](CONTRIBUTING.md)
- [Architecture and state ownership](docs/ARCHITECTURE.md)
- [Security boundaries](docs/SECURITY.md)
- [Compatibility](docs/COMPATIBILITY.md)
- [v1.1 release notes and acceptance limits](docs/RELEASE_1.1.md)
- [Publishing scope and sealed-archive provenance](docs/PUBLISHING_1.1.md)

The Git repository is the maintainable source tree, not a dump of build outputs or device runtime data. Full retained raw evidence and historical source/evidence are preserved in the original release archives. Publishing documentation and resized README images were added after the sealed local v1.1 build; no APK was rebuilt or re-signed for that documentation update.
