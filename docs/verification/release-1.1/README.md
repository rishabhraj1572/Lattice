# Lattice 1.1 verification

## Scope and binary identity

This evidence belongs only to version **1.1 / code 11**. The optimized release
updates `app.lattice` using its existing local-development signing identity;
`app.lattice.debug` is the isolated test application. No uninstall, app-data clear,
server-side read receipt, commit or push is part of this release workflow.

Final build: `builds/attempt-10/`. SHA-256:

| Binary | SHA-256 |
|---|---|
| Debug | `b22436fbc5bf15be10838ea95152c3de4a1623751d948ccc746bfd17af627fac` |
| Android test | `408e217843c7fed7c1425aac5a846b20dc344809bfdc6d24d206278d35bcc458` |
| Optimized release | `a4b45a5039359ca62237622d1ec73c726855b41260068c4a57ec78c47da09dbd` |

The final Gradle run completed debug/release JVM tests, debug/release lint and all
three APK assemblies. Each JVM variant has **258 cases: 245 passed, 13 opt-in
live-backend skips, zero failures/errors**. Each lint variant has **zero
fatal/errors and 38 retained warnings**. The four scoped Python release tools also
passed AST parsing. This is not a reproducible-build claim.

## Final current-APK acceptance inventory

All ten groups below pass on the final debug/test APK hashes above. Their raw
instrumentation logs were independently checked for actual success statuses,
matching `OK` counts and absence of failed/skipped tests: **126 checks total**.
Superseded APK hashes and failed attempts remain available but do not count.

| Group | Accepted attempt | Checks |
|---|---|---:|
| Features | `features-attempt-4` | 28 |
| Synthetic regressions, including PPTX | `synthetic-regressions-attempt-5` | 52 |
| Shell and entry lifecycle | `shell-attempt-10` | 6 |
| Notifications, three OS-state invocations | `notifications-attempt-4` | 9 |
| Sync and mode-aware policy | `sync-policy-attempt-2` | 24 |
| Camera | `camera-attempt-4` | 3 |
| Process recovery preparation | `process-prepare-attempt-2` | 1 |
| Process recovery verification | `process-verify-attempt-2` | 1 |
| Image recovery preparation | `image-prepare-attempt-1` | 1 |
| Image recovery verification | `image-verify-attempt-1` | 1 |

## Shell, keyboard and visual checks

`tests/shell-attempt-10/` passes **6/6** on the final debug and test hashes above.
Its seven screenshots were visually inspected: light/dark short and multiline
composers, a genuinely docked keyboard with an elevated multiline composer,
jump-to-latest with a readable final assistant response, and the same chat/draft
after configuration recreation and background resume. The recreation capture is
settled app content, not the white Android transition frame in attempt 6.

The fade follows the measured composer column, transitions through the existing
20 dp gap, and remains opaque behind the composer. The top fade is unchanged.
Screenshots show the final assistant body above the composer after settling.
The keyboard screenshot intentionally demonstrates scrolling/fading rather than
claiming the tail remains visible while the user owns an earlier scroll position.
The final geometry records put the docked-keyboard composer top at 1296 px versus
2232 px for the multiline composer without the keyboard, with fade starts at
1212 px and 2148 px respectively.

Build 10's `tests/features-attempt-4/` passes **28/28**. Its current-APK collapsed
and expanded Chat captures show one grouped completed label and the explicit
response-time fallback disclosure. The unavailable-duration capture does not
invent timing. These captures and the light/dark synthetic fade images were
visually inspected in addition to the full-shell views.

`geometry.txt` is an append-only device diagnostic copied with the screenshots;
it includes older blocks from prior runs. Use its final six named records for
attempt 10, not its earlier keyboard records. Pass/fail is based on fresh runtime
assertions and the attempt's instrumentation log, not the diagnostic's mtime.

The emulator exposes virtual styluses, and earlier attempts opened a handwriting
toolbar without substantial IME insets. `diagnostics/keyboard-attempt-1` through
`keyboard-attempt-6` retain the investigation. Restarting Gboard and cold-launching
only the debug app, then touch-focusing its composer, recovered a full docked IME.
The runner retains the preparation commands, IME state and priming screenshot in
attempt 10. Shell tests temporarily set
`show_ime_with_hard_keyboard=1` and `stylus_handwriting_enabled=0`, then restore both
in `finally`. Attempt 10's `keyboard-settings.json` records successful restoration
to `0` and an absent value respectively; the default Gboard selection is unchanged.

## Retained failures and diagnostic limits

