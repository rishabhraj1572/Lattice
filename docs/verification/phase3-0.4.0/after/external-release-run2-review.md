# Optimized observer run 2 — retained pre-send navigation failure

The original `external-release-run2/` directory is unchanged. Its run-record SHA-256 is `f864e78cdc51d9433546e91098630c044302995a21e70ff03be17825310c6060`; independent review verified every recorded file hash. Read-only review material is under `.test-runtime/phase3-optimized-failure-review-2/`.

## Finding and limits

Instrumentation timed out at `verifyIsolatedConnection():53`, waiting for the selected profile, before entering the ten-send loop. Before/after fixture counters are identical: two active reads, two approval reads, zero prompt requests/acceptances (absent counters mean zero), no active executions, pending ACKs or pending snapshots. Neither failure review reset the fixture or submitted/replayed a prompt.

Reviewed all 17 one-second overview samples of the 16.751178-second recording, plus 20 samples at 20 fps from each of its first two seconds. The recording starts at closed welcome, opens history and remains there; no Settings screen appears. The post-failure screenshot and hierarchy show the settled overlay starting at x=998 of 1280 pixels and the Settings icon at x=820–883, unobscured after settling. They do not establish that the icon was unobscured or tappable at the earlier tap.

The previous observer waited only for the static Settings node's existence, although drawer children exist during the animation and `startDragImmediately` intentionally intercepts taps while settling. The video and source are consistent with that navigation race; they cannot prove the exact recipient of the tap. The earlier no-send regression began with history already open and missed the closed-history path. This is a failed observer run, not a measured send or evidence of app latency improvement.

## Safety

- Original record reports unchanged production, target, observer, settings and selected source files; independent review agrees with their hashes and values.
- Target is still optimized build 1, SHA-256 `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- Production remains historical 0.3.0/code 3, SHA-256 `6984d5c75b1865719b906a77269de5b11e8d54b3fad3f1e44062574bb5d15de3`.
- Observer build 2 remains identifiable as `676624ac429331234e519f3970e1c1279bb2fa122f74c0540f6fb6b02cad0499`.
- IME settings remain 1/0, and the Google recognition service is unchanged.
- Recorder PID 6902 was validated against its exact command line, signalled only by its owner, exited 0 and was pulled with exit 0. No `screenrecord` remained during independent review. Review sent no signals.

## Observer-only correction

Wait for the **moving overlay** to reach the sidebar's final 78% offset, remain geometrically stable for 250 ms, and leave Settings unoccluded before tapping it. Read back the saved endpoint without modifying it. Add explicit no-send tests that enter verification twice from closed history and twice from already-open history. App source, target/release APKs, checkpoints and failed-run evidence remain immutable. Any rebuilt observer requires a new source map and exact installed-APK verification before another separately named measurement.
