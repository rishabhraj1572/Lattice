# Optimized observer run 3 — first completed after observation

## Identity and scope

The original `external-release-run3/` is unchanged. Its run-record SHA-256 is `85b0bbd413f61768b4dcd7d1d7088fa157b87ced3815884b926b9aab0bfe4e7f`; every recorded file hash and the ten-sample summary were independently recomputed. Review records, decoder stderr, timestamp probe and the two reviewed overview sheets are under `.test-runtime/phase3-release-independent-3/`.

- Installed measured app: **isolated** `app.lattice.benchmarktarget`, optimized build 1, non-debuggable 0.4.0/code 4, APK SHA-256 `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- Observer: build 3, SHA-256 `2815a0e13d6a073b5f770866af382554b31c6f8bc7d41adb648a36fed16676a3`. Its navigation corrections do not change the app APK. The entire selected source map matches observer build 3 before/after/current.
- Profile read-back: `Benchmark · synthetic fixture`, endpoint `http://10.0.2.2:4103`. No fixture reset, production activity or genuine engine prompt was performed.
- Ten distinct sample indices, five fresh and five second turns; exactly ten new prompt requests and ten acceptances. All ten fixture variant values are empty strings (**Default**). The observer asserts exactly one visible matching user node after each sample settles; this is not a proof about every offscreen row or exact reconciliation timing.

## Observations

These are monotonic observer timings from immediately before the accessibility click, including click dispatch, polling/cache clearing, networking, fixture/app work and scheduler costs. They are **not** app event-receipt-to-draw measurements, touch-to-photon latency or isolated client-added cost. For ten samples, nearest-rank P95 is the maximum.

| Metric | Median | P95 nearest rank |
|---|---:|---:|
| Click returned | 89.541 ms | 91.279 ms |
| User text node observed | 118.325 ms | 133.764 ms |
| First assistant text node observed | 304.946 ms | 360.892 ms |
| Fixture inactive observed | 1,403.886 ms | 1,435.553 ms |
| Sample-window history GETs | 3.5 | 4 |
| Sample-window active-history GETs | 1.5 | 2 |

`terminalObservedMs` is captured when the fixture reports `active=0`, not when an app completion frame is physically presented. The observer subsequently waits 600 ms and checks that Stop is absent and one user node is visible. First text is the first matching assistant `TextView` below that sample's user node, not an exact token-arrival timestamp.

All ten-second idle numeric counter deltas are zero. Whole-run deltas are 65 message reads and 15 active-message reads; the former includes profile/navigation/startup activity outside the per-send sample windows. Do not present 65/10 as a per-send measurement.

The ten process-cold `am start -W` TotalTime reports have median/max **88.5/105 ms**; ten warm-resume reports have **22.5/31 ms**. Force-stop targets only the isolated package. These launch reports do not establish OS/storage-cold startup, first useful content or physical presentation.

The aggregate `gfxinfo` sample reports **558 frames**, **194 janky (34.77%)**, frame P50/P95/P99 **17/21/30 ms**, legacy jank **12.37%**. It includes the observer's navigation/send workload and recording overhead, not only streaming. It does not establish sustained 60 Hz, and 120 Hz was not tested. The post-interaction memory snapshot reports PSS **51,506 KB**, RSS **154,032 KB**, swap PSS **395 KB**; it is not peak memory. One post-interaction `top` snapshot reports app CPU **0.0%**, not interval/active CPU or energy use. The historical baseline has different process age and host load, so CPU and memory efficiency are not isolated.

## Video and decoder qualification

Reviewed both overview sheets covering all **27 one-second samples** of the **26.672767 s** recording. They show profile navigation and fresh/second-turn streaming sequences, with no visible duplicate in those samples. Sparse one-second review cannot rule out shorter artifacts, certify reference-motion fidelity or replace the observer's assertions.

The earlier independent report's `fullVideoDecodePassed=true` means exit code 0 only. A retained rerun of the default null-muxer decode emits **56 non-monotonic output-DTS warning lines**, plus two notices about zero-duration metadata tracks discarded by default. `-fps_mode passthrough` alone emits the same 56 warnings. Both exit 0; neither is warning-free.

The separate FFprobe check reports **591 packets and 591 decoded frames**: packet PTS, packet DTS and decoded best-effort timestamps all strictly increase, with no probe stderr. A further full decode specifying the source encoder time base **1/90000** exits 0, reports all **591 frames**, zero duplicated/dropped frames and **zero non-monotonic output-DTS warnings**; metadata-track notices remain in its retained stderr. This supports output-time-base quantization as the warning explanation, rather than source timestamp reversal. It does not erase the earlier warnings, certify physical frame presentation or provide microphone/audio evidence. The original MP4 was not remuxed or edited.

## Safety and acceptance

Production remains historical 0.3.0/code 3, SHA-256 `6984d5c75b1865719b906a77269de5b11e8d54b3fad3f1e44062574bb5d15de3`. Production/target/observer package snapshots and secure settings match their before states. IME settings remain **1/0**, and the Google recognizer remains unchanged. The owned recorder PID **7697** was validated against its exact command line, signalled only by its owner, exited 0 and was pulled successfully; independent review found no remaining `screenrecord`.

This is one completed synthetic optimized observation after two retained pre-send observer failures. It supports a lower observed UI-latency result than the historical baseline, but does not isolate its causes or establish the <50 ms feedback/event-to-visible, <100 ms optimistic presentation, physical/TalkBack/OEM/API/120 Hz, large-history, genuine dictation or reference-motion acceptance targets. Repeated after measurements and an explicitly qualified comparison are required separately.
