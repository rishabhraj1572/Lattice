# Dynamic reference analysis — before production edits

## Provenance and review coverage
Actual attachment: `WhatsApp Video 2026-11-27 at 4.03.48 PM.mp4`, not the requested `ScreenRecording_11-27-2026 15-58-05_1.mp4`. FFprobe: 52.491667 s, H.264 384×848, 3,146 frames, average 59.9333 fps, AAC audio. Every frame decoded to JPEG and timestamp-indexed; full-frame adjacent luminance differences computed for all 3,146 frames. Visually inspected all six overview sheets (105 evenly spaced samples, 0–52 s) and all 24 transition sheets (430 consecutive frames, with overlap). This is not a claim that every one of the 3,146 frames was separately visually inspected. `probe.json`, `frame-index.json`, `all-frame-motion.csv`, `transition-index.json` and `tools/analyze-phase3-video.py` retain provenance.

The WhatsApp-recompressed and downscaled recording is sufficient to study order, proportions and approximate visible motion. It cannot prove the original app's implementation, frame presentation timestamps, exact easing formula, touch latency, haptics, network latency, real audio amplitude or hidden reasoning timing. Timing estimates below are visual bounds, approximately one or more 16.7 ms frames, not instrumented touch-to-display results. The reference is iOS: preserve Android IME/back/accessibility rather than imitate an iOS keyboard.

## Entire sequence and motion findings

| Source time | Observed behavior | Native implementation implication |
|---|---|---|
| 0–1.2 s | Off-white home, floating top Chat/Work pill and circular controls; slim bottom capsule; suggestion sits immediately above composer. | Keep existing branding/theme; don't introduce Material top/bottom bars. |
| ~1.25–1.48 s | Keyboard rises; composer rises with it and expands into a two-row rounded surface. Movement is fastest early, then settles. 1.55–1.83 s is stationary. | Consume native animated IME insets without a second conflicting position animation. Cap input/composer in compact height. |
| 2.3–4.1 s | `Hi` entered; cursor remains after text; plus at lower left, reasoning/mic/send lower right. Blue send appears without moving text. | Keep a stable text field and its selection, not alternate text-field trees. |
| 4.13–4.30 s | Reasoning track expands horizontally from its icon; other composer controls fade. Blue selected fill, white knob and three discrete dots; label `Medium` above. Keyboard stays open and is softened in the reference. | Compact anchored accessible selector, immediate local drag feedback, persist only backend-supported levels. No expensive full-screen blur necessary. |
| 5.10–5.38 s | Thumb follows a drag from medium toward high, nearly monotonically, not delayed discrete button jumps. | Finger-owned position while dragging; animate only programmatic selection/settling. |
| 6.80–6.90 s | Track contracts back to icon in roughly 100–150 ms, other controls return, text/keyboard unchanged. | Short reversible transition, no focus reset. |
| 9.02–9.3 s; 11.28–11.50 s | Attachment card scales/translates from plus, initially smaller then expands; tall rounded translucent white container with five icon rows, checkmark on Think harder. Keyboard remains visible. | Non-focus-stealing anchored menu, working camera/photos/files/MCP/effort only; preserve draft and selection. |
| 10.37–10.52 s | Attachment card contracts toward plus in ~150 ms. Composer changes to compact one-line after Think harder is disabled; `Hi` and cursor survive. | State-driven layout; dismiss without hiding IME or rewriting draft. |
| 12.5–14.5 s | Reasoning enabled again, selector opens, high chosen, selector closes. | Selected level is discoverable from compact control; retain actual model variant semantics. |
| 14.85–15.35 s | First submitted text lifts out of composer immediately, travels to upper right over ~350–500 ms, bubble materializes, keyboard drops. Home segmented header crossfades to conversation actions. | Show optimistic message before network completion; stable keys and restrained placement transition, never defer text until animation/server ack. |
| 15.5–17.6 s | Collapsed `Thinking` while generating, large natural empty region beneath. | Immediate truthful pending state; distinguish local submitting/processing from provider reasoning. |
| 17.70–18.5 s | First assistant line progresses in small word-like increments with a faint leading-edge opacity change. Actions appear below completed prose while Stop may remain briefly. | Render available chunks immediately; no word/sentence buffer or typewriter queue. Final content authoritative. |
| 19.5–20.5 s | Same attachment menu from conversation, dismiss leaves layout/draft intact. | Same shared composer/menu implementation on home and conversation. |
| 21–22.4 s | Keyboard opens without replacing header; `Ok` sent; previous turn shifts above viewport, new user message takes upper position, spinner/dot below. | Allocate space for newest turn without repeatedly stealing scroll. |
| 23–25.2 s | Blue activity dot, scroll-to-bottom circle above composer; response appears; native vertical scroll retains content position. | Own scroll state per conversation; gestures revoke automatic following until reader returns. |
| 25.27–25.6 s | Sidebar reveal translates main surface right with rounded left corners; sidebar underneath, little dimming and restrained shadow; top status region stays platform-owned. | Gesture position drives translation/corners, interruptible spring settling; don't cancel server tasks. |
| 26.78–27.2 s; 29.70–30.87 s | Partial-close/reopen motions track finger, reversals are possible. Second release closes while keyboard starts to rise. | Use native drag state, velocity/threshold settlement; avoid a binary animate-to-open gesture. |
| 31–33.4 s | Keyboard remains, conversation scrolls; microphone starts inline recording. | Don't launch a modal system recognition activity for the finished design. |
| 33.42–33.54 s | Text controls crossfade to cancel, a thin baseline waveform, stop square and blue arrow. Keyboard stays in place. | Immediate starting state, actual recognizer readiness distinguished from mic active. |
| 34–36.5 s | Waveform history scrolls left, last bars grow/shrink with speech; not periodic identical sine bars. | Consume real RMS callbacks, bounded ring buffer and inexpensive Canvas; silence stays flat. |
| ~36.6–37.83 s | Stop becomes progress arc, waveform freezes/fades; input remains unavailable while recognition completes. | Explicit transcribing state with cancel/timeout/error; no auto-send. |
| 37.83–38.5 s | Normal controls return; recognized `Hello, hello, hello, hello, hello.` becomes editable text with cursor at end. | Insert once at preserved selection, guard late results after cancel/navigation, preserve previous draft. |
| 40.12–40.5 s | Transcribed text sent; keyboard drops; user bubble moves up and generation begins. | Same send pipeline, not a voice-only backend path. |
| 42.5–43.5 s | Assistant text streams and actions settle. | No artificial reveal backlog. |
| 43.65–48.2 s | Second dictation without keyboard, real variable waveform, transcribing around 47.4 s; `Nice` appears and is sent. | Recording layout independent of IME state; don't force keyboard open/closed. |
| 48.2–52.49 s | New bubble moves up, blue pending dot; response begins at ~51.22 s. Recording ends shortly after response appears. | Retain response loading until actual completion; don't infer final timing from truncated video. |

