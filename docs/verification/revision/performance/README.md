# Fresh revision performance — 0.2.0

Measured 27 November 2026, Asia/Calcutta (retained trace filenames/XML use 26 November UTC). These are fresh final-code measurements, not the 0.1.0 preview results.

## Environment and workload

- API-36 Android 16 arm64 `Pixel_9_Pro` emulator, `sdk_gphone16k_arm64`, 4 virtual CPU cores, 3,160,129,536 reported RAM bytes. CPU is **not locked**; sustained-performance mode is off. AndroidX explicitly warns that emulator results do not represent physical devices. The raw `cpuMaxFreqHz` field is retained as emitted and is not interpreted as a physical CPU clock.
- Native Macrobenchmark target `app.lattice.benchmarktarget`: release-derived R8 optimization/resource shrinking plus benchmark-only fixture setup. This is **not the shipping release package**. Provisioning is absent from both delivered production APKs.
- `CompilationMode.Partial(BaselineProfileMode.UseIfAvailable)`; shipped profile assets inspected separately. No matched profile/no-profile control was run, so no profile speedup is claimed. The context's `compilationMode: run-from-apk` field is retained verbatim; the explicit per-test setup is in `benchmark/src/main/java/app/lattice/benchmark/LatticeBenchmark.kt`.
- Setup checked a real external synthetic history row before measuring, outside timed sections. No genuine-account content or inference was involved. Device jobs ran sequentially; isolated fixture `active=0` was checked before force-stopping only the three Lattice packages.
- Cold startup: five `StartupMode.COLD` iterations, `pressHome()` setup and `startActivityAndWait()` measured. **Time to initial display**, not full-content readiness, first token or network latency.
- History scrolling: three iterations, each four DOWN/UP pairs at 80% distance in the native **conversation-history drawer**. It does not measure scrolling the 300-message conversation; that view was exercised separately for release smoke and memory.

## Results

| Metric | Cold startup (5 iterations) | History drawer scroll (3 iterations) |
|---|---:|---:|
| Initial display median | **849.68 ms** | Not measured |
| Initial display min–max | 568.64–1,099.16 ms | Not measured |
| CPU frame P50 / P90 | 48.64 / 192.87 ms | 23.77 / 77.64 ms |
| CPU frame P95 / P99 | **266.35 / 516.14 ms** | **113.72 / 149.62 ms** |
| Frame overrun P50 / P90 | 58.67 / 343.14 ms | 17.81 / 103.67 ms |
| Frame overrun P95 / P99 | **446.08 / 711.60 ms** | **128.81 / 167.77 ms** |
| Recorded frame samples | 78 (18, 13, 15, 17, 15) | 471 (161, 161, 149) |
| Positive overrun samples | 78/78 (100%) | 457/471 (97.03%) |

Five raw initial-display runs, milliseconds: **849.676667, 763.112334, 850.714709, 568.636292, 1099.162167**. Initial-display coefficient of variation is **23.12%**. Percentiles above are AndroidX's emitted pooled sample percentiles, not medians of per-iteration percentiles or confidence intervals. Positive-overrun counts are derived directly from the emitted frame-overrun arrays; they describe these captured frames, not a whole-device endurance/jank rate.

**Interpretation:** the test invocation passed **2/2** (zero skipped/failures/errors), but these are not performance-budget assertions. This run shows substantial frame-deadline misses in both startup and history scrolling. It **does not establish smooth scrolling or an improvement**. The emulator caveat does not excuse or erase the finding. Trace-level root-cause profiling, a controlled rerun and physical-device validation remain necessary; no speculative last-minute production changes were made after final functional acceptance. Do not compare this directly to the older 0.1.0 figures as a controlled regression experiment.

Retained `macrobenchmark/` contains **12 files**: one raw benchmark JSON, two AndroidX warning/result messages, eight iteration Perfetto traces and one test XML. `macrobenchmark-summary.json` records extracted metrics, derived sample counts and each raw file's SHA-256. File/iteration counts and nonempty trace presence were checked; the traces have **not** been fully analyzed for root cause. Gradle completed in **3m 6s**; XML suite time is **175.511 s**, neither is app latency.

## Baseline Profile

Final post-form-repair original-name collection passed **1/1** using the unminified, nondebuggable `baseline` target. Integrated **26,459 rules**, including **1,412 `app/lattice` rules**; SHA-256 `2871838f87d511d3f48e1d84e096b7ecb0008c0ad039ae84dc5fe249f3ca3793`. Details are in `baseline-collection.json`. The delivered release contains **5,108-byte `baseline.prof`** and **774-byte `baseline.profm`** assets. Presence and collection are verified; a causal latency benefit is not.

## Actual shipping release memory

The actual installed `app.lattice` release, not the benchmark target, had median PSS **49.84 MiB idle** and **51.27 MiB with 300 messages open**. Three same-process snapshots per scenario, no forced GC; this is not peak memory or a leak/battery study. See `../release/README.md` and raw memory snapshots for conditions and RSS.

## Not measured

Physical-device performance, controlled no-profile comparison, full-content readiness, stream first-token/end-to-end latency, frame timing while long text is streaming, peak memory/leaks, battery/endurance and OEM background limits. Static visual acceptance and successful test completion are not substitutes for these measurements.
