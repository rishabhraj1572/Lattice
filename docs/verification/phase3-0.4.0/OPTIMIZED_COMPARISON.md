# Phase 3 optimized observations — historical baseline versus three after runs

## Conclusion and boundaries

The same exact isolated optimized build-1 APK produced **three completed ten-send runs / 30 distinct samples** after two retained pre-send observer-navigation failures. Compared with the accepted historical 0.3.0 baseline, the pooled median user-node observation is **659.147 → 115.496 ms (82.5% lower)** and first assistant text observation **773.612 → 313.736 ms (59.4% lower)**. All three runs individually show lower medians and P95s for these observations. This is repeated lower **observed UI latency**, **not a controlled measurement of isolated client-added improvement**, physical presentation or provider/network speed.

The production package remains historical 0.3.0/code3 and was not replaced/cleared/force-stopped by the after runner. The production-named 0.4.0 release APK was built, not installed or directly benchmarked. Phase 3 remains **not release-ready**.

## Provenance and recomputation

- Historical inputs: `baseline/external-release-run4/` (ten logged sample rows, summary, startup/frame/memory/CPU snapshots, recording), `baseline/environment.json` and `baseline/production-before.zip`. This is one accepted ten-send baseline, not three independently matched before environments.
- After inputs: unchanged `after/external-release-run{3,4,5}/`. Run-record hashes and exact identities appear in each adjacent review. Every recorded file hash, each logged-versus-JSON sample, summary, idle delta and ten new request/acceptance increments were recomputed without executing another send.
- Installed measured target: `app.lattice.benchmarktarget`, optimized build1, 0.4.0/code4, non-debuggable but Android-debug-signed, SHA-256 `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- Observer3: `2815a0e13d6a073b5f770866af382554b31c6f8bc7d41adb648a36fed16676a3`. It self-instruments the separate observer and launches only the hard-coded isolated target. Build1 app source/APKs are unchanged. Exactly three entries in the selected build1-versus-observation map differ: observer Kotlin, Python runner and Python safety tests. Added review docs/runtime evidence are outside that selected map.
- Reproducible arithmetic and promotion script, raw rows, all/fresh/second-turn groups, startup/resources and input SHA-256s: `optimized-review-1/comparison.json` and `consolidate-phase3-review-1.py`. No device/network actions. Nearest-rank P95 is `sorted[ceil(.95*n)-1]`; for n=5/10/15 it is the maximum, for n=30 the 29th order statistic. Pooling uses raw rows, not medians of run medians. Thirty sends are clustered within three runs, not 30 independent environments.
- Copied independent reports, both decoder paths/stderr, probes, sheets and read-only reviewer source are preserved under `optimized-review-1/` with **37 per-file hashes**. Manifest SHA-256: `0a4c9282d0d6f64a7fadbdd4ad38688ea7b8dc7dce081881751bbb382187ba04`. The first consolidation attempt stopped before creating evidence because run3 omitted an initially zero fixture counter; the read-only parser now treats a missing initial counter as zero, as the original reviewer did. No measurement was replayed.

## Full ten-send and pooled observations

Values are **median / nearest-rank P95, ms**, from immediately before accessibility click dispatch, not from app event receipt or hardware touch.

| Dataset | n | Click returned | User node | First text node | Fixture inactive |
|---|---:|---:|---:|---:|---:|
| Historical baseline | 10 | 140.336 / 192.948 | 659.147 / 848.647 | 773.612 / 967.219 | 1,441.118 / 1,542.795 |
| After3 | 10 | 89.541 / 91.279 | 118.325 / 133.764 | 304.946 / 360.892 | 1,403.886 / 1,435.553 |
| After4 | 10 | 87.493 / 90.692 | 116.057 / 182.451 | 303.488 / 354.557 | 1,360.503 / 1,374.573 |
| After5 | 10 | 81.895 / 107.560 | 101.698 / 132.459 | 336.777 / 403.743 | 1,359.677 / 1,403.570 |
| After pooled | 30 | 88.713 / 104.569 | 115.496 / 165.239 | 313.736 / 371.263 | 1,362.215 / 1,431.288 |

The pooled fixture-inactive median is only **5.5% lower**, unlike the larger early-UI difference. Do not equate it to a UI completion timestamp: the observer polls fixture `active=0`, then waits600ms and separately checks Stop absence and exactly one visible matching user node. Those later checks are not included in `terminalObservedMs`. First text uses a matching assistant TextView below the submitted user node, not exact token receipt. Offscreen contents, exact authoritative reconciliation timing and physical frames are not measured.

## Fresh and second-turn observations

Same median/P95 units; each run contributes five of each kind. Fresh means a new conversation, not a cold process or newly reset fixture. Second turn uses that conversation's next send.

| Dataset / group | n | User node | First text node | Fixture inactive |
|---|---:|---:|---:|---:|
| Baseline fresh | 5 | 706.829 / 753.718 | 818.929 / 859.379 | 1,526.184 / 1,542.795 |
| After3 fresh | 5 | 119.606 / 121.416 | 215.573 / 344.166 | 1,418.912 / 1,435.553 |
| After4 fresh | 5 | 113.909 / 119.862 | 212.357 / 296.868 | 1,362.671 / 1,370.159 |
| After5 fresh | 5 | 114.897 / 132.459 | 279.888 / 371.263 | 1,384.927 / 1,403.570 |
| After pooled fresh | 15 | 115.250 / 132.459 | 215.573 / 371.263 | 1,384.927 / 1,435.553 |
| Baseline second | 5 | 521.423 / 848.647 | 716.845 / 967.219 | 1,370.125 / 1,464.920 |
| After3 second | 5 | 115.742 / 133.764 | 321.758 / 360.892 | 1,355.984 / 1,400.498 |
| After4 second | 5 | 117.566 / 182.451 | 340.311 / 354.557 | 1,355.509 / 1,374.573 |
| After5 second | 5 | 73.576 / 118.438 | 341.844 / 403.743 | 1,329.796 / 1,361.760 |
| After pooled second | 15 | 115.742 / 182.451 | 338.976 / 403.743 | 1,355.509 / 1,400.498 |

Fresh pooled user/first-text medians are83.7%/73.7% lower than historical fresh observations; second-turn medians77.8%/52.7% lower. These remain descriptive ratios, not a causal speed-up estimate or confidence interval. All observed values and subgroup click/read metrics are in the JSON.

## Network, startup and resource observations

Sample-window history/active-history GETs are exactly **4/2 fresh** and **3/1 second**, compared with historical **5/3** for both. Every after run therefore has median/P95 **3.5/4 history**, **1.5/2 active-history**. Whole-run deltas are **65/15 per run**; navigation/startup outside sample windows explains why these must not be divided by ten and labelled per-send. Every ten-second idle numeric delta is zero in each dataset; a ten-second idle window is not long-running/battery validation. All30 after sends used **Default** (`variant=""`), not thoughtful/fast latency tests.

| `am start -W` TotalTime | Baseline | After3 | After4 | After5 |
|---|---:|---:|---:|---:|
| Process-cold median / max, ms (n=10 each) | 436 / 891 | 88.5 / 105 | 77.5 / 94 | 94.5 / 133 |
| Warm median / max, ms (n=10 each) | 114 / 216 | 22.5 / 31 | 24.5 / 32 | 28 / 42 |

These launch reports are below the approximate1s/500ms targets **only for this reporting mechanism**. Process-cold is not OS/storage-cold; warm may be resident. No claim about first useful content, startup physical presentation or controlled baseline equivalence follows.

| Aggregate `gfxinfo` / post-interaction snapshot | Baseline | After3 | After4 | After5 |
|---|---:|---:|---:|---:|
| Total frames | 587 | 558 | 558 | 570 |
| Janky frames / percent | 288 / 49.06% | 194 / 34.77% | 201 / 36.02% | 225 / 39.47% |
| Legacy jank percent | 76.49% | 12.37% | 24.37% | 43.51% |
| Frame P50 / P95 / P99, ms | 32 / 65 / 85 | 17 / 21 / 30 | 17 / 30 / 40 | 17 / 34 / 40 |
| PSS / RSS / swapPSS, KB | 47,359 / 151,760 / 900 | 51,506 / 154,032 / 395 | 50,429 / 153,536 / 398 | 50,953 / 154,256 / 398 |

All runs include navigation/send workload and recording overhead, not streaming-only frames. Jank remains substantial and **sustained60Hz is not established;120Hz was not tested**. Memory snapshots are not peaks and do not show reduced PSS. All post-interaction app `top` samples show0.0%; this is not active CPU/energy evidence. The baseline system sample was far busier (131% idle of400 versus396/400/368 after); process ages and accumulated histories also differ. Do not claim active-CPU efficiency. The baseline `4950ms` GPU P95 is a terminal histogram bucket, not a precise measured4.95s GPU cost, and is deliberately excluded from the comparison table.

## Visual review and confounders

Both sheets for each run were reviewed: **27 one-second-filter samples per recording**, durations26.672767/26.6944/27.029733s. This covers sparse profile/send/stream/completed scenes, not every frame, motion cadence, full-IME/menu/selector/dictation or reference fidelity. Original generated reports remain unmodified; `optimized-review-1/visual-review.json` records subsequent scoped inspection. Default-null decoder warnings56/165/177 are retained alongside successful explicit1/90000-time-base decodes with zero output-DTS warnings; those do not erase earlier warnings or certify physical presentation/audio.

Attribution limitations that remain material:

1. **Observer/fixture source gap:** the historical71-entry archive does not include the baseline release-interaction observer or fixture Python source. Current observer3 has documented navigation/caching/settling changes; poll overhead/cache policy cannot be proven identical to the historical observer. Nominal fixture sleeps must not be subtracted as isolated client cost.
2. **Package/profile/build differences:** historical production `app.lattice`0.3.0 versus separate benchmarktarget0.4.0, fresh isolated profile/state, different signing identity, provisioning-only benchmark code and potentially different compilation/process/cache state. The production-named release0.4.0 has the same attested app sources but is a different APK and untested as an installed payload.
3. **Long-lived accumulating fixture:** no reset between after runs, with variant history0→10→20→30 and new sessions accumulating. Large-history optimized behavior is not benchmarked. The current `/test/config` endpoint mutates state even on GET and was not used for a purported read-only check.
4. **Environment:** same emulator identity/display is not matched host load, thermal/CPU frequency, process age, network state or scheduling. Recording and accessibility inspection have overhead. Run order is not randomized; the baseline is historical, not interleaved.
5. **Cost separation:** these intervals include click dispatch/polling, client preparation/rendering, emulator transport, fixture delay and scheduler costs. There is no comparable release trace separating backend, proxy, network and client-only intervals. Genuine engines54980/55005 were not prompted for this comparison.

## Later integrated attempts — not additional latency samples

The later observer5–11 work did not replace build1's app payloads and is separate from the **observer3** used for completed latency runs3–5. `integrated/observer11-source-review-1/` contains a new offline-only hash/archive review: build1's124 source entries/39 outputs, eight observer4–11 source archives with127 entries each, observer11's saved installation provenance, and57 recorded evidence files across the following seven attempts. All95 recorded `app/` entries still match build1. Current selected-file equality is not exhaustive unrecorded-file coverage or strict payload reproduction.

| Attempt | Observer | Saved result / boundary |
|---|---:|---|
| Integrated-run1 | 5 | Failed `Actual variant control absent` before send. |
| Integrated-run2 | 6 | Selected-profile timeout with retained full IME; the Settings route entered Gboard settings. Zero sends, but `activeReads`/`approvalReads` each +1, so the entire fixture snapshot was not unchanged. |
| Integrated-run3 | 7 | Failed immediate native `ACTION_SET_SELECTION` check before send; actual Fixture model read-back is historical, not a present-state assertion. |
| Selection-diagnostic1 | 8 | Read-only focused/editable/enabled retained synthetic editor; native offsets `-1:-1`. |
| Selection-diagnostic2 | 9 | One accepted `alpha` selection37:42, previously reviewed visible highlight; offsets still `-1:-1`. |
| Selection-diagnostic3 | 10 | One accepted `beta` selection43:47 and previously reviewed highlight; offsets still `-1:-1`; retained timeout waiting for matching native selection event. |
| Selection-diagnostic4 | 11 | Failed retained-draft equality guard before first capture; no native subtree snapshot, navigation, selection action or send. |

Saved request/acceptance deltas are **zero for every listed attempt**. Completed diagnostic instrumentation does not mean the strict selection assertion passed. Earlier independent integrated reviews record owned-recorder cleanup; this offline review did not check any live recorder, installed package, setting, model or draft. Historical failed recordings and generated review statuses remain unchanged. **No integrated-run4 has been attempted.**

### Source explanation versus unresolved event

The saved offline `benchmarkRuntimeClasspath` dependency resolution selects `androidx.compose.ui:ui-android:1.10.0`. The independently verified saved JAR SHA-256 is `a47331ac10dc5080b12f08d182fcdb2ce11158b689090aae7ab1a38832c5bdb2`; the extracted `AndroidComposeViewAccessibilityDelegateCompat.android.kt` exactly matches its JAR member (`4499032eb3f492f0cb97ef89866dafe212fb9925dbe49e2703db95779d5a8068`). The dependency-log hash is `eca1fa449d8badac6c0b3f34fa440033574b14a5f0e69bde324440e379f1d232`. Original records are under `.test-runtime/phase3-selection-source-analysis-1/`; the new review did not redownload the JAR or authenticate the publisher afresh.

In that source, selection getters at3009/3020 use `accessibilityCursorPosition` when `ContentDescription` exists rather than returning semantic `TextSelectionRange`; the undefined cursor is `-1` at193. Build1's composer assigns `"Message input"`, and historical XML includes its description child. This supports a possible explanation for unavailable native offsets; it does **not prove the runtime semantics path**. The same delegate contains a semantic `TextSelectionRange` branch at2622 that emits selection-change events. Therefore the content-description explanation alone does **not explain diagnostic3's missing `TYPE_VIEW_TEXT_SELECTION_CHANGED`**. Accepted actions/highlights, elapsed waits or an unsynchronized IME dump are not substitutes for native offsets, and no app/IME workaround was made.

### Observer11 safeguards and unexpected retained state

Observer11 adds a bounded editor-subtree diagnostic, discovery of the actual original model and selection-action readiness. Its integrated preflight requires an exact supplied retained draft and readable native offsets before navigation/replacement; the runner requires `--expected-retained-draft`, quotes instrumentation arguments and validates20 stages. It no longer automatically clears a conversation or hardcodes the original model. Strict ≥180dp/≥20% full-IME bounds and one-send/no-retry behavior remain; preference restoration is attempted only after successful completion, not by overwriting unknown failure state. Historical19-stage archives are not rewritten.

Observer11's saved build log records31 actionable tasks,4 executed/27 up-to-date and one deprecated `recycle()` warning; its19 saved mocked safety tests are not new device acceptance. APK/source ZIP/build-record hashes are `4ad54da1eca55967a3998ec0fa8654a3be064af9349dbc4249931b295ffc568c` / `2ac263b5fdb464c8142ef716dac911b5e832f3439587505501e32fa2c10afcfd` / `71a00e911099ab9e61ef753ae74c21bd28421e7215c615b5917de4381fa8e54a`. The independently checked saved install record (`6afdcc099ff384eb1b92cf2605daa4f02a80188251c43b0b501e77461fe028c8`) links those bytes to the observer10→11 update and unchanged recorded production/target/settings/fixture snapshots. The current installer matches its recorded digest; the historical build record does not hash its builder script. None of this is a new installation check or proof that rebuilding the archived source reproduces the APK.

Diagnostic4 stopped before the new subtree capture because its expected historical synthetic draft was absent. A subsequent saved target-only review recorded a different, non-synthetic40-character draft with a trailing space; its origin, timing and ownership are unresolved. It is **the latest saved observation, not verified present state**. Preserve its exact text through the existing `selection-diagnostic4-review-1/verification.json` record rather than silently replacing it; the recovery/ownership gate is in `integrated/DRAFT_PRESERVATION.md`. This continuation made no device/network/build/install/input/send calls; only offline verification/documentation and six verifier unit tests. Strict integrated selection and reference-motion acceptance remain blocked.

## Still-open acceptance

<50ms feedback, <100ms optimistic **physical** visibility and <50ms event-to-visible P95 are **not established** by these accessibility measurements. Historical synthetic debug event-to-draw P9585.6/97.2ms remains over target; the newer one-send34.47ms diagnostic is not a replacement release benchmark. Genuine authorized microphone capture/transcription, strict native-selection read-back, unexpected-draft ownership/recovery, integrated reference-motion sequence, large-history optimized measurements, physical/TalkBack/OEM/API range,120Hz and strict APK-payload reproducibility remain open. `ARTIFACT_PACKAGING_PLAN.md` prepares exact-byte packaging with observer/evidence provenance separated; no final package was produced in this update. Never rebuild in place or relabel the production APK as device-tested, and do not describe a provisional evidence bundle as release-ready.
