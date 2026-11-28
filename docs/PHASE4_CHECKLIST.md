# Phase 4 implementation and acceptance ledger

Status: engineering preview prepared for delivery; Phase 4 is not fully accepted. Historical Phase 3 evidence is unchanged.

## Safety and evidence
- [x] Inspect all four supplied screenshots (symptoms, not runtime causality).
- [x] Audit submission, wire parsing, editing, composer, sidebar and dictation sources.
- [x] Securely reuse the installed **My Openwork** profile for the retained audit/baseline/probes, without exporting credentials.
- [x] Record the actual server contract; use dedicated test sessions only.
- [ ] Preserve existing drafts, profiles, conversations and workspaces end to end. Earlier API checks did not change settings; the emulator restart loaded an old Quick Boot snapshot with neither Lattice app/profile present. Local preservation is not verified; see the evidence incident report.
- [x] Archive a pre-change source snapshot and redacted baseline measurements.

## Implementation
- [x] Compact empty/unfocused composer and dismiss focus after Send/back.
- [x] Identify the reproduced floating three-line overlay without changing system settings: Gboard `More stylus options`, cycle-22 screenshot/package hierarchy. Historical screenshot ownership is not independently proven.
- [x] Aggregate logical response activity, union timing intervals and deduplicate events.
- [x] Same-session edit/regenerate with explicit destructive-tail confirmation (real acceptance below).
- [x] Explicit message-scoped fork only (real acceptance below).
- [x] Finger-tracked sidebar outside Android's back-gesture strip; velocity/interruption/haptics.
- [x] Configuration events excluded from chat/history rendering; next-generation preferences.
- [x] Remove SSE as a submission prerequisite; preserve delivery safety (real timing below).
- [x] Remove response speaker action, retain dictation.
- [x] Actionable native speech errors and service/language diagnostics (genuine audio remains open).
- [x] Temporary chat with truthful server retention/cleanup disclosure and local exclusion.
- [x] Implement native camera capture/preview/retake plus Photos/Files (device acceptance below).
- [x] Implement lazy image thumbnails, viewer, removal, progress/cancel/retry and owner-scoped restoration.
- [x] Implement 100-image client ceiling, bounded preparation and explicit unknown-backend-limit disclosure. Small repeated-image completion is verified below, not arbitrary 100-photo/model capacity.

## Verification (never infer acceptance from compilation)
- [x] Build 26 JVM regression: 172 discovered, 160 passed, 12 live-only skipped, zero failures/errors; lint zero errors, 31 warnings. Debug/release/debug-instrumentation built successfully. Build 17 and older audit results remain historical.
- [ ] Emulator functional/UI tests on current source.
- [ ] Real-server repeated/idle/reconnect/restart submission tests.
- [x] Real-server same-session editing/regeneration and selected-message forking: dedicated cycle 36.
- [x] Real-server metadata silence and fresh-client history restoration: dedicated cycle 36; no UI-presentation timing claimed.
- [ ] Real-server consolidated activity restoration across reconnect/restart.
- [ ] Genuine microphone transcription (physical device if available).
- [x] External camera process death on isolated target: cycle 18, one test passed in 18.806 s, new PID, matching draft + one prepared attachment, zero prompt requests. Other picker/attachment coverage is itemized separately.
- [x] Progressive 1/5/10/25/50/100 client preparation and small synthetic real-model tests (cycle 38); varied-photo/maximum-byte acceptance remains open.
- [ ] Baseline/after lifecycle timing, event-to-visible P95 and OpenWork comparison.
- [ ] Long history, background Work and responsive navigation.
- [x] Optimized release build/install and final read-only smoke test: cycle 46, exact installed hash, same UID/first-install time, Connected My Openwork, unchanged visible conversation/composer after menu/settings navigation. Not full storage-preservation certification.
- [x] Package source/APK/screenshots/hashes/root causes/limitations as a scoped engineering preview. Exact-content and independent archive/binary checks passed; final receipts are in `delivery/lattice-0.5.0-validation.json`. This does not close the acceptance gaps above.

## Confirmed source findings
1. `Wire.message` synthesizes visible text for model/agent/location-switched records.
2. `editMessage` and `regenerate` call `fork`; message action branching ignores selection.
3. `MessageCard` renders one ActivityCard for every reasoning block.
4. Submission requires active-list/detail/policy reads, model/agent POSTs and an SSE readiness gate.
5. Attachments are limited to five, eagerly base64-loaded into heap, and shown as filename chips.
6. Sidebar opening is restricted to an 18dp strip overlapping the system back-gesture region.
7. Empty composer expansion depends on focus even with a hidden keyboard; Send hides IME but does not clear focus.
8. Several native speech error codes collapse into the screenshot's non-actionable generic error.

These source findings alone do not establish runtime causality. Separate read-only probes establish the reproduced stale-socket path; the reproduced overlay is Gboard's stylus toolbar. The historical submission/audio symptoms are not assigned an unproven cause.