- `shell-attempt-1` and the entry diagnostics captured a real lifecycle defect:
  destruction queried a cleared `ViewModelStore`, initialized a replacement
  model, and could persist stale profile state. `MainActivity` now retains the
  existing model reference for cleanup. The dedicated destruction regression and
  cold/warm entry tests are included in the final six shell checks. Temporary
  production tracing was removed before the final build.
- `shell-attempt-2` through `shell-attempt-5` retain fixture, tail-settling and
  keyboard failures. The synthetic assistant fixture now supplies actual body
  content and explicitly selects Chat. Keyboard acceptance requires substantial
  IME insets and composer movement; a floating toolbar is not sufficient.
- `shell-attempt-6` passed on an older test APK but exposed an Android transition
  frame in the recreation screenshot. The final test APK adds window-idle waiting
  outside Compose's clock and visible input/draft assertions. Attempt 6 is not
  final-APK acceptance.
- `shell-attempt-7` passed with a docked IME on build 8's test APK, but does not
  qualify after the notification-test correction changed that APK. Attempt 8 on
  build 9's test APK again exposed Gboard's floating handwriting toolbar and
  failed the unchanged inset assertion. The runner now restarts Gboard and only
  the debug app under the temporary settings, locates the debug composer from
  UIAutomator bounds, and touch-focuses it before instrumentation. Attempt 9
  passes with a genuinely docked keyboard on build 9. Attempt 10 repeats all six
  checks on build 10's final test hash; the production APKs did not change.
- `synthetic-regressions-attempt-1` retains an intermittent PPTX image-loading
  timeout after 8 seconds. Diagnostics recorded one request, one private copy and
  a loading skeleton. Earlier isolated PPTX checks and a subsequent complete run
  passed. No root cause or production preview fix is established; assertions were
  not weakened. Older passing APK hashes are retained as diagnostics only.

## Notification setup and acceptance

`tests/notifications-attempt-4/` passes **9/9** on the final APK pair. Seven
granted-permission checks, the denied-permission check and the Android-timeout
check run in separate instrumentation invocations. Each real invocation is
independently verified; there is no fabricated combined `OK (9 tests)` result.
The generic completion-notification screenshot was visually inspected.

Attempt 1 incorrectly bundled mutually exclusive OS states and failed seven
permission-dependent tests. Attempt 2 split those states but exposed a fixture
setup error: the approval-alert test requested approval in Work, whose allow-all
policy correctly suppresses that request. Build 9 changes only that test to Chat;
the other notification tests retain Work. Debug and optimized-release APK hashes
are unchanged from build 8. Attempt 3 passed on build 9, but was superseded by
attempt 4 after build 10's process-test correction changed the test APK.

Attempt 4's `notification-settings.json` confirms exact permission/flag
restoration: debug `POST_NOTIFICATIONS` is denied with its original flags, and
`activity_manager/data_sync_fgs_timeout_duration` is absent again. No main-package
permission is changed.

## Real process and image recovery

Build 10's `tests/process-prepare-attempt-2/` and
`tests/process-verify-attempt-2/` pass across different process IDs. The cold-launch
assertions require no current conversation, no old messages or busy state, and
no historical draft inserted into the new chat. A separate check confirms that
the historical draft is still persisted. Explicitly opening history restores the
same running task, draft, mode/model/variant and local profile preferences. The
task then completes with one user message, no resend and no server interruption.

The retained `process-verify-attempt-1` failure was an assertion timing error:
`openSession` deliberately publishes cached messages before asynchronously
restoring the draft and files, so `loading=false` was not a restoration boundary.
Build 10 adds the persisted-draft assertion and waits for the exact expected draft
as well as the existing message/task conditions. No production source changed.
All groups must use build 10's test APK after this correction.

`tests/image-prepare-attempt-1/` and `tests/image-verify-attempt-1/` also pass on
build 10 with different process IDs. Reopening history restores the unsent draft,
one prepared local image and the sent inline image, with both images decoded and
zero prompt requests. Cleanup removes only that test's prepared attachment.

The restored process/image screenshots were visually inspected. Their immediate
`cold-new-chat.png` captures retain an initial render/loading skeleton; they are
not presented as settled empty-chat visual evidence. The cold-navigation state is
verified by the assertions and JSON records, while shell recreation/keyboard
screenshots use their explicit settled-render checks.

## Camera acceptance and emulator recovery

