# Phase 5 verification — engineering preview

This is an implementation/verification record, **not a final acceptance certificate**. The release remains an engineering preview because cross-client, performance, physical-device and docked-IME acceptance is incomplete.
Phase 4 delivery files and verification evidence remain immutable.

## Safety and provenance

- Before-change allowlisted source archive and fingerprints: `.test-runtime/phase5/before/`; 148 source files and 29 delivery files. Raw installed-app screens remain private and are not included in public source/evidence archives.
- Production `app.lattice` was not uninstalled, cleared, redirected to the fixture, or restored from a snapshot during Phase 5 debug testing. Its authenticated profile stays in its own UID/Keystore. Debug tests use `app.lattice.debug` only.
- Loopback fixture: `127.0.0.1:4103` on the host, `10.0.2.2:4103` on the emulator. Test data and screenshots are synthetic.
- Device: `emulator-5554`, 1280×2856, density 480. Component screenshots have evidence-only settling waits; those waits are not latency measurements.

## Verified receipts to date

| Public receipt in this folder | Scope | Result |
| --- | --- | --- |
| `tests/final-unit-13.json` | Earlier JVM run | 189 tests; 177 passed, 12 skipped; zero failures/errors |
| `tests/post-rebuild-unit-18.json` | Fresh post-rebuild JVM run | 189 tests; 177 passed, 12 skipped; zero failures/errors |
| `tests/final-device-13-summary.json` | Earlier API-36 device suite | 74 tests; 73 passed, 1 explicit software-IME skip; zero failures |
| `tests/extended-device-15-summary.json` | Process/image recovery, recorded swipe/live-image checks, opt-in IME | image prepare/restore 1+1 passed; 2 shell checks passed; IME failed honestly with zero bottom inset |
| `tests/packaging-tests-14.txt` | Package and delivery tests | both commands passed: 9 tests and 6 tests |
| `safety/after-sdk.json` | Earlier pre-rebuild in-place witness | passed in the earlier scope; UID 10221, preferences and first-install identity preserved; prepared-file count 0 |
| `safety/after-sdk-rebuild17.json` | Final forced-rebuild in-place witness | UID and first-install identity preserved, prepared-file count 0, but `preferencesByteIdentical=false`; **failed honestly** |
| `tests/post-rebuild-device-18-summary.json` | Final rebuilt debug device suite | 74 tests; 73 passed, 1 explicit software-IME skip; zero failures |
| `tests/post-rebuild-recovery-19-summary.json` | Final rebuilt debug process recovery | new PID 21912 → 21986; image/draft restored; zero prompts |
| `release/smoke.json` | Final rebuilt release smoke | installed hash `8c865f…`; connected status and My Openwork visible; zero prompts |

Build 13 and extended Build 15 receipts apply to their original binaries. A genuine forced rebuild changed DEX/profile payloads; its hashes and diff are retained in `packaging/`. The rebuilt debug suite, process recovery, rebuilt release smoke and rebuilt release state witness were then exercised. Earlier failures remain under `tests/retained-failures/` and were not rewritten as successes. The final preservation mismatch and opt-in full-software-IME failure are retained with their evidence.

## Implementation findings

- Sidebar previously accepted opening only in a narrow strip. It now uses broad Main-pass child-first arbitration outside Android's back edge and composer exclusion regions, finger tracking, distance/velocity settling and cancellation recovery.
- Composer uses symmetric 14 dp phone margins and a readable opaque low-elevation glass fallback.
- Images use bounded cancellable Coil fetch/decode, scoped exact-origin authentication without redirects, private cache keys, no disk cache, loading/error/retry and inline-data precedence over another client's inaccessible local path. Lazy gallery rows use at most three columns; fullscreen supports zoom/pan/paging.
- History is paginated and searchable without See all; loaded-window refresh, coalescing, off-page pins and stale-response ownership are explicit.
- Synchronization uses lifecycle-owned authenticated SSE, stable event/message IDs, targeted structural reads, read ownership independent of token versions and authoritative reconnect reconciliation. Healthy token bursts do not trigger full-message reads.
- Temporary conversion keeps the same unsent draft/files, supports rollback before sending, and fixes identity after first send. It survives ordinary lifecycle pauses and recreation; explicit finish uses application-owned best-effort cleanup.
- The final isolated process boundary restored one prepared local image, one PC-origin-style inline image and an unsent draft with zero prompt requests. This proves only the synthetic debug-UID fixture path, not production cross-client integration.

## Privacy finding — important

Fresh authenticated public-contract inspection advertises **no ephemeral/nonpersistent session creation option**. No backend change has been made. Temporary sessions can be persisted by the server; this client registers its owned IDs and attempts deletion when they are idle and no longer open. This is **not true server-side ephemerality**. Abrupt process death, force-stop, unavailable network/server, and task removal without the existing opt-in service can defer or prevent cleanup. There is no inactivity expiry timer.

## Outstanding acceptance

See `docs/PHASE5_CHECKLIST.md`. The final rebuilt release retained UID/first-install identity and displayed the connected My Openwork profile, but its private witness did not preserve the captured preferences bytes; no populated attachment draft was present. Genuine cross-client image/live integration, matched performance measurements, docked software IME and physical/accessibility/OEM coverage are not established. No speedup percentage or full-release claim is justified.

## Delivery evidence

- Forced-rebuild release APK SHA-256: `8c865f62bf9b65bfbe93de69782b103969bf3c54987dd426083ec15626b7a57b`.
- The final rebuilt release smoke shows `app.lattice` 0.6.0 launching with connected status and **My Openwork** visible; no prompt was submitted. The installed APK matched `8c865f62bf9b65bfbe93de69782b103969bf3c54987dd426083ec15626b7a57b`.
- The raw failed final witness is `safety/after-sdk-rebuild17.json`; the install reconciliation is separately retained in `safety/reconciliation-rebuild17.json`.
- `recordings/rebuild-17-swipe-and-live-image-synthetic.mp4` is the final rebuilt debug recording; `recordings/swipe-and-live-image-synthetic.mp4` remains historical. Both show synthetic loopback-fixture UI, not genuine cross-client integration or latency measurements.
- The original 173-file input freeze remains intact. One packaging-only verifier amendment is pinned and disclosed in `packaging/verifier-amendment.json`; all other 172 frozen inputs and 29 historical deliveries match. Package verification does not turn the failed state-preservation witness into a pass.
- `measurements/unmatched-memory.json` and `measurements/source-before-after.json` are descriptive/non-causal records. They intentionally make no performance-improvement claim.