## Fresh evidence ledger (2026-11-28)
- Production-UID audit: 1 passed, 2.355 s; OpenCode V2 2.4.0; exactly one My Openwork profile.
- Original real baseline: 1 passed, 20.41 s; three sends, no duplicate user nodes or assistant errors.
- Emulator regression cycle 4: 27 passed, 1 explicit reduced-motion skip, 114.134 s.
- Camera/safety cycle 5: 12 safety passes; camera selection/launch test failed. This is not camera acceptance.
- Synthetic image preparation: 1/5/10/25/50/100 passed. At 100: 65,143,900 prepared bytes in 4,802.183 ms; 86,866,165 wire bytes streamed to a counting sink in 53.129 ms. Repeated document, not varied photographs or server/model capacity.
- Camera/viewer cycle 12 passed the viewer, camera and all 13 safety methods; Photos failed before selection. The combined attempt is not an all-green run.
- Read-only fork cycle 16: one passed in 3.016 s; correct selected boundary, one user, zero assistants, no later tail. The fork was not recreated. Corrected V2 parsing has JVM/fixture coverage and later production-UID validation in cycles 35/36.
- Real contract cycle 14: two canonical-ID prompts completed exactly once without assistant errors, then erroneous fork-response validation stopped the run before same-session edit/regenerate. That attempt remains incomplete; later cycle 36 separately verifies those mutations.
- Camera process death cycle 18 passed as described above; inspected permission/restored-draft screenshots and sanitized JSON are retained.
- Combined cycle 18 was interrupted: 65 passing statuses, 13 failures and two skips before interruption. Stale dictation observer and later emulator/fixture unreachability are retained, not counted as product acceptance.
- Cycle 21 ran zero tests: the restored Quick Boot snapshot had no isolated debug target. Cycle 22 installed only the isolated debug app: 84 passed, five failed and one skipped on build 17. Its five-send synthetic timing passed; Photos selection, replacement fixture lookup, recovery cleanup and two full-IME methods failed. The attempt is not an all-green result.
- Cycle 23 passed actual Photos selection/preview/removal/restoration (1 test, 17.81 s) and all 13 safety methods (37.001 s) after observer fixes; product target was still build 17.
- Cycles 24/25 retained the genuine New chat restoration race. Delayed text restoration reinserted consumed text, preventing the injected cleanup-failure path. Build 26 captures navigation-time ownership synchronously and guards disk attachment restoration with invalidatable owner snapshots.
- Cycle 27 on build 26 passed storage 8/8 (19.680 s) and delivery 8/8 (36.214 s), including the cleanup-failure test and new immediate-New-chat/Send regression.
- Cycle 28 on build 26: 90 passed, three failed and two full-IME skips. Safety/images/viewer/attachments/picker 23/23, Photos/camera 2/2 and five-send timing 1/1 passed; broader UI/recovery had 52 passes plus the old 2px-edge sidebar observer failure; composer/dictation had 12 passes plus two already-granted-microphone setup failures. Failures/skips remain retained; cycle 42 separately reran corrected setup/observers.
- Cycle-28 final synthetic timing reports show optimistic draws 54.175 / 38.145 / 32.948 / 34.032 / 32.178 ms and per-send receive-to-draw P95 41.065 / 46.027 / 41.954 / 35.949 / 22.988 ms. No pooled/physical-presentation or causally attributed speedup claim.
- User authorized reinstall for pairing. Cycle 33 installed and opened the current audit APK with `adb install -r`, no uninstall/clear-data. Direct pairing completed; cycle 35 passed the read-only contract audit (1.942 s) and original-fork reconciliation using corrected provenance (3.037 s), with no uncertain mutation replayed. Former local profile preservation is still not certified.
- Cycle 36 passed the dedicated real contract (1 test, 32.566 s): four exact-ID sends, selected-message fork, same-session edit/regenerate with verified prefix, fresh-client restoration and zero configuration rows. Profiles, drafts, selection and model preferences were unchanged. This is transport/history acceptance, not integrated UI timing.
- Cycle 38 passed the small-image real probe (1 test, 72.324 s): all 1/5/10/25/50/100 file counts restored exactly and completed without reported assistant errors. At 100: 1,942,106 wire bytes, 1,770.438 ms ACK and 13,452.196 ms through observed idle. The five-image response did not exactly match the requested synthetic phrase. This is not varied-photo or 128 MiB acceptance.
- Cycle 40 observed Gboard's actual stylus menu (1 test, 4.364 s), including `Show on-screen keyboard`; retained screenshots/geometry precede the full-IME observer extension. No global IME setting changed.
- Cycle 42: sidebar passed (3.715 s); composer four passed/one full-inset failure (23.436 s); dictation ten passed/one full-inset failure (77.850 s), including actual permission denial/grant and synthetic callback editing. The normal keyboard action showed floating QWERTY keys, still bottom inset 0; not docked/full-inset acceptance. Process preparation failed an obsolete `Thinking…` observer (2.096 s), so no force-stop/verification occurred. Both global IME settings were read-only and unchanged; only debug microphone permission/flags were reset. No genuine audio was supplied.
- Cycle 45 passed separate process preparation (2.658 s) and post-force-stop restoration/completion (5.918 s), using the consolidated activity observer. PID changed 13360→13471; exactly one user turn and the unsent draft remained, server interrupts stayed zero. The preparation screenshot retains a conversation-unavailable notice after fixture reset; restored/completed captures are unobscured. This is isolated synthetic recovery, not real reconnect activity acceptance.
- Cycle 46 installed the exact 4,308,803-byte optimized release in place and verified its installed SHA-256, nondebuggable flag, launcher, resumed activity, same UID 10221 and first-install time. Read-only controls/sidebar/settings inspection found Connected My Openwork and restored the same visible conversation/empty composer. Zero prompts/mutations; raw production screenshots/hierarchies are excluded from delivery. Earlier lost local state remains uncertified.
- Final offline cycle 47 passed 30 tooling tests and seven packaging tests. These do not supersede retained device failures or acceptance gaps.
- Cycle-22 full-IME attempt exposes Gboard's stylus toolbar (package/action confirmed), visible IME with zero bottom inset. It fails the full-keyboard requirement honestly; no global setting was changed to hide the toolbar.
- All six historical Phase 3 seals verified: 1,185 entries, zero missing/mismatched.
- Genuine audio, full software IME, physical/OEM/120 Hz/TalkBack and matching OpenWork latency comparison remain unverified. The newly paired production profile is available; credentials remain inside the UID/Keystore and are never reconstructed/exported.
