# Retained failures and limits

- `shell-gallery-device-5.txt`: incorrect microphone accessibility selector; later corrected shell coverage passed.
- `shell-regression-device-6.txt`: off-screen visibility assertion and requested nonexistent `Phase4DeliveryTest`; later exact class-list suite passed.
- `installed-state-after-9.txt`: AndroidX runner could not resolve `androidx.tracing.Trace` against the optimized app. This was not an app-startup failure.
- `installed-state-sdk-after-10.txt` and `installed-state-sdk-after-11.txt`: SDK-only runner invocation/manifest registration attempts failed. The dedicated configurable runner then passed, without replacing the private before-capture or exporting credentials.
- `composer-full-ime-failed.png` and `../extended-device-15.txt`: final opt-in full-IME check failed with `visible=true`, `bottom=0`. Docked-IME acceptance remains open.
- An earlier packaging unit run caught the Phase 4 verifier using the current Phase 5 evidence scope. Its raw console output was not saved as a file; this note records that limitation rather than fabricating a receipt. The verifier is now pinned to historical 0.5.0, and both packaging test commands passed in `../packaging-tests-14.txt`.

Failures are not rewritten as successes. Later passes apply only to their stated build, fixture and checks.