`tests/camera-attempt-4/` passes **3/3** on build 10 without rebuilding or changing
the camera tests. Fresh screenshots were visually inspected: the in-app emulator
preview, the first immediately attached photo after rotation, two attached photos
with the draft intact, and rejection of a stale result after changing drafts.
The fresh `result.txt` records two attachments and zero prompt requests; assertions
also cover activity recreation, JPEG decoding, capture-file cleanup and cancel.
Old device captures are filtered out of this attempt's collected evidence.

`camera-attempt-1` passed on build 9's test hash and does not qualify. Attempt 2
failed in a loopback cleanup request after the capture body had written its
success marker and two-photo screenshot. Those body assertions are not treated as
an overall pass. `diagnostics/camera-attempt-2/` retains logcat, fixture metrics
and device files, including clearly timestamped older November 27 captures.

Attempt 3's raw instrumentation finished **2/3**: its permission test failed to
connect to `10.0.2.2:4103` after 12 seconds. The enclosing host shell exceeded
180 seconds before a runner summary or screenshots were collected. Its raw logs
remain unchanged and no `summary.json` was invented. Recovery then found the AVD
unresponsive to ADB shell/console commands; reconnecting the transport did not
restore it. The same `Pixel_9_Pro` AVD was restarted with no data wipe and no
snapshot load/save. Every pre-update main-package metadata field and the installed
APK hash still matched the v1.0 baseline. Twelve subsequent device-to-fixture
GET probes passed before the unchanged full camera group ran as attempt 4.

`diagnostics/camera-attempt-3/` records the incomplete collection, restart and
connectivity checks. Its later device pull is diagnostic, not runner-collected
acceptance evidence. Emulator restart restored connectivity, but neither the
original fixture failures nor emulator unresponsiveness has an established root
cause or production fix. No production networking behavior was changed.

## Preservation and release procedure

`preservation-before.json` inventories **5,516 historical files**, including
**116 delivery files**. Preflight, staging, validation and independent archive
verification rehash that baseline. Historical delivery/evidence files must remain
byte-for-byte unchanged. Packaging writes only the fresh `delivery/1.1/` folder.

Preflight passed for all three APKs: package/version/signing identity, ZIP CRC,
16 KiB alignment, optimized-release baseline profile assets and matching R8 map.
The exact verified binaries and mapping were staged without rebuilding.

`installation/receipt.json` records the single successful `adb install -r` update
from v1.0/code 10 to **v1.1/code 11**. The installed optimized-release hash matches
the verified staged APK; UID **10221** and first-install timestamp
**2026-11-28 03:11:36** are unchanged. The existing local-development certificate
SHA-256 is `d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91`.
There was no uninstall, data clear, production-profile mutation or private
production-data inspection.

The launcher returned `Status: ok` and the main activity was foregrounded.
`installation/release-launch.png` retains the initial launch transition;
`installation/release-launch-settled.png` was additionally captured and visually
inspected. It shows the new-chat screen with an empty composer, not a previous
conversation or loading skeleton. This is optimized-release launch/identity
smoke evidence, not real-backend inference or full release-variant UI acceptance.

The scoped workflow is:

1. Complete all ten acceptance groups on the final debug/test APK hashes.
2. `python3 tools/verify-release11.py preflight` verifies APK identity, signatures,
   16 KiB alignment, baseline profile assets, R8 mapping and build inputs.
3. `python3 tools/package-release11.py stage` copies the exact verified binaries.
4. `python3 tools/install-release11.py` performs the single in-place main-package
   update, checks installed APK hash, UID and first-install continuity, and records
   launcher/foreground smoke evidence without reading private production app data.
5. Finalize this record and release notes, then run
   `python3 tools/verify-release11.py report` and
   `python3 tools/package-release11.py seal`.
6. `python3 tools/verify-release11.py archive` independently verifies artifact
   checksums, exact archive membership/content, APK identity, tested hashes,
   build inputs, mapping and historical preservation. Its post-seal receipt lives
   in `.test-runtime/release11-archive-verification.json` so it does not mutate the
   sealed source/evidence inventory.

## Acceptance boundaries

Device checks use synthetic debug composables, isolated GET-only mocks or the
loopback fixture at `10.0.2.2:4103` on an API-36 arm64 emulator. Process/image
recovery force-stops only the debug app. Production app data is not inspected.
Optimized-release coverage is limited to in-place install, launch and identity
smoke; debug instrumentation is not presented as optimized-release UI testing.

No real-backend inference, physical camera optics, physical/OEM/TalkBack coverage,
store publication or reproducible-build verification is claimed. The existing
backend/attachment compatibility limitations remain. Passing reruns do not prove
the intermittent PPTX timeout is fixed. Signing is for local engineering use,
not public production distribution.
