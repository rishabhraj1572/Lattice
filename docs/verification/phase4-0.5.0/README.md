# Phase 4 evidence — 0.5.0

**Engineering preview, not complete acceptance.** Targeted Kotlin/Compose changes; no UI redesign. Source, executable acceptance and limitations are deliberately distinguished. The [acceptance ledger](../../PHASE4_CHECKLIST.md) is authoritative for open items.

## Evidence index

| Path | Meaning |
|---|---|
| `ROOT_CAUSES.md` | Confirmed source/runtime defects, corrections and confidence boundaries |
| `LATENCY.md` | Real before/after transport samples; no established end-to-end speedup |
| `HARNESS_INCIDENT.md` | Old Quick Boot snapshot loaded on restart; former profile preservation not certified; direct re-pairing later completed |
| `tests/build-26-jvm-lint.json` | Current: 172 JVM discovered / 160 passed / 12 live-only skipped; lint 0 errors / 31 warnings |
| `tests/build-17-jvm-lint.json` | Earlier build 17; not acceptance for subsequent product changes |
| `tests/offline-tests.json` | Fresh 30 offline tooling tests and seven packaging tests |
| `tests/offline-build-26.json` | Repeated current-build tooling verification: 30 + seven passes |
| `tests/offline-final.json` | Final cycle 47 tooling verification: 30 + seven passes |
| `tests/retained-attempts.json` | Individual passing, failing, interrupted and zero-test attempts; never pooled into an all-green claim |
| `tests/cycle-28-summary.json` | Build-26 broader matrix: 90 passed, three failed, two full-IME skips; setup/observer failures retained |
| `tests/cycle-42-summary.json` | Corrected sidebar/permission reruns: 15 passes, two full-inset failures and obsolete process-preparation observer failure; six reviewed screenshots |
| `tests/cycle-45-summary.json` | Separate preparation/force-stop/recovery passed; new PID, held task/draft retained, one user turn; preparation notice caveat |
| `tests/phase3-seals.json` | All six historical Phase 3 seals, 1,185 entries, verified unchanged |
| `real/` | Sanitized audits, original baseline, after-2, read-only transport, retained cycle-14 attempt, branch reconciliation and passing cycle-36 contract |
| `images/client-preparation.json` | 1/5/10/25/50/100 sequential client preparation and counting-sink serialization; repeated synthetic document only |
| `images/real-small-cycle-38.json` | All six small synthetic image counts acknowledged/restored/completed on the real model; varied photos/maximum bytes not established |
| `camera/process-death-cycle-18.json` | External Camera2 open across actual isolated target process death, matching draft restored, no prompt sent |
| `composer/gboard-overlay-cycle-22.json` | Reproduced three-line control belongs to Gboard's stylus toolbar; zero IME bottom inset is not full-keyboard acceptance |
| `composer/gboard-menu-cycle-40.json` | Actual offered stylus-menu actions, including Show on-screen keyboard, recorded before extending the observer; no global setting changed |
| `composer/floating-keyboard-cycle-42.json` | The normal action produced floating QWERTY keys, bottom inset 0; not docked/full-inset acceptance |
| `latency/ui-cycle-22.json` | Five pre-fix build-17 synthetic sends, final per-send reports only; no pooled or physical-presentation P95 claim |
| `latency/ui-cycle-28.json` | Five build-26 synthetic sends, final per-send reports only; not a matched OpenWork comparison |
| `tests/screenshots-cycle-28.json` | Six individually reviewed current-build synthetic screenshots and hashes |
| `screenshots/` | Individually inspected synthetic UI/camera evidence; not credentials or existing conversation content |
| `release/apk-inspection.json` | Exact debug/release hashes, verified local signatures, manifest flags and compiled release baseline profile |
| `release/smoke.json` | Cycle-46 exact release replacement install/launch; same UID, Connected My Openwork, read-only menus/settings and visible-state restoration; no prompts |
| `packaging/README.md` | Input freeze and exact archive verification protocol; final validation receipt is beside the delivered archives |

