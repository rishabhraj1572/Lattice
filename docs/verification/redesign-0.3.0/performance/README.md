# Fresh optimized-target performance — 0.3.0

Measured 27 November 2026 **after** the outer floating-composer cap. Current JSON is `app.lattice.benchmark-benchmarkData.json`; eight referenced Perfetto traces have `2026-11-27-11-14-*` names. Superseded pre-surface-cap measurements are excluded from this current directory and are not acceptance.

## Method

Android API-36 arm64 emulator, optimized/minified `app.lattice.benchmarktarget`, separate from the actual `app.lattice` release smoke. Fixture setup is outside measured sections. `CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.UseIfAvailable)` is used; the CPU is unlocked and sustained-performance mode is off. Emulator/low-battery checks were explicitly suppressed for this development run, not treated as physical-device validity. Raw environment metadata is retained in the JSON.

Cold startup measures **time to initial display**, five `StartupMode.COLD` iterations. It does not measure full-content readiness, authentication or network round-trip completion.

History expands the redesigned drawer's initially five visible rows with `See all…`, verifies a genuinely scrollable inventory, then checks disappearance/restoration of the first row using physical gestures **outside measurement**. Each of three measured iterations performs four forward/reverse gesture pairs. It does not retain recycled LazyColumn accessibility nodes or benchmark an unscrollable five-row no-op. This workload is not directly comparable to historical 0.2.0.

## Final results

| Metric | Result |
|---|---|
| Cold TTID, minimum / median / maximum | **94.384 / 111.846 / 125.818 ms** |
| Cold TTID iterations (ms) | 125.818125, 111.845792, 103.811125, 94.38375, 119.163333 |
| Cold TTID coefficient of variation | 0.111677 (about 11.17%) |
| Startup measured frames per iteration | 4, 3, 3, 4, 3; **17 total** |
| Startup CPU frame P95 / overrun P95 | **152.592 / 141.982 ms** |
| Startup positive frame overruns | **17/17** |
| Expanded-history frames per iteration | 241, 243, 242; **726 total** |
| Expanded-history CPU frame P95 / overrun P95 | **5.494 / −3.916 ms** |
| Expanded-history positive frame overruns | **1/726** |
| Instrumentation | **2/2**, 42.168 s; invocation success only |

The negative history P95 overrun indicates deadline headroom for most measured frames in **this run**, not absence of every slow frame. Startup overruns remain substantial despite low initial-display timing. Only 17 startup frames were sampled, so percentile estimates are particularly small-sample. The history result varied sharply from a superseded run (298/722 positive overruns); do not attribute that variation to the small composer-cap change or claim a general smoothness/historical speedup.

## Profile and actual-release memory

Final original-name Baseline Profile generation passed on the unminified `baseline` variant. `app/src/main/baseline-prof.txt`: **24,236 rules**, **1,415 app rules**, SHA-256 `c984e4318705df1ae2df8eb504f86751b531db02002927e6126a095f3e01aa69`. Release assets contain compiled profile data; debug profile assets are not required. See `baseline-collection.json` and `../release/apk-inspection.json`.

The actual optimized release—not the benchmark target—had three sequential `dumpsys meminfo` samples per state, at two-second intervals, in one process (PID 15398), without forced GC:

- Idle PSS: 48.811, 46.254, 44.535 MiB; **median 46.254 MiB**.
- 300-message view PSS: 51.942, 49.271, 49.239 MiB; **median 49.271 MiB**.

Raw snapshots and `memory-summary.json` are under `../release/`. These are state samples, not peaks, leak evidence, allocation profiles or controlled process-to-process comparisons.

## Not established

No physical-device performance, sustained thermal/battery behavior, baseline/no-baseline benefit, full-content readiness, streamed-token latency, broad frame-budget acceptance or controlled historical speedup. Perfetto traces are retained for further root-cause work, not presented as already fully analyzed. Test elapsed times elsewhere are not app performance metrics.
