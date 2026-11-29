# 🤝 Contributing to Lattice

Thanks for helping improve Lattice, an independently branded native Kotlin and Jetpack Compose Android client for compatible OpenCode engines.

The current published release is **v1.1** (`1.1` / code `11`). It is a locally development-signed engineering release, not a store-ready production distribution. Contributions should target `main`; the sealed release assets and historical verification records are not editable working copies.

## 🧭 Before you start

- Search existing [issues](https://github.com/rishabhraj1572/Lattice/issues) and [pull requests](https://github.com/rishabhraj1572/Lattice/pulls) before opening a duplicate.
- Small documentation fixes, focused regression tests, and reproducible bug fixes are useful starting points. Discuss larger UI, architecture, protocol, dependency, or permission changes in an issue first.
- Read the [README](README.md), [agent and contributor rules](AGENT.md), [architecture](docs/ARCHITECTURE.md), [security boundaries](docs/SECURITY.md), and [current release notes](docs/RELEASE_1.1.md).
- Treat older phase reports as historical evidence, not current behavior. In v1.1, **V2 Chat asks for tool approval and remembers affirmative decisions for matching server patterns; Work allows tools without approval prompts**. Session policy is read back before sending, and V1 sending remains deliberately disabled.
- Keep discussions respectful, concrete, and focused on observable behavior. State what is verified and what is still uncertain.

## 🛠️ Set up a development checkout

Fork the repository, clone your fork, and create a focused branch from an up-to-date `main`. To start from the upstream source instead:

```sh
git clone https://github.com/rishabhraj1572/Lattice.git
cd Lattice
git switch -c docs/describe-your-change
```

Use a descriptive branch name such as `fix/draft-restoration`, `test/activity-timing`, or `docs/setup`. If you cloned the upstream repository, configure your fork as the push destination before publishing your branch.

### Required toolchain

| Component | Project requirement |
|---|---|
| JDK | 21; Java/Kotlin bytecode target 17 |
| Android SDK | Platform 36, Build Tools 36.0.0, Platform Tools |
| Supported Android versions | Minimum API 28; compile/target API 36 |
| Gradle / AGP | Checked-in wrapper 8.13 / Android Gradle Plugin 8.13.2 |
| Kotlin | 2.2.21 |
| Synthetic UI tests | Python 3 and a dedicated Android emulator; API 36 matches the recorded verification environment |

Open the **repository root**, not only `app/`, in Android Studio. Set the Gradle JDK to 21 and configure the SDK through Android Studio, `ANDROID_HOME`, or an untracked `local.properties`. Keep dependency versions and the wrapper checksum pinned unless an upgrade is explicitly part of the proposed change.

```sh
# Set JAVA_HOME to JDK 21 and ANDROID_HOME to your Android SDK first.
bash ./gradlew :app:assembleDebug
```

On Windows use `gradlew.bat`. The examples use `bash ./gradlew` so an executable-bit change is unnecessary on Unix. The debug application ID is `app.lattice.debug`, separate from the release package `app.lattice`.

### Release signing is optional for ordinary development

Only when you need to build a local release variant:

```sh
# Preserves an existing local key; never commit the generated key.
bash tools/generate-local-signing.sh
bash ./gradlew :app:assembleRelease
```

A newly generated development key **cannot update an APK signed with the delivered key**. Preserve the existing certificate and use an in-place update only when signatures match. Never uninstall or clear production app data to resolve a signing or test-package conflict. Do not change signing identity, package IDs, or release version numbers incidentally.

## 🧱 Make a focused change

Follow the nearest Kotlin/Compose conventions, coroutine ownership, normalized models, and existing UI tokens. Avoid unrelated formatting, new frameworks, dependency upgrades, or broad redesigns.

| Area | Where to work |
|---|---|
| Lifecycle, navigation, reconciliation, and recovery | `app/src/main/java/app/lattice/ChatViewModel.kt` |
| Wire contracts, policies, storage, drafts, and attachments | `app/src/main/java/app/lattice/data/` |
| Native Compose UI and system integrations | `app/src/main/java/app/lattice/ui/` |
| JVM regression tests | `app/src/test/` |
| Instrumentation and synthetic UI tests | `app/src/androidTest/` |
| Isolated performance and restoration targets | `benchmark/`, `app/src/benchmark/`, and `app/src/baseline/` |
| External loopback-only test fixture | `tools/fixture_server.py` |

### Behavioral invariants

- **Keep server work server-owned.** Navigation, recreation, backgrounding, and local monitoring changes must not cancel remote tasks. Only explicit user cancellation interrupts work.
- **Never blindly replay a mutation.** Preserve canonical client message IDs and durable recovery before dispatch. Reconcile exact IDs after an uncertain outcome; do not automatically resend prompts, pairing redemptions, or replacement operations.
- **Keep state scoped.** Profile, URL, directory, conversation, drafts, attachments, and asynchronous reads must retain their ownership. Preserve Room schemas/migrations, unrelated server metadata, and incremental SSE synchronization.
- **Preserve mode-aware permissions.** Keep V2 Chat ask-all, remembered affirmative Chat approvals, Work allow-all, and policy read-back before send. Do not rewrite global/project rules or describe backend permissions as an operating-system sandbox.
- **Keep activity honest.** One group represents one logical Chat response. Preserve instruction filtering in display/copy/share, union overlapping complete reasoning intervals, disclose response-time fallback, and report unavailable timing rather than inventing it.
- **Preserve lifecycle and local unread state.** Cold launches start a new chat without deleting history or moving another conversation's drafts/files into it. Resume/recreation retain the current chat; explicit notifications retain their target. **Never add server-side read receipts.**
- **Preserve native interaction.** Keep immediate camera attachment, owner-keyed file recovery, silent authoritative deletion reconciliation, reader-owned scrolling, jump-to-latest, keyboard/composer geometry, and non-interactive fades.
- **Do not weaken privacy boundaries.** Preserve exact-origin credentials, TLS verification, no credential-bearing redirects, and temporary-chat exclusion from ordinary local history/cache and content-bearing recovery. Temporary Chat is not guaranteed server ephemerality; the local conversation cache is not encrypted by this app.

See [AGENT.md](AGENT.md) for the complete working rules.

## 🧪 Test your change

Run the smallest relevant regression first, then expand to affected checks. For normal code changes, the baseline JVM and lint commands are:

```sh
bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
bash ./gradlew :app:lintDebug :app:lintRelease
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

If release-specific code or shrinking is affected, also build and validate the release variant using your own local development key. Documentation-only edits need link, command, version, screenshot-path, and rendered-Markdown checks; do not rebuild or reseal existing releases merely to update documentation.

### Synthetic UI checks

In one terminal, start the external fixture:

```sh
python3 tools/fixture_server.py
```

It listens only on host loopback `127.0.0.1:4103` and needs no provider key. With one dedicated Android emulator attached, run the basic synthetic groups in another terminal:

```sh
bash ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=app.lattice.LatticeUiTest,app.lattice.RedesignUiTest
```

The checked-in fixture tests use the emulator host address `10.0.2.2`; this is not a physical-device network test. Run device jobs **sequentially** because AGP can replace test targets and additional-test-output directories. Preserve receipts and screenshots before starting another device run.

This command is **not the complete v1.1 acceptance matrix**. Process/image recovery requires separate prepare/verify invocations and real debug-app process death. Camera denial, notifications, keyboard, and reduced-motion cases require their documented OS state. Restore temporary settings afterwards. Use the [build and test guide](docs/BUILD_AND_CONNECT.md) and [version-scoped verification record](docs/verification/release-1.1/README.md), and inspect each test's setup before running it.

Do not run production-UID audit tests, live-backend tests, or inference tests without explicit authorization. Never reuse a production engine's data, credentials, or active service for tests. Approve any inference cost before enabling opt-in flags; a model once described as free is not a pricing guarantee.

### Report what actually happened

- Record the commands, variant, relevant test class/group, device/API, and result. If a check was not run, say so and explain why.
- Inspect runner terminal status, `OK` counts, and final assertions. An ADB dispatch or host exit code of zero alone is not a device-test pass.
- For UI changes, inspect settled light/dark and relevant keyboard/scroll states. Use synthetic content, describe the capture environment, and retain original-image provenance.
- Preserve failed attempts as well as passing reruns. Do not turn skips or retained lint warnings into passes, or infer a root cause from an intermittent test passing later.
- Existing v1.1 results are historical: 126 debug/test device checks; 245 JVM passes with 13 opt-in skips per variant; zero lint fatal/errors with 38 warnings per variant. They are not acceptance for a new commit. Optimized-release coverage is install/launch/identity smoke only, not live inference, physical-camera/OEM/accessibility coverage, store readiness, or reproducible builds.

## 🐛 File a useful bug report

Include the app version/code and build variant, Android version/device or emulator, sanitized engine/version information when relevant, reproducible steps, expected behavior, actual behavior, and whether the issue survives a reconnect or app resume. Include the smallest synthetic example, screenshot, or redacted error that explains the issue.

Never attach private conversations, profiles, credentials, real pairing links/QR payloads, provider keys, raw device databases, or unreviewed logs. Do not erase app data just to simplify reproduction. For security-sensitive reports, keep exploit details and secrets out of public issues; check the repository's [Security page](https://github.com/rishabhraj1572/Lattice/security) for an available private reporting route. If none is available, request a private contact without posting sensitive details. See [security boundaries](docs/SECURITY.md) for the implemented controls and limits.

## ✅ Pull-request checklist

- [ ] The change has one clear purpose, with an issue link or concise rationale and summary.
- [ ] The branch is based on current `main`; the diff contains no unrelated work or incidental version/dependency changes.
- [ ] Relevant tests were added or updated; exact checks and any skips, failures, warnings, or unrun checks are reported.
- [ ] UI changes include reviewed synthetic screenshots and describe theme, keyboard, and device coverage where relevant.
- [ ] Documentation and compatibility disclosures match the implemented behavior and tested scope.
- [ ] State ownership, uncertain-delivery recovery, Chat/Work policy, signing identity, and device-local unread acknowledgement remain intact.
- [ ] No secrets, signing material, machine-local configuration, build outputs, or private runtime data are included.
- [ ] Historical evidence and sealed releases remain unchanged; new evidence is stored separately and accurately scoped.
- [ ] Third-party code/assets have clear provenance and permission to include; any licensing question is raised before inclusion.

Push your branch to your fork and open a pull request against `rishabhraj1572/Lattice:main`. A concise title such as `fix: preserve draft ownership on reconnect` or `docs: clarify emulator setup` helps reviewers; no additional commit-message tooling is required. Explain the user-visible effect, important tradeoffs, and remaining limits. Human and AI-assisted contributions follow the same review, testing, and privacy requirements.

## 📦 Keep releases and evidence intact

Only maintainable source, reviewed documentation, tests, and approved screenshot derivatives belong in Git. Never commit `.signing/`, private `.opencode/` configuration, `local.properties`, SDK paths, caches, engine data, APKs, R8 mapping files, or delivery ZIPs. Large versioned binaries and sealed archives belong in release assets, not pull-request diffs.

`delivery/1.1/` and earlier deliveries are sealed historical records. Do not rerun staging/sealing, replace their APKs/mapping/checksums, rewrite acceptance evidence, or move an existing release tag to include later documentation. README and contributor-guide changes intentionally postdate the sealed binary; they do not justify rebuilding, re-signing, or resealing it. GitHub's generated source downloads are distinct from the original `lattice-1.1-source.zip` asset.

See [publishing scope and archive provenance](docs/PUBLISHING_1.1.md). Preserve failed attempts and prior deliveries; add new, sanitized evidence rather than replacing history.
