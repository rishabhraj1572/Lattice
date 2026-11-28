# Task notification acceptance — 27 November 2026

## Environment and boundary

- Debug APK and instrumentation APK built from the current revision; Android SDK 36 emulator.
- Task execution used only the loopback synthetic fixture on port 4103. No genuine account prompts, tools or mutations were submitted.
- Latest JVM reports: 96 discovered, 12 skipped, 84 executed, zero failures/errors. Ten task-watch ledger tests exercise ID-only decisions, stale snapshots, repeated runs and approval handling.

## Device results

| Setup | Cases | Result |
|---|---:|---|
| Notification permission granted; default OS timeout | 7 | Passed |
| Notification permission revoked | 1 | Passed |
| Data-sync foreground-service timeout temporarily set to 2 seconds | 1 | Passed; prior setting restored |

The seven ordinary cases cover opt-out; completion/privacy/navigation; approval and failure privacy; the stop-monitoring action; recreation and repeated runs; connection-switch shutdown; and unknown outcomes after reconnection. The completion case opens the actual Android notification shade and clicks the visible notification. It verifies that the conversation opens, entry extras/data are absent, and the activity remains lifecycle-observable.

The denial case verifies that opt-in stays off and no service starts. The timeout and stop-action cases verify that only local monitoring stops: fixture work remains active and no backend interruption is sent.

## Findings and corrections

1. The first ordinary suite passed six of seven cases. Completion reached functional assertions but ActivityScenario teardown failed. A repeat using a real shade tap reproduced that lifecycle failure.
2. `MainActivity` had replaced consumed entry intents with an actionless intent. It now clears entry data into a neutral `ACTION_MAIN` / `CATEGORY_LAUNCHER` intent. All seven ordinary cases, including teardown and explicit lifecycle/intent assertions, subsequently passed.
3. The first screenshot `17` showed Home, not the notification shade, and was rejected. The replacement `17-task-completion-generic.png` was pulled from the device and directly inspected: it shows “A server task finished” and generic review text, with no prompt, conversation title, tool payload, host or credential.

## Implemented limits, not guarantees

- Monitoring is opt-in, connection-scoped, visible as a data-sync foreground service and bounded to one hour. It uses the event stream with bounded reconnect/reconciliation, not continuous short-interval polling.
- Notifications are generic, private and local-only. They are not a push service and are not promised after force-stop, system process eviction, revoked permissions, the monitoring deadline or OS timeout.
- Stopping local monitoring never stops a server-owned task. Unknown outcomes are not labelled successful.
- Activity recreation is covered here. Separate actual force-stop/new-PID task restoration passed (preparation 9.211 s; restoration 7.090 s), including active server status, restored preferences/draft, exact final text and no duplicate send; see `../PLATFORM.md`. This does not establish notification delivery while force-stopped. Physical-device OEM battery restrictions have not been tested.

Raw build/device logs remain in excluded `.test-runtime/`; no credentials or private content belong in the delivered evidence.
