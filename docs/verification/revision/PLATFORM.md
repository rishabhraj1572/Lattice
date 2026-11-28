# Platform acceptance — 0.2.0 revision

27 November 2026. API-36 arm64 emulator only. All task/message input below is synthetic and uses the isolated fixture on port 4103. These results do not replace genuine-account connectivity acceptance, which is retained separately as inventory-only evidence.

| Acceptance | Result | What was actually checked |
|---|---|---|
| MainActivity entry | 3/3, 8.329 s | Restricted HTTPS tunnel manifest routes; cold invalid URI consumed and not replayed after recreation; warm invalid URI preserves draft/profile. No valid single-use credential was replayed. |
| Process recovery preparation | 1/1, 9.211 s | Held server task, Work/model/effort, persisted unsent draft and session. |
| Actual force-stop/new process | 1/1, 7.090 s | Host confirmed one active task and zero interruptions after force-stop. Different app PID; wait for server active-status reconciliation; restored preferences/draft; exact terminal messages; one user message, no duplicated send. |
| Camera/settings/torch | 1/1, 18.007 s | Actual runtime denial, Android app settings grant, return to camera preview, flashlight on/off controls, pause/resume and dismiss. Emulator advertises flashlight. |
| Secure scanner | 1/1, 1.333 s | Native dialog `FLAG_SECURE`; OS screenshot central content is over 98% black; no decoded content accepted. Temporary screenshot deleted. |
| Gallery QR | 1/1, 7.733 s | MediaStore-staged synthetic QR selected through the real Android 16 Photo Picker; exact decoded result; scanner dismisses; staged image deleted. |
| Reduced motion | 1/1, 8.580 s | All Android animation scales disabled before launch; thinking-card captures 1.2 s apart match exactly; summary remains expandable; no fabricated duration. |
| Post-repair default text/full IME | 1/1, 32.290 s | Real full-key Gboard light/dark; inset ≥180 dp and ≥20% window height; composer above IME, focused form field visible, requests below app bar and Submit scroll-accessible. |
| Post-repair 1.5× system text/full IME | 1/1, 32.277 s | Same geometry checks at larger system text; directly inspected repaired form/approval captures, contact sheets and eight sampled recording frames. Settings restored. |

## Corrections and rejected evidence

- Cold-link ActivityScenario originally timed out because the app immediately replaces the URI-bearing intent with a neutral launcher intent. The test now uses Android's lifecycle monitor rather than retaining sensitive entry data for the harness.
- First restart verification asserted busy while cached messages were already available but server active status had not yet reconciled. The corrected wait requires both busy and the session in the server-active set. No production persistence change was needed.
- First gallery acceptance assumed the older media-module package. The observed picker was `com.google.android.photopicker`; the harness now admits verified system-picker variants and selects the sole staged photo. No production scanner change was needed.
- The camera harness restored the original grant and user-set/user-fixed flags. Reduced-motion harness restored `window_animation_scale=1.0`, `transition_animation_scale=1.0`, and the originally absent `animator_duration_scale`. Font/keyboard visual tests preserve their own settings separately.
- Toolbar-only IME images were rejected. Real full-keyboard inspection found large-text form overlap; production requests now occupy bounded scrollable content above the composer. An ambiguous post-repair title selector was replaced with the unique history-button anchor. Both final runs passed and their refreshed images/recording samples were inspected; see `visual/README.md` for exact scope and intentional scrolling.

## Limits

No physical-camera optical QR scan, physical LED brightness, OEM camera lifecycle/battery restrictions, expired genuine-code redemption, TalkBack session, lower Android API device or long-running background endurance result is claimed. Gallery and decoder tests are not a substitute for an optical camera test. Running tasks remain server-owned; force-stopping Android cannot run a local monitor or deliver local notifications until Android permits the app to run again.
