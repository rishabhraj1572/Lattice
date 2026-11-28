# Native Android client — execution checklist

Brand: **Lattice**. Native Kotlin/Compose client; no OpenAI affiliation.

## Current Phase 8 — 0.8.0

In-app PPTX preview, progressive streaming/gradient, cached-chat loading, top fade
and Markdown-link fixes are tracked in [docs/PHASE8_CHECKLIST.md](docs/PHASE8_CHECKLIST.md).
Final synthetic acceptance: 39/39 full and 15/15 targeted emulator tests passed;
each debug/release JVM run passed 204 tests with 12 opt-in live skips and no
failures/errors. Source stays uncommitted/unpushed. Packaging is append-only in
`delivery/phase8/`, followed by independent archive checks and an in-place main
app update; external receipts in that folder record those later results.
All 45 historical delivery files remain unchanged. No uninstall, data clear,
production credentials or normal conversations are used in feature validation.

## Historical Phase 5 — 0.6.0
Track targeted sidebar/history, composer alignment, authenticated image galleries, incremental synchronization and Temporary Chat lifecycle in [docs/PHASE5_CHECKLIST.md](docs/PHASE5_CHECKLIST.md). This is an engineering preview with explicit acceptance gaps, not a complete acceptance claim. Phase 4 remains historical and immutable.

## Historical revisions
The 0.1.0 delivery below and [connectivity revision](docs/REVISION_CHECKLIST.md) are historical. Do not interpret previous passing tests as acceptance of Phase 4.

## Research and contract verification
- [x] Inspect workspace (initially empty), Android SDK, JDK, emulator, installed OpenCode.
- [x] Read current OpenCode client and API documentation.
- [x] Inspect packaged OpenWork integration code without reading private configuration.
- [x] Verify that OpenWork has separate V1 and V2 engines and workspace proxy routes.
- [x] Read current official ChatGPT mobile design guidance and screenshots.
- [x] Capture installed V1/V2 OpenAPI contracts using isolated test servers.
- [x] Pin compatible stable Android dependencies and generate Gradle 8.13 wrapper.

## Implementation
- [x] Android Studio project, reproducible Gradle wrapper, local-development release signing setup.
- [x] Native onboarding, connection test, server profiles, encrypted credentials.
- [x] V1/V2 API adapters, contract detection, dynamic server capabilities and projects.
- [ ] Automatic OpenWork workspace discovery/auth (explicit engine/proxy profiles implemented).
- [x] Lifecycle SSE, bounded reconnect backoff, authoritative reconciliation, local Room cache.
- [x] Home, conversation, history/search/archive, model/agent/variant pickers (UI implemented; validation below).
- [x] Message actions, attachments, dictation, read-aloud, native rendering (platform-dependent voice).
- [x] Tool details, permissions, questions/forms, diffs and child sessions (validation below).
- [x] Settings, appearance, connection status, recovery.
- [x] Baseline profile and Macrobenchmark modules; valid unminified profile generated and integrated.

## Verification and delivery
- [x] Debug and optimized release compiled; complete final JVM/live run passed 37 tests with no skips.
- [x] Unit and mock HTTP contract/security/rendering/form tests.
- [x] Real isolated V1/V2 lifecycle, free-model replies, forks, SSE rename and V2 forms.
- [x] Ten Compose UI tests passed, including 240-session/300-message histories, cached HTTP-503 reconnect and cross-client deletion.
- [x] Expanded live permissions/model/agent/commands/attachment/cancellation tests passed.
- [x] Ten-test UI rerun passed with refreshed screenshots and true TCP/SSE-drop recovery.
- [x] Actual out-of-process force-stop/new-PID/offline restoration check passed after correcting editable-field test targeting.
- [x] Release build, verified signature/profile/provisioning inspection, install, launch and native smoke tests.
- [x] Actual startup/scroll Macrobenchmarks, release memory snapshots, and exact APK sizes retained.
- [x] Fourteen screenshots, architecture/security, build/server instructions, feature matrix, verification report.
- [x] Clearly record incomplete automatic discovery, production/account/device paths, and preview status.
- [x] Package clean source/APKs/mapping/checksums, verify delivery paths/signatures, and rebuild a clean source-archive extraction offline with a fresh development key.

## Historical initial execution phase — 2026-11-28
- Corrected baseline collection passed; 25,317 original-name rules (1,091 app rules) copied to `app/src/main/baseline-prof.txt`. Do not use the earlier obfuscated output.
- Final full build/live/JVM/lint run: `.test-runtime/final-tests-build.log`; 37 JVM/live + 10 UI tests passed. Refreshed UI run `.test-runtime/final-ui-captures.log` passed all ten again.
- Two optimized Macrobenchmarks passed; raw JSON/messages/eight traces retained. Initial-display median 166.95 ms; history-scroll CPU frame P95 6.83 ms. Startup-frame overruns remain documented.
- Corrected restoration test `.test-runtime/restoration-corrected.log` passed, confirming real death/new PID and cached draft/content offline. Earlier failure was a no-op text entry into a Compose wrapper, not a proven persistence failure.
- Signed R8 release smoke passed onboarding, rich history, streamed send, and 300-message view. Median PSS 49.11 MiB idle / 50.11 MiB large conversation; release APK 3,712,667 bytes.
- Delivery artifacts, mapping, manifest, and checksums are under `delivery/`. Source-archive rebuild passed debug/release, 27 offline unit tests (10 live tests intentionally skipped), and lint with four warnings/no errors; 108 tasks executed with build cache disabled. All 60 release ZIP entries outside `META-INF` matched. Evidence is under `docs/verification/packaging/`.
- Documentation is under `docs/`. Remaining product/account/device limitations stay explicit; do not run multiple device test jobs concurrently.
- Existing authenticated engines on ports 54980/55005 remain untouched; real-account sync is unverified.

## Phase 5 final record
- Final JVM/build/device receipts and sanitized evidence are under `docs/verification/phase5-0.6.0/`; delivery outputs are under `delivery/phase5/`.
- Final device coverage is 73 passed plus one explicit software-IME skip out of 74; the opt-in docked-IME run failed with a zero bottom inset and remains unresolved.
- The optimized 0.6.0 release retained the production certificate and launched with the authenticated My Openwork profile visible. The preservation witness covers only the captured pre-install state and contained zero prepared files.
- Cross-client PC↔Android integration, matched performance and physical/accessibility/OEM coverage remain unverified.

## Constraints discovered
- Installed CLI `opencode`: 1.18.33. A separate `opencode2` binary is bundled.
- Existing OpenWork engines are authenticated; do not extract their secrets.
- Test against dedicated isolated servers, never alter the user's current sessions.
- Android SDK has API 34, 35 and 36; Pixel_9_Pro API 36 AVD is available.
- Official ChatGPT has a gradual Home/Explore rollout and a classic drawer layout.
  Preserve the requested drawer/chat interaction and provide a native Explore surface
  for actual OpenCode capabilities, not simulated ChatGPT-only tools.
