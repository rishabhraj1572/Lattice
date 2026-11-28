# Final validation scope

## Builds and identity

- Build 13 completed debug, optimized release, debug instrumentation, JVM tests and `lintDebug`. Lint reported **0 errors, 35 warnings**, not a warning-free build.
- The subsequent opt-in `Phase5ImageRecoveryTest` instrumentation build and both process-separated methods passed on the earlier debug APK. Packaging then rejected the APK timestamps because `app/build.gradle.kts` was newer. The genuine forced rebuild passed all 92 tasks and changed both APK hashes, including DEX/profile payloads; semantic equivalence is not assumed. See `packaging/fresh-build-17-hashes.json` and `packaging/rebuild-payload-diff.json`.
- Release: `app.lattice`, 0.6.0/code 6, 4,390,723 bytes, nondebuggable, R8/resource optimization enabled. Both compiled ART profile assets are present. Exact APK and mapping hashes are in `release/apk-inspection.json`.
- The release certificate matches Phase 4. No production uninstall, data clear, credential export, snapshot load, connection reset or normal-session deletion occurred during Phase 5.
- The earlier pre-rebuild SDK-only witness passed within its original scope. The **final rebuilt-binary witness failed**: UID 10221 and first-install identity were unchanged, but persisted preferences were not byte-identical to the original Phase 5 capture. The baseline had **zero prepared files**. Neither receipt establishes recovery of historical pre-Quick-Boot state or preservation of a populated attachment draft. The raw final witness is `safety/after-sdk-rebuild17.json`; install/reconciliation metadata is separate in `safety/reconciliation-rebuild17.json`.
- The final forced-rebuild release launched, showed connected status and **My Openwork**, and matched the installed APK hash. No prompt was submitted. The final private witness retained UID and first-install identity but reported a preference-byte mismatch, so full state preservation is not accepted.

## Final device suite

`tests/final-device-13.txt` contains 74 terminal test outcomes on the earlier binary. The changed debug APK was reinstalled and `tests/post-rebuild-device-18-summary.json` contains 74 terminal outcomes: **73 passed and one assumption skip**, no failures/errors; `tests/post-rebuild-device-18-index.json` preserves each class, method and status code.

| Class | Outcomes | Scope |
| --- | --- | --- |
| `Phase5SyncTest` | 16 passed | held read/history/form/approval races, targeted messages, reconnect, token-burst read counts, content search, refresh coalescing, off-page pins and disconnected local mutations |
| `Phase5ShellTest` | 5 passed | actual MainActivity, 14 dp geometry, broad home/conversation swipe, refresh preserving active work, Temporary lifecycle/finish cleanup, inline image/deduplication/reader-offset/reopen/recreation |
| `Phase4SafetyTest` | 20 passed | privacy conversion/rollback, manifests, owned cleanup and existing mutation/recovery safety |
| `Phase5SidebarTest` | 6 passed | broad finger tracking, settle/interruption/cancellation, child arbitration and exclusion regions |
| `Phase5GalleryTest` | 2 passed | actual decoding, loading/error/retry, exact-origin authentication, local/inline sources and 1/2/3/4/7/10/100-image galleries |
| `Phase4ImageViewerTest` | 1 passed | fullscreen zoom, pan and paging regression |
| `Phase3ComposerTest` | 4 passed, 1 skipped | editor focus/selection and menu regression; full IME explicitly opt-in |
| `Phase3AttachmentTest` | 5 passed | file-backed preparation and attachment ownership regression |
| `Phase3SidebarTest` | 6 passed | existing sidebar/navigation regression |
| `Phase3DeliveryTest` | 8 passed | admission/recovery/exact-ID and draft-ownership regression |

All device rows above use the API-36 arm64 emulator and isolated debug UID. They are not physical-device, production-account or genuine PC-client integration results.

## Extended process and keyboard evidence

`tests/extended-device-15.txt` retains the complete invocation, including failed convenience operations; the later successful file pull did not alter those original logs.

