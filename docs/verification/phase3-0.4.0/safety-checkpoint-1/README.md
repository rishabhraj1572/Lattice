# Phase 3 safety and preferences checkpoint

27 November 2026. **Not a release, final acceptance, or performance-improvement claim.** Tests ran sequentially on Android 16 ARM64 `emulator-5554`, 1280×2856 at density 480. The historical production package remains 0.3.0/code 3; Gradle installs/removes separate debug/test packages. Backend cases use only the synthetic fixture at port 4103. No original live connection/task was used.

## Retained evidence

`test-totals.json` is derived from the included JUnit XML. `SHA256.json` hashes the copied evidence files (not this explanatory README or itself). Raw logs/full outputs and rejected runs remain in `.test-runtime/`; the copies here intentionally exclude broad Android logcat.

| Run | Result | Scope |
| --- | --- | --- |
| `phase3-delivery-device-2` | 7 passed | ACK hold/drop, completed-before-ACK refresh, held-send return, navigation/profile ownership, preparation failure without POST; exact-ID reconciliation |
| `phase3-send-storage-device-2` | 5 passed | Immutable constructor-injected persistence failures; recovery before network and preservation of exact acknowledged identity |
| `phase3-sidebar-tap-before-1` | 1 failed, expected reproduction | Settled drawer swallowed child button tap: expected 1, observed 0 |
| `phase3-sidebar-tap-after-1` | 5 passed | New pointer-button regression plus four continuity/interruption/edge-drag cases |
| `phase3-preferences-device-2` | 4 passed | Actual variants/persistence/V2 application and diagnostics integration; captures were too early for settled-state visual proof |
| `phase3-preferences-device-3` | 4 passed | Adds rendered chip/slider state assertions and settled captures, including diagnostics on after activity recreation |
| `jvm/` | 148 total: 136 passed, 12 skipped; 21 suites | Latest counted results, from the storage-compile checkpoint; predates newest sidebar/evidence-helper changes, not a fresh whole-source run |

The delivery pre-fix duplicate is preserved in `.test-runtime/phase3-delivery-before-1-results/`. Storage run1's overly strict assertion is preserved in `.test-runtime/phase3-send-storage-device-1-results/`: blank or `Submitted · syncing…` is legitimate between exact ACK and authoritative snapshot. Earlier failed preferences navigation runs remain preserved; the later isolated before/after pointer test establishes stale sidebar drag interception, not a demonstrated application crash.

## Visual review

All nine run3 screenshots are retained at full resolution in `phase3-preferences-device-3/captures/`; `contact-sheet.jpg` is an index. Reviewed the selector and recreated-enabled disclosure at full resolution, plus all nine in the sheet. The thoughtful label/chip/slider agree, the disclosure is visible with both off and recreated-on switch states, and the settings/sidebar bounds remain readable in these default-size scenes. The synthetic profile label is explicitly local-only.

Run2's selector capture still showed Default despite the ViewModel assertion already reading thoughtful. Its settings captures also caught entering windows. No production selector change was justified by those frames. Run3 asserts the actual rendered selected chip and slider state, then uses an explicitly unmeasured 350 ms/idle pause before screenshots. Those evidence pauses occur outside measured sends. These static captures do **not** establish reference-matched motion, touch latency, physical presentation, large-font fit or all-viewport accessibility.

## Timing integration, not an optimized benchmark

Each run retains five incremental reports for **one synthetic debug send**, not five independent samples. Values below are the final report, in milliseconds from the same monotonic start except the expressly interval/P95 columns.

| Run | Feedback state | Optimistic Compose draw | Prompt submission | ACK | First text received | First text Compose draw | Received-to-draw P95 | Completion | Terminal reconciliation |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| preferences device2 | 0.385 | 20.267 | 80.886 | 82.843 | 145.091 | 163.857 | 85.644 | 1348.296 | 1560.610 |
| preferences device3 | 0.861 | 63.541 | 241.081 | 250.485 | 313.065 | 385.832 | 97.236 | 1518.874 | 1639.596 |

These runs establish that actual send/UI/draw/completion/reconciliation paths produce timing-only reports. The schema/content checks reject prompts, audio, credentials, URLs and conversation/model identifiers. The suite also verifies default-off disclosure, toggle storage/recreation, disabled-send silence and invalidation of queued reports/associations on disable or connection change. It does not delete old Android logs or assert their retention duration.

The observed event-to-draw P95 values **exceed the <50 ms target**. Draw attribution covers observed coalesced message draws, not every event or offscreen content, and means Compose submission, not physical display. Synthetic localhost backend delay, debug/instrumentation and emulator scheduling make these observations unsuitable for comparing against the historical external-release baseline. Network transit and backend compute are not isolated by these numbers. No Phase 3 optimized APK, matched after-measurement or latency improvement exists at this checkpoint.

## Next gaps

On-device dictation permission/ownership/Stop/transcribing and genuine audio acceptance; actual picker UI lifecycle; current-source JVM/lint/full regression suites; optimized-release matched performance and integrated reference recordings; physical/TalkBack/OEM/120 Hz coverage; strict payload reproduction and final exact-source/APK packaging remain open. See `docs/PHASE3_CHECKLIST.md` for the ordered work.
