# Optimized observer run 4 — second completed after observation

Original run-record SHA-256: `7bb91ce12a529e15c103028c9632f8de00565c2dac80831d4475d84ff042989a`. The original run folder and generated independent report are unchanged. The independent report's historical `visualReviewStatus=not-yet-reviewed` is superseded **only for the scope below** by `../optimized-review-1/visual-review.json`; it was not silently changed into acceptance.

## Verified identity and safety

- Same exact optimized build-1 target as run3: isolated `app.lattice.benchmarktarget`, non-debuggable 0.4.0/code4, APK SHA-256 `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- Same observer3 APK, SHA-256 `2815a0e13d6a073b5f770866af382554b31c6f8bc7d41adb648a36fed16676a3`. All recorded input hashes, ten sample rows and summary statistics were independently recomputed. Selected before/after/current source maps match the observation provenance.
- Selected profile/endpoint read back as `Benchmark · synthetic fixture` / `http://10.0.2.2:4103`. Ten new requests and ten acceptances, five fresh/five second turns; all variants **Default**. No replay or fixture reset. The visible matching user-node count is exactly one after each settled sample; this is not an all-history reconciliation proof.
- Production remains 0.3.0/code3 with unchanged APK hash. Target/observer packages, secure IME settings **1/0** and default recognizer are unchanged. Fixture ends idle without pending ACKs/snapshots. All ten-second idle numeric counter deltas are zero.
- Recorder PID **10733** was validated against its own command line, signalled only by its owner, exited0 and was pulled successfully. Independent review found no remaining `screenrecord`.

## Observations, not isolated client cost

| Observer metric | Median | P95 nearest rank |
|---|---:|---:|
| Click returned | 87.493 ms | 90.692 ms |
| User node observed | 116.057 ms | 182.451 ms |
| First assistant text node observed | 303.488 ms | 354.557 ms |
| Fixture inactive observed | 1,360.503 ms | 1,374.573 ms |
| Sample-window history GETs | 3.5 | 4 |
| Sample-window active-history GETs | 1.5 | 2 |

These are monotonic accessibility/polling observation upper bounds from immediately before click dispatch. They include observer, scheduler, app, network and fixture work; they are not app receipt-to-draw, physical presentation or isolated client-added latency. With ten samples nearest-rank P95 is the maximum. `terminalObservedMs` ends at fixture `active=0`; a later 600 ms wait, Stop-absence and one-visible-user-node checks are not included in that timestamp.

Whole-run history/active-history deltas **65/15** include navigation/startup outside sample windows. Ten process-cold `am start -W` TotalTime reports have median/max **77.5/94 ms**; ten warm reports **24.5/32 ms**. They are not storage/OS-cold startup or time to useful content.

Aggregate `gfxinfo`: **558 frames**, **201 janky / 36.02%**, legacy **24.37%**, P50/P95/P99 **17/30/40 ms**. Post-interaction PSS/RSS/swapPSS **50,429/153,536/398 KB**, not peaks. One post-interaction app `top` sample is **0.0%**, not active-interval CPU or energy. No sustained60/120Hz claim follows.

## Visual and decoder review

Reviewed **both** `overview-01.jpg` and `overview-02.jpg`: **27 nonempty one-second-filter samples** spanning the **26.6944 s** recording. They show profile navigation and fresh/second-turn streaming/completion scenes; no duplicate matching user bubble was observed in those sparse samples. Some sampled in-flight send bubbles remain near the composer. This does not measure movement duration, rule out shorter artifacts or cover the integrated full-IME/menu/selector/reference-motion sequence.

Retained full default-null decode exits0 with **165 non-monotonic output-DTS warnings**. The explicit source encoder time base `1/90000` plus passthrough decode also exits0 with **zero such warnings**, zero dup/drop in final progress; metadata-track notices remain. Both stderr logs and progress are preserved. The original MP4 is unchanged; decoder success is not proof of physical presentation or audio acceptance.

Durable copied reports/logs/sheets: `../optimized-review-1/run4/`. Consolidated interpretation and confounders: `../OPTIMIZED_COMPARISON.md`. This run supports repeated lower **observed UI latency**, not causal client-cost attribution or release readiness.
