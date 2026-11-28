# Test scope, fixes and provenance — 0.3.0

## Final surface-capped source

| Check | Result | Retained evidence |
|---|---|---|
| Offline JVM | 103 discovered; 91 passed; 12 opt-in live skips; zero failures/errors | `jvm-lint-final.json` |
| Debug and release lint | Zero errors / 26 warnings each | `jvm-lint-final.json`; three deprecated-icon compiler sites also remain |
| `LatticeUiTest,RedesignUiTest` | 23/23, 78.926 s | `compose-final.txt` |
| Compact/landscape viewport | 1/1 each, 14.901 / 16.393 s | `viewport-final.txt`, `../viewports/manifest.json` |
| Default/1.5× full-IME visual runner | 1/1 each, 27.425 / 27.387 s | `visual-final.txt`, captures/recordings |
| Baseline Profile collection | 1/1; 24,236 rules / 1,415 app rules | `../performance/baseline-collection.json` |
| Optimized-target macrobenchmark | 2/2, 42.168 s, **not a performance-budget pass** | `../performance/instrumentation.txt` |
| Actual optimized release | Synthetic upgrade/rendering/streaming/correction/300-message smoke passed | `../release/release-smoke.json` |

Compose checks retain real mode policy read-back, active-task guards, streaming races/final corrections, Stop, pending approvals/forms, settings/local-profile behavior, foreign-conversation menu actions, confirmation before deletion, drafts and reader-owned scrolling. An empty blue waveform requests Android dictation with consent; actual speech recognition/audio remains unverified. No deliberate UI delay was added to make screenshots appear smooth.

## Draft-loss investigation: do not erase the failures

An earlier full run passed 21/22 and failed `cachedOfflineRestoreAndReconnect`: expected `A locally restored draft`, observed empty input. It used an arbitrary 600 ms persistence sleep. A pre-fix diagnostic full rerun passed 22/22; this does **not** establish the initial failure's precise scheduling cause.

A separate deterministic immediate-reconnect regression then reproduced cancellation-induced draft loss (1 test / 1 failure). `DraftStore.kt` now owns main-thread-confined keyed drafts, coalesces 350 ms writes, serializes write/clear operations, flushes on navigation/background and rejects stale reads. Six JVM regressions cover the store. The offline UI test now waits for an explicitly completed persistence condition instead of guessing a 600 ms delay; the deterministic reconnect/navigation case remains. Targeted post-fix UI passed 2/2 and the final 23-case suite passed.

Retained provenance: `draft-initial-intermittent.txt`, `draft-prefix-diagnostic-pass.txt`, `draft-deterministic-before.txt`, `draft-targeted-after.txt`. They describe their original code stage, not four final-binary reruns. Abrupt process death before a disk write completes can still lose recent input; attachments are memory-only until sent.

## Earlier redesign platform checks

These passed **before the final composer layout fixes**. Their behavior was not removed, but they are not relabelled as final-APK reruns:

- Connection/entry native controls: 12/12, 15.965 s (`connection-entry-earlier.txt`).
- Scanner/gallery/platform paths: 3/3, 16.993 s (`scanner-earlier.txt`); physical optical scanning remains unverified.
- Notifications: ordinary 7/7, denial 1/1, shortened OS timeout 1/1. Local monitor stop/timeout does not interrupt server work (`notifications-*-earlier.txt`).
- Force-stop recovery: held-task preparation and distinct-process verification each 1/1 (`recovery-*-earlier.txt`).
- Reduced motion: 1/1, 2.974 s (`reduced-motion-earlier.txt`). Accessibility labels/semantics are exercised; no TalkBack audit was completed.
- The isolated V2 policy invocation succeeded without inference/tools (`isolated-policy-earlier.txt`); historical detailed 2-case policy evidence is under `../../revision/`. Final mock policy cases and actual-release Chat deny-all read-back are distinct checks.

All of these use synthetic/isolated services, never the genuine authenticated engines. Historical 0.2.0 tests remain historical. `jvm-lint.json` is an earlier redesign snapshot; use `jvm-lint-final.json` for final counts.

## Remaining acceptance

No physical/OEM device, API 28–35 runtime, TalkBack, tablet/foldable, actual optical scan, dictation/TTS audio or endurance acceptance. Full-content readiness, streaming latency and memory peak/leak tests are absent. V1 sending deliberately fails closed. A successful instrumentation invocation does not negate residual visual limitations or measured startup overruns.
