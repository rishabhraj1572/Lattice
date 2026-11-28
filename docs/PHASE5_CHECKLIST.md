# Phase 5 — implementation and acceptance ledger

Started 2026-11-28. Phase 4 archives, seals and its input freeze are immutable.
Unchecked acceptance means **not yet verified**, even if implementation exists.
Status: implementation complete; final rebuilt-binary reconciliation and packaging in progress; **engineering preview, not an accepted release**.

## Safety
- [x] Inspect supplied WhatsApp screenshot; keep original attachment unchanged.
- [x] Confirm installed production package `app.lattice`, UID 10221, version 0.5.0, nondebuggable; preserve signing configuration.
- [x] Capture credential-free pre-change source/delivery fingerprints and device baseline (148 source/29 delivery files; private runtime evidence retained separately).
- [ ] Final forced-rebuild in-place release witness preserves authenticated **My Openwork** state byte-for-byte. The release retained UID and first-install identity and showed the connected profile, but the final witness reported `preferencesByteIdentical=false`; the earlier pre-rebuild witness remains historical and had zero prepared files.
- Never clear production data, uninstall production, load emulator snapshots, export credentials or delete normal user conversations.
- Use dedicated owned test conversations. Never replay an uncertain mutation.

## Implementation and real acceptance
- [ ] Broad, interactive, interruptible sidebar dragging on home and conversation; distance/velocity settling; button still works.
- [ ] Gesture arbitration: vertical lists, code scrolling, image viewing, text selection, composer and Android back edge.
- [ ] Centred composer with approximately 12–16 dp phone margins in empty/focused/multiline/IME/attachment/dictation/generating states; readable glass.
- [ ] Real image rendering: draft, sent, reopened, restarted, PC-origin and live events; bounded decode; explicit loading/error/retry.
- [ ] Left-aligned gallery above right-aligned text; up to three columns; ordered lazy rows; 1/2/3/4/7/10/100; viewer zoom/pan/paging.
- [ ] Authenticated lifecycle-owned event subscription and stable-ID incremental cross-client updates.
- [ ] User/assistant creation, text/reasoning/tools/status/permissions/attachments/session rename/delete events.
- [ ] Deduplicate/reorder safely; targeted reconnect reconciliation; preserve draft/scroll; no per-token full reload.
- [ ] Real PC→Android and Android→PC integration, disconnect recovery, PC images, Work observation; event-to-draw measurements.
- [ ] Remove See all; lazy complete history, ordering/pins/search/incremental pagination/selected state.
- [ ] Sidebar pull-to-refresh coalesced, stays open, preserves selected conversation/draft/running work.
- [ ] Temporary toggle only on new Chat home; identity immutable after sending; absent from normal sidebar.
- [ ] Temporary lifecycle: survives inactivity/Home/background/network/recreation/settings/viewer; cleanup on navigation/explicit exit/task removal.
- [x] Inspect actual backend persistence/ephemeral support; disclose unsupported privacy and abrupt-kill limitations without server changes (fresh authenticated read-only audit; see verification report).
- [ ] Performance before/after: gestures, event-to-display, cross-client, image load, sidebar scroll, CPU/memory/streaming.
- [ ] Regression tests; native Kotlin/Compose; preserve Phase 4 behaviour.

## Delivery
- [ ] Optimized same-signed release APK, isolated debug APK, project source, scoped evidence, screenshots, synthetic swipe/live-sync recording, checksums and test receipts packaged separately under `delivery/phase5/`; final rebuilt-binary archive verification is still pending.

## Initial source findings (not acceptance)
- `SlidingSidebar`: opening begins only in 24 dp strip beyond the Android back edge; parent consumes Initial-pass horizontal events there.
- `ChatShell`: 36 dp composer margin without keyboard on ordinary phones versus 12 dp with keyboard.
- `AttachmentStrip`: bare `AsyncImage` with no error/retry state, no data-URI decoder, no scoped authenticated remote fetch; message gallery is a single lazy horizontal row.
- `LiveMessages`: streaming assistant-only reducer; user creation/files and structural changes rely on whole-state refresh; foreground refresh also runs every 2 s while busy even with healthy SSE.
- Sidebar truncates history to five entries behind See all; no pull-to-refresh.
- Temporary chat was a sidebar action; cleanup is owned-ID deletion after persistence, not genuine server ephemerality. Fresh contract investigation is now complete; no nonpersistent creation option is advertised.

