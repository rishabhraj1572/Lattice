# Agent guide

## Scope and starting point

Lattice is an independently branded native Kotlin/Jetpack Compose Android client for compatible OpenCode engines, with an explicit, separate OpenWork profile flow. There is no WebView shell, bundled production fixture, or Lattice middleware service.

Read `README.md`, `docs/ARCHITECTURE.md`, `docs/SECURITY.md`, and the current release notes before substantial changes. Current behavior is defined by production code and version-scoped evidence, not by historical phase checklists. In particular, v1.1 V2 Chat uses **ask-all** tool rules and Work uses **allow-all**; older deny-all/ask-all descriptions describe earlier releases.

Inspect the working tree and relevant tests first. Keep changes focused, preserve unrelated work, and do not redesign the app or upgrade pinned dependencies incidentally. Do not commit, push, publish releases, change remote settings, or invoke paid/live inference unless the person requested that action.

## Code map and conventions

- `app/src/main/java/app/lattice/ChatViewModel.kt`: StateFlow state, lifecycle, navigation, operations, reconciliation, and recovery ownership.
- `app/src/main/java/app/lattice/data/`: transport/wire adapters, conversation policies, models, encrypted profile storage, Room/DataStore persistence, drafts, attachments, and durable delivery.
- `app/src/main/java/app/lattice/ui/`: native Compose shell, rich content, activity cards, approvals/forms, attachments/camera, QR admission, sheets, and themes.
- `app/src/test/`: JVM tests; `app/src/androidTest/`: instrumentation tests and synthetic UI coverage.
- `app/src/benchmark/` and `app/src/baseline/`: isolated test-target setup, never production source sets.
- `benchmark/`: macrobenchmark, baseline-profile, and process-restoration journeys.
- `tools/fixture_server.py`: external deterministic loopback fixture, never embedded in a production APK.

Follow the nearest Kotlin/Compose patterns, stable IDs, coroutine ownership, normalized models, and existing UI tokens. Prefer small native changes over new frameworks. Preserve Room schemas/migrations and server metadata unrelated to Lattice. Never turn the local cache into a second authoritative server.

## Behavioral invariants

1. **Server authority and task ownership.** Navigation, recreation, backgrounding, transport disposal, and stopping a local monitor must not interrupt server work. Only an explicit user cancellation invokes the interrupt endpoint.
2. **No blind mutation replay.** Persist the canonical client message ID and recovery state before POST. Reconcile exact IDs after uncertainty; distinguish known non-delivery from an unknown outcome. Never automatically resend an uncertain message, pairing redemption, or replacement mutation.
3. **Scoped state.** Profile, URL, directory, session, draft, attachment, and async-read ownership must stay scoped. Prevent stale reads/cache restoration from overwriting newer edits or SSE-owned content. Keep incremental SSE batching/deduplication; do not introduce per-token full-history polling.
4. **Mode-aware policy.** V2 Chat asks for tools; affirmative approvals are remembered for the matching server patterns. Work allows tools without approval prompts. Read back the session policy before send; do not rewrite global/project policies. Keep V1 sending fail-closed and mode/model/effort changes blocked while active.
5. **Activity honesty.** Preserve one grouped row per logical Chat response and instruction filtering in display/copy/share. Prefer complete reasoning intervals, union overlaps, disclose response-time fallback, and show duration unavailable when neither basis is complete. Never fabricate hidden reasoning or timing.
6. **Lifecycle and local unread.** Cold launch starts a new conversation without moving historical drafts/files into it. Background resume/recreation retain the chat; explicit task notifications retain their target. Preserve history, recovery, preferences, and device-local unread state. Never add server-side read receipts.
7. **Attachments and deletion.** Preserve immediate single-press camera attachment, stale-result rejection, owner-keyed file recovery, bounded preparation, exact-origin credential isolation, and silent authoritative remote-deletion reconciliation. Do not silently truncate or split attachment requests.
8. **Reader-owned layout.** Preserve scroll ownership, jump-to-latest, IME/composer geometry, themes, and the existing top fade. The bottom fade spans the existing 20 dp gap above the measured composer column and remains non-interactive.
9. **Temporary Chat disclosure.** Keep temporary content out of ordinary local history/cache and content-bearing recovery. Do not promise server ephemerality; cleanup is best effort.

