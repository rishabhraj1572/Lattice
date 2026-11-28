# Phase 3 dictation and current-source safety checkpoint

27 November 2026. **Provisional evidence, not a release or a latency-improvement claim.** Device work uses Android 16 ARM64 `emulator-5554`, 1280×2856 at density 480, with separate debug/test packages. The production `app.lattice` install remains 0.3.0/code 3. Live connections, original tasks, pairing links and production data were not used.

## Dictation results

| Run | Result | Scope |
| --- | --- | --- |
| `phase3-dictation-back-device-4` | 1 failed, retained | Pre-host isolated run: granted runtime permission, but service-side audio AppOps returned 1 and framework rejected data delivery before Listening |
| `phase3-dictation-back-device-5` | 1 passed | Test-only normal microphone-type foreground-service host; explicit Cancel and native IME-first Back; late callbacks rejected |
| `phase3-dictation-device-4` | 9 passed | Real Android permission denial/grant UI and SpeechRecognizer Binder; synthetic service callbacks; Stop/transcribing, editable selection replacement, no auto-send, lifecycle/navigation/profile ownership, newer rendered draft and error handling |

All nine full-suite cases produced `host-stopped` evidence. Recognition starts recorded `startPermission=0` and `startAudioOp=0`. Cleanup summaries record no active recognizer session, no callback transport errors and zero automatic sends. The separate capability host remains foreground during each case, then is stopped in `finally`; a post-run Android service query reported no remaining test-package services. Gradle removed the debug/test packages afterward, and the configured default recognizer was unchanged.

The added host is **test APK only**. A visible test activity starts an ordinary, declared microphone-type foreground service with a real notification and the test package's runtime permission. It does not modify AppOps, privileged permissions or the default recognizer. It opens no AudioRecord, microphone, file or network connection. The OS can nevertheless show microphone attribution for the test host/data-delivery chain; the green indicator in captures is not proof of captured audio. Production dictation implementation was not changed to make these runs pass.

The Back test records `imeVisible=true` and Listening before Back, verifies that the first Back dismisses the IME without stopping dictation, then verifies that the next Back cancels it. Teardown accepts an observed cancel, unbind or destroy together with controller Idle and no active service session, rather than assuming every `cancel()` immediately followed by `destroy()` must invoke the service's `onCancel` callback.

Earlier full runs1–3 and isolated runs1–4 remain under `.test-runtime/`; their failures are not erased or relabelled passes. Full run3 included stale service-counter assertions and an isolated run still failed the platform data-delivery check. This checkpoint retains the latest pre-host failed XML and permission/lifecycle evidence without copying broad Android logcat.

## Visual inspection

All six full-suite captures were visually inspected in the retained contact sheet: consent disclosure, actual Android permission prompt, Starting, Listening with fixed synthetic RMS values, Transcribing and editable final result. The waveform stays inline, cancel/stop controls are visible, and the selected draft range is replaced without a send. These are sparse default-size component scenes with the emulator's floating keyboard toolbar; they do not establish full-IME dictation fit, full-screen reference fidelity, transition cadence, accessibility or genuine audio recognition.

## Build and evidence scope

`:app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --offline` succeeded in `phase3-dictation-compile-2.log`. The JVM task was up to date in that invocation; a fresh whole-source test execution must be reported separately. `test-totals.json` is derived from copied XML. `SHA256.json` hashes retained files other than itself; `source-sha256.json` identifies the corresponding dictation/fixture sources and runner, not a release-source archive.

## Remaining limitations

- No native audio source was supplied. Availability checks report both general and on-device recognition available, but **genuine microphone capture/transcription remains unverified**.
- Pending permission results across ownership changes/activity recreation and dictation during full-software-IME transitions are not established by these nine cases. The newer-draft case waits for the parent update to render; it does not prove atomic rejection of an external update that has not reached composition.
- Actual system picker UI lifecycle, remaining current-source regressions and viewport acceptance require separate evidence.
- No Phase 3 optimized release, matched after-measurement, verified latency improvement, reference-matched integrated recording or final source/APK delivery exists at this checkpoint. Physical-device/TalkBack/OEM/120 Hz coverage and strict payload reproduction remain open.