Cycle 22 retained 84 passes, five failures and one skip on build 17. Cycle 23 passed the corrected Photos observer and all 13 safety methods. Cycles 24/25 exposed a genuine delayed draft-restoration race, corrected in build 26; cycle 27 passed all eight storage and eight delivery tests, including both regressions. Cycle 28 on build 26 retained 90 passes, three failures and two full-IME skips: 23 safety/image/viewer/attachment/picker passes, two Photos/camera passes, 52 UI/recovery passes, one five-send timing pass and 12 composer/dictation passes. The sidebar observer still swiped inside the reserved system-back strip; two dictation tests failed their already-granted-permission prerequisite.

Cycle 42 separately passed the corrected sidebar, four composer methods and ten dictation methods including actual denial/grant (synthetic recognition only). Both full-inset keyboard methods still failed: Gboard showed floating QWERTY keys with bottom inset 0 after its normal menu action. Process preparation failed an obsolete `Thinking…` assertion before any force-stop. After correcting that observer, cycle 45 separately passed preparation (2.658 s) and post-force-stop restoration/completion (5.918 s): a new PID restored the held task and draft without duplicate user turns or server interrupts. Its preparation screenshot retains a conversation-unavailable notice after fixture reset; restored/completed captures are unobscured. No global IME setting changed. These are not an all-green matrix or real reconnect activity acceptance.

Cycle 46 installed and launched the exact 4,308,803-byte optimized release with `adb install -r`. Installed SHA-256 matched, UID 10221 and first-install time stayed unchanged, and read-only settings showed Connected My Openwork. Controls/sidebar/settings navigation returned to the same visible conversation and empty composer with no response speaker action. No prompt, session or preference mutation was performed. Raw production screenshots/hierarchies are excluded; `release/smoke.json` contains sanitized observations only. This verifies newly paired access, not the former local state lost in the snapshot incident. Final offline cycle 47 passed 30 + seven tooling tests. A successful build or scoped smoke is not complete device acceptance.

## Real-server limits

The production-UID tests reused **My Openwork** in the installed Keystore without exporting credentials. Actual audited server: OpenCode V2 2.4.0. Only dedicated Phase 4 sessions were created or inspected. Cycle 14 completed two exact-ID prompts, then stopped on a fork-response parsing bug before edit/regenerate. Read-only cycles 16/35 proved that branch existed at the correct selected-message boundary without replaying it. Cycle 36 separately passed the corrected mutation contract in 32.566 s: four exact-ID prompts, selected-message fork, same-session edit/regenerate with verified prefix, fresh-client restoration and zero visible configuration rows. Saved profiles, drafts, selection and model preferences were unchanged. This does not measure integrated UI presentation or real reconnect activity grouping.

Cycle 38 completed all six 1/5/10/25/50/100-image probes in 72.324 s using `console-xing/gpt-6.1-sol`, default variant. Server history retained every file; no assistant errors were reported. The five-image reply did not exactly match the requested phrase. At 100, the request was only 1,942,106 wire bytes, ACK 1,770.438 ms and observed-idle 13,452.196 ms. Repeating one 640×480 synthetic image is not evidence for 100 varied photographs, visual comprehension, full-resolution quality or the 128 MiB client ceiling on the backend.

The restored emulator state had no production profile. The user authorized reinstall for direct pairing; cycle 33 installed/opened the current production-UID audit APK without uninstall/clear-data. After direct pairing, cycle 35 passed both the read-only public contract audit (1.942 s) and reconciliation of the original branch (3.037 s), including corrected fork provenance. No uncertain fork was recreated. This does not certify restoration of the former local profile. No credentials were reconstructed from private storage or chat. Genuine microphone transcription, physical/OEM/lower-API/TalkBack/120 Hz, varied-photograph/backend limits and matched OpenWork UI latency are not established.

## Privacy and historical integrity

Credentials, pairing links, private endpoints, existing conversation bodies and unrelated settings are excluded. Receipts contain only owned test IDs, timings/statuses and synthetic observations. No uncertain prompt, creation, fork or commit is automatically replayed. Temporary chat is local-retention protection, not guaranteed remote ephemerality.

Phase 3 archives, attempts and seals remain historical and unchanged. Local raw attempts stay under the excluded `.test-runtime/phase4-before-1/`; only explicitly sanitized receipts and inspected screenshots are copied here. Packaging must freeze inputs, compare exact archive membership/content, match APKs/mapping and verify historical deliveries; it must not relabel unverified criteria as passed.