- `prepareImagesAndDraft` passed, followed by force-stop of **only** `app.lattice.debug`, then `verifyImagesAfterForceStop` passed on the rebuilt debug APK. PID changed 21912 → 21986. A prepared local image, a fixture history inline image and an unsent draft restored; prompt-request count stayed 0. In its JSON, `sentInlineImageDecoded` names a synthetic history image, not a prompt sent by the Android app.
- Two shell/swipe/live-image methods passed again on the rebuilt debug APK during recording. The final rebuilt-binary clip is `recordings/rebuild-17-swipe-and-live-image-synthetic.mp4` (12.32 seconds); its frame ordering and synthetic fixture content were reviewed. The earlier 8.6-second trimmed clip remains historical. Recording/settling waits are not latency samples.
- The separate `fullIme=true` run **failed**: Android reported IME visible with bottom inset 0. The full-inset assertions were not weakened and no system keyboard setting was changed to conceal the result. Active docked keyboard and genuine microphone layout remain unverified.
- The convenience launcher used the incorrect debug-relative Activity name and failed; instrumentation nevertheless launched the correct `app.lattice.MainActivity`. Two initial screenshot pulls failed because the host destination directory did not exist; subsequent explicit pulls succeeded. These are harness errors, not passing app results.
- The first rebuilt production-witness instrumentation install conflicted with the completed debug test provider. The completed `app.lattice.debug.test` package alone was removed, the production app was not uninstalled or cleared, and the verify-only witness was resumed without replaying the release install. The final witness failed preference-byte identity; that result is retained.

## Implementation boundaries

- Sidebar uses broad child-first Main-pass tracking outside Android back and composer exclusions; neutral-surface gestures are not intended to steal image/code/list/selection gestures.
- Phone composer margins are symmetric 14 dp in the tested empty, multiline, attachment, generating and post-lifecycle Temporary states. Consent display is not genuine audio capture, and a floating stylus toolbar is not a docked IME.
- Gallery rows are lazy and ordered, at most three columns (two on narrow layouts); a two-image row uses equal columns. Remote decoding is authenticated only for the scoped exact origin, has no redirects or disk cache, and has explicit loading/error/retry. Inline data takes precedence over another client's inaccessible local path.
- Incremental events use stable IDs, bounded deduplication and targeted structural reads. Independent read ownership rejects stale snapshots after structural events and acknowledged mutations. The 80 ms targeted scheduling and five-second disconnected reconciliation fallback are code policies, **not measured event-to-display latency**. Healthy SSE does not trigger busy two-second or per-token full reloads.
- History removes See all and uses lazy cursor pagination, server content search, loaded-window refresh and explicit pin/selection ownership. Refresh coalesces and does not reload the current conversation.
- Temporary identity is reversible only before first send, preserves the unsent draft/files during conversion, and is fixed afterward. Ordinary lifecycle pauses retain it. Explicit finish uses application-owned cleanup; task removal depends on the existing opt-in service. Abrupt death/force-stop/offline server can prevent or defer deletion.

## Not accepted

Genuine PC→Android and Android→PC live prompts/images/Work observation, matched cross-client latency and before/after CPU/frame/image/scroll performance, docked IME, real audio, physical/OEM/lower-API/TalkBack/120 Hz and varied-photo/backend-ceiling coverage remain open. Temporary means best-effort deletion of persisted owned IDs, **not server ephemerality**. There is no inactivity timer, hidden cleanup service or abrupt-death erasure guarantee.

Historical Phase 4 archives, checksums and validation seals remain unchanged. The Phase 5 verifier checks all 29 captured historical delivery fingerprints before publishing its receipt. No commit or push is part of this delivery.

## Packaging input reconciliation

The original 173-file `packaging/build-inputs.json` is unchanged. Only `tools/verify-phase5-delivery.py` was amended afterward to validate the final failed witness honestly. The exact original/new verifier hashes are documented in `packaging/verifier-amendment.json`; the other 172 frozen inputs, including app and build inputs, are unchanged. The verifier pins the immutable snapshot and rejects any additional change. Its standalone delivery receipt reports **package integrity**, not product acceptance, and records both the one packaging-only amendment and `finalPreservationWitnessPassed=false`. See `packaging/VERIFIER-AMENDMENT.md`.
