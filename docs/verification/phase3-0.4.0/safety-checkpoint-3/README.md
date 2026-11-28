# Phase 3 actual-picker and fresh-regression checkpoint

27 November 2026. **Provisional safety evidence, not release readiness, reference-fidelity acceptance or a latency-improvement claim.** Device runs use the separate debug/test packages on Android 16 ARM64 `emulator-5554` and the isolated synthetic backend on port 4103. The production 0.3.0 install, live connections and original tasks are not part of these runs.

## Actual system picker

`phase3-picker-ui-device-3` passes **3/3** through Android's actual `ACTION_OPEN_DOCUMENT` UI and activity-result path. The test-only DocumentsProvider exposes two fixed read-only synthetic text documents; no user files are read.

- Cancel, reopen, select and remove: checks actual filename, MIME type and decoded bytes; the attachment chip is visibly removed and the original draft remains.
- Activity recreation while the picker is open: the result belongs only to the original draft owner.
- Profile change while the picker is open: a late actual result is rejected and the new profile's draft remains unchanged.

All three cases retain `syntheticPromptRuns=0` fixture-side evidence. All 11 screenshots and both contact sheets were visually reviewed. The removed-state hierarchy contains no attachment label. These captures establish the tested picker lifecycle, not all Android/OEM picker behavior or general visual fidelity.

The original `phase3-picker-ui-device-1` failure is retained: **3/3 failed** with a stale UiAutomator node while selecting the synthetic root, before attachment-result handling. The fix resolves a `UiSelector` at click time; production attachment code was not changed. Run2 passed 3/3 but screenshot review caught an unsettled post-removal capture. Run3 adds rendered-removal and fixture-side zero-send assertions; run2 remains in `.test-runtime/` and is not substituted for the stronger run3 evidence.

## Fresh regressions

| Run | Result | Scope |
| --- | --- | --- |
| `phase3-core-current-device-2` | 19 passed, no skips/failures/errors | Current production-source core Android suite; XML and existing captures retained, not newly labelled visual acceptance |
| `phase3-core-current-device-1` | Interrupted; 18 partial passing cases of 19 planned | Partial XML and interruption metadata retained; not a passing suite |
| `phase3-jvm-fresh-1` | 148 tests: 136 passed, 12 skipped, no failures/errors, 21 suites | Fresh `--rerun-tasks` JVM/lint/instrumentation compilation; 49 tasks executed |

The 12 JVM skips are opt-in real-engine suites, not successful live integration tests. Fresh lint reports **27 warnings, zero errors**. The JVM invocation predates the final test-only picker assertions; the passing picker run3 recompiles those assertions. No production source changed between these executions. Historical checkpoints1/2 retain their own source hashes and are not relabelled current evidence.

## Provenance and limits

`test-totals.json` is derived from the copied XML. `source-sha256.json` identifies source/configuration/runner files present at promotion, not an archived release source payload or proof that every historical run used the newest test-only files. `SHA256.json` hashes retained checkpoint files other than itself. Raw run logs are retained; no broad device logcat or credential stores are copied.

Pending-permission/recreation/full-IME dictation, atomic rejection of unrendered external draft changes, current-source redesign/viewport checks and remaining ownership review are still open. Synthetic speech-service passes do not establish genuine microphone capture/transcription. No Phase 3 optimized release, matched after-measurements, verified latency improvement or final source/APK delivery exists. Physical-device/TalkBack/OEM/120 Hz coverage and strict payload reproduction remain unmet.
