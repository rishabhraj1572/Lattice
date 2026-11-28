# Camera attempt 3: incomplete host collection

The raw `tests/camera-attempt-3/instrumentation.txt` is retained unchanged. Its
instrumentation completed three tests with two successes and one failure. The
permission test failed while connecting to `10.0.2.2:4103` after 12,000 ms; the
capture and stale-result tests passed. This is **not** a passing camera group.

The enclosing host shell exceeded its 180-second timeout. At recovery inspection,
the attempt contained only the raw instrumentation log and two permission-command
logs; there was no `summary.json` or pulled screenshot evidence. No runner summary
has been reconstructed and no completed test invocation is being replayed.

Recovery inspection found no active camera runner, instrumentation command or
pull process. The host fixture answered `/test/metrics`, but later emulator ADB
shell probes (`echo`, `date`, `pidof`, `toybox` and camera-directory listing) each
timed out after ten seconds, despite `adb get-state` reporting `device`.
Host-only fixture health therefore does not establish emulator connectivity.
The exact cause of the fixture failures and emulator unresponsiveness is not yet
established. All three APK hashes still match build 10.

## Recovery outcome

Transport reconnect did not restore shell access. The named emulator process
exited after SIGTERM and the same `Pixel_9_Pro` AVD restarted without a data wipe
or snapshot load/save. `post-restart.json` confirms every recorded main-package
baseline field and its pre-update APK hash. All twelve device-to-fixture GET-only
probes in `post-restart-connectivity.json` passed. The later device-camera pull
retains timestamps and hashes, including older files; it is not substituted for
the missing runner evidence.

The unchanged full camera group subsequently passed 3/3 as the separate
`tests/camera-attempt-4/`, with fresh runner-collected evidence. Neither this pass
nor the restart establishes the original root cause or a production fix.
