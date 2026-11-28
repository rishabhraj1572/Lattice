# Optimized observer run 5 — third completed after observation

Original run-record SHA-256: `2a8f1b7f552de41a4ba5d233da65dd9510c7e12b7f28caf4da530d3428a33ef0`. Original run files and the generated independent report remain unchanged. `../optimized-review-1/visual-review.json` adds the scoped visual review; the generated report's `not-yet-reviewed` status remains historical, not an undisclosed acceptance edit.

## Verified identity and safety

- Isolated optimized build-1 target, non-debuggable 0.4.0/code4, exact APK SHA-256 `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`; same observer3 `2815a0e13d6a073b5f770866af382554b31c6f8bc7d41adb648a36fed16676a3`.
- Independently recomputed recorded hashes and all ten sample summaries; selected observation source maps agree before/after/current at review time. Exact target/observer/production package hashes and settings are unchanged.
- Actual selected isolated profile and endpoint read back before sends. Ten new requests/acceptances, five fresh/five second turns, all **Default**. Fixture session/variant history accumulates rather than being reset. One visible matching user node is asserted after each settled sample; offscreen/exact-ID reconciliation timing is not measured by that count.
- Production remains historical 0.3.0/code3. IME secure settings remain **1/0**, Google default recognizer unchanged. Fixture is idle with zero pending ACKs/snapshots; ten-second idle numeric counter deltas are all zero.
- Only validated owned recorder PID **13697** was signalled; exit0/pull0, no remaining `screenrecord` at independent review. No previous sends were replayed.

## Observations, not isolated client cost

| Observer metric | Median | P95 nearest rank |
|---|---:|---:|
| Click returned | 81.895 ms | 107.560 ms |
| User node observed | 101.698 ms | 132.459 ms |
| First assistant text node observed | 336.777 ms | 403.743 ms |
| Fixture inactive observed | 1,359.677 ms | 1,403.570 ms |
| Sample-window history GETs | 3.5 | 4 |
| Sample-window active-history GETs | 1.5 | 2 |

All timings begin before accessibility click dispatch and include observation/scheduling/app/network/fixture work. They are not app event-receipt-to-draw, touch-to-photon or isolated client-added costs. Ten-sample nearest-rank P95 is the maximum. `terminalObservedMs` records fixture inactivity; the later 600 ms settling wait, Stop-absence and duplicate-node checks are separate.

Whole-run history/active-history deltas **65/15** are not per-send counts. Ten process-cold `am start -W` TotalTime reports have median/max **94.5/133 ms**; ten warm **28/42 ms**. These are launch reports, not storage/OS-cold or physical useful-content measurements.

Aggregate `gfxinfo`: **570 frames**, **225 janky / 39.47%**, legacy **43.51%**, P50/P95/P99 **17/34/40 ms**. Post-interaction PSS/RSS/swapPSS **50,953/154,256/398 KB**, not peaks. App `top` snapshot **0.0%**, not active CPU or energy. These results do not satisfy a sustained60/120Hz claim.

## Visual and decoder review

Reviewed **both** overview sheets, including the previously pending second sheet: **27 nonempty `fps=1` samples**, recording **27.029733 s**. They show profile navigation, fresh/second-turn submission, incremental responses and completed controls. No matching duplicate user bubble was observed in these samples. Some frames sample bubbles during the send transition near the composer. Sparse inspection cannot measure their duration, rule out transient defects or establish integrated full-IME/menu/selector/reference-motion acceptance.

Default-null full decode exits0 with **177 non-monotonic output-DTS warnings**; explicit source encoder time base `1/90000` plus passthrough exits0 with **zero such warnings** and final progress zero dup/drop. Both retained stderr logs include the applicable metadata-track notices. The MP4 remains original and unchanged. This is not microphone/audio or physical-presentation evidence.

Copied immutable independent evidence: `../optimized-review-1/run5/`; consolidated numerical comparison: `../OPTIMIZED_COMPARISON.md`. Repeated lower observed UI latency is established within this synthetic observational scope; attribution and release acceptance remain open.