## Build and test

Use JDK 21, Android SDK Platform 36 / Build Tools 36.0.0, and the checked-in Gradle 8.13 wrapper. JVM bytecode targets 17. Keep the wrapper distribution checksum and pinned dependency versions intact unless an upgrade is explicitly in scope.

```sh
# Only if a development release-signing key is needed; never overwrites one.
bash tools/generate-local-signing.sh

bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
bash ./gradlew :app:lintDebug :app:lintRelease
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
```

Run the smallest meaningful tests for a change, then expand to affected regression groups. For UI tests, start `python3 tools/fixture_server.py` and use a dedicated emulator. Run device jobs sequentially: AGP can replace test targets and additional-test-output directories. A generic connected-test invocation is not the full acceptance matrix. Process/image recovery requires separate prepare/verify invocations with real debug-app process death; notifications, camera denial, and keyboard cases need their specified OS state. Preserve and restore all temporary device settings.

Inspect actual instrumentation success codes, `OK` counts, and final assertions. A successful ADB dispatch or host exit code alone is not a test pass. Inspect fresh screenshots when layout matters; do not use an Android transition frame or loading skeleton as settled-UI evidence. Never run opt-in live tests against an existing user service or account without explicit authorization, and disclose any potential inference cost first.

## Device and signing safety

- Release application ID: `app.lattice`; debug: `app.lattice.debug`; benchmark targets are separate. Verify the intended target before every install or force-stop.
- Preserve the existing signing certificate for in-place updates. Use `adb install -r`; never uninstall or clear production app data to fix a signing or test-package conflict.
- No signing key belongs in Git or a release archive. A new local-development key cannot update an existing differently signed installation.
- Do not export private profiles, tokens, preferences, databases, or Keystore material for diagnostics.
- If a state-preserving emulator restart is necessary, use the same AVD with both `-no-snapshot-load -no-snapshot-save`, never wipe data, and verify expected package/UID/installation continuity before proceeding.

## Secrets and network boundaries

Never commit `.signing/`, `.opencode/` private runtime configuration, SDK paths, credentials, pairing links/QR payloads, provider keys, tokens, engine data, caches, raw private logs, or device databases. Use synthetic examples and sanitized public receipts. Do not scrape browser cookies/OAuth sessions, weaken TLS validation, follow untrusted credential-bearing redirects, or open an unauthenticated engine to the public internet. Private-IP HTTP is an explicit controlled-development option only.

## Evidence and release discipline

- Earlier deliveries, failed attempts, and version-scoped evidence are append-only historical records. Never overwrite them to make a later run look clean.
- `delivery/1.1/` is a sealed local delivery. Do not rerun staging/sealing, rebuild its APKs, replace mapping/checksums, or silently regenerate its source/evidence archives.
- The v1.1 APK is version name `1.1`, code `11`, with release SHA-256 `a4b45a5039359ca62237622d1ec73c726855b41260068c4a57ec78c47da09dbd`. Publishing-only documentation/images postdate that binary. GitHub's generated source ZIP is not the sealed `lattice-1.1-source.zip`.
- `tools/verify-release11.py archive` compares the current tree with the sealed source inventory. Later README/docs edits intentionally diverge; do not treat that as permission to reseal history. Verify the unchanged sealed artifacts against their own checksums and document publishing-only differences separately.
- Put large APKs, mapping, source/evidence ZIPs, and checksums in release assets rather than Git history. Keep the maintainable code tree and reviewed screenshot derivatives in Git. See `docs/PUBLISHING_1.1.md`.
- Report exact tested variants/hashes, passes, skips, failures, warnings, and unverified cases. Retain failed evidence. A passing rerun does not establish a root cause or production fix for an intermittent failure.
- The recorded v1.1 device checks are synthetic debug/test acceptance; optimized-release coverage is install/launch/identity smoke. Do not claim live inference, physical/OEM/accessibility coverage, store readiness, speedups, or reproducible builds without new evidence.

Finish each task by stating what changed, what was actually checked, and any remaining limitation. Do not claim a remote commit, upload, tag, or release exists until its result has been verified.