## Verified subsets (not a substitute for the remaining acceptance above)
- [x] Build 4: 189 JVM tests, 177 passed/12 skipped, no failures/errors.
- [x] Build 4: all 15 presentation tests passed (`Phase5SidebarTest`, `Phase5GalleryTest`, `Phase3SidebarTest`, `Phase4ImageViewerTest`). Broad neutral-surface drag, interruption/cancellation, child arbitration, actual decoding, retry, viewer zoom/pan/paging and 1/2/3/4/7/10/100 synthetic images are covered.
- [x] Build 4: all 32 synchronization/safety tests passed (`Phase5SyncTest`, `Phase4SafetyTest`). Held-response races, reconnect, stable IDs, no per-token reload, history pagination/search/pins/coalescing, privacy conversion and rollback are covered.
- [x] Build 5: both gallery tests and two full-MainActivity Temporary lifecycle cases passed, including recreation/settings/viewer/network loss and explicit Activity-finish deletion of an owned idle fixture session.
- [x] Build 7: `OK (43 tests)` across synchronization, full shell, composer, attachments, sidebar and delivery; 42 passed/one opt-in software-IME skip. Includes four new local-mutation/history ownership races without SSE.
- [x] Build 8: all 33 full-shell/safety/sidebar/gallery/viewer tests passed. Incoming synthetic other-client inline image decoded live, after reopening and after Activity recreation; duplicate event produced one row and HTTP reconciliation preserved the earlier-message reader offset/draft.
- [x] Full-shell geometry is exactly 14 dp left/right on this emulator for empty home, focused multiline, attachment, generating and post-lifecycle Temporary states. This does not establish a docked software IME or active microphone layout.
- Failed receipts retained: incorrect microphone/visibility selectors and an invocation naming nonexistent `Phase4DeliveryTest`.
- [x] Reconcile final JVM/device/extended receipts against the forced-rebuild APKs: 74-device suite = 73 passed/1 explicit IME skip/0 failures; process recovery and two recorded shell/image checks passed; rebuilt release smoke showed connected My Openwork; the preservation witness failed preference-byte identity and the docked-IME failure remains open.

## Final Phase 5 reconciliation
- [x] Final Build 13 JVM run: 189 tests, 177 passed, 12 skipped, zero failures/errors; final debug/release/instrumentation build and `lintDebug` completed.
- [x] Final device suite on the API-36 emulator: 74 tests, 73 passed, one explicit software-IME skip, zero failures. Broad home/conversation swipes and incoming-image live/reopen/recreation checks passed.
- [x] Extended isolated debug-UID checks: image plus unsent draft restored after a real force-stop/new-PID boundary; two recorded shell/image checks passed; production package was not altered.
- [x] Packaging unit tests passed; final archive verification is append-only and retains the earlier failed receipts.
- [ ] Full docked software-IME acceptance remains open: the opt-in run observed `visible=true` but `bottom=0`, and failed rather than treating a floating keyboard as docked.

## Explicit remaining limits
- Isolated debug-UID HTTP/SSE and synthetic pixels are not genuine PC/Android production acceptance.
- No docked software-IME, real audio, physical/OEM/lower-API/TalkBack/120 Hz acceptance yet.
- No matched causal before/after performance claim, no varied-photo 128 MiB backend acceptance, no force-stop/process-death cleanup guarantee.
- Phase 4's original pre-Quick-Boot local state was lost historically; later in-place installs cannot establish its preservation.
- The image/restart, swipe and live-image receipts use a synthetic loopback fixture and isolated debug UID; they are not genuine PC↔Android or production-account integration.