## Geometry and style to preserve/refine
At source resolution, composer is almost full width (roughly 95%, ~8 px side margins when expanded); resting capsule is slightly inset. Compact height is roughly 44–48 px; focused two-row surface roughly 86–94 px. Shapes have hairline neutral borders and very soft shadows, not thick strokes. Reasoning track spans roughly 85% width. Attachment card is roughly 70% width, left anchored. Icons are small visually but need Android minimum accessible hit targets. User bubbles are very pale blue with darker desaturated-blue text, assistant prose unboxed. Header floats over scrolling content. Scroll button is centered horizontally above composer, not attached to a Material FAB rail. The sidebar takes roughly 78–84% width when fully revealed, leaving conversation as a rounded trailing sliver. Font/dp mapping is approximate because recording density is unknown; prior static screenshots remain the static authority.

## Priority discrepancies to check against Lattice baseline
1. Does sending wait for creation/policy/POST before user message visibility? Fix with stable optimistic state, never by skipping safety.
2. Is SSE live and ready before prompt dispatch? A launched coroutine is not proof of subscription readiness.
3. Does each token cause Room writes/history fetches/global UI invalidation? Measure, then bound/coalesce necessary work without reveal delays.
4. Does dictation launch a system activity rather than inline recognition? Replace with genuine lifecycle-safe recognition, no decorative waveform.
5. Is composer selection held as a string instead of selection-aware state? Preserve cursor across recomposition and menu changes.
6. Are sidebar gestures binary rather than position-owned? Keep reversals continuous.
7. Do floating controls occlude large-font code/activity? Measure content insets, not just composer bounds.

## Non-goals / no unsupported claims
Do not copy account name, private history, unsupported Plugins/voice features or source suggestions into the app. Do not expose hidden chain-of-thought. No exact haptic/easing/120 Hz/physical-device claim follows from this compressed 60 fps recording. No latency improvement has yet been measured or implemented.
