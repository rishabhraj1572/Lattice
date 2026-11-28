# Native visual review — revision 0.2.0

## Official references inspected on 27 November 2026

- OpenAI Help Center, *Using the new experience in the ChatGPT mobile app*: `https://help.openai.com/en/articles/20001723-using-the-new-experience-in-the-chatgpt-mobile-app`.
- The linked official Google Play listing, publisher OpenAI: `https://play.google.com/store/apps/details?id=com.openai.chatgpt`; inspected its published conversation/composer image at full resolution, not an unofficial recreation.

The Help Center describes a staged Home/Explore rollout, not one guaranteed layout for every account. The Play listing's promotional conversation image itself includes iPhone-style chrome, so it is a visual-content reference, **not an Android system-chrome or pixel-equivalence oracle**. Lattice does not claim to implement ChatGPT's proprietary Home, memory, account, voice, or Explore services.

## Comparison and intentional differences

| Reference convention | Lattice treatment |
|---|---|
| Quiet conversation canvas, readable left-aligned assistant output, lightly surfaced user message | Native Compose messages; no assistant bubble clipping; native code/table/link blocks rather than a WebView. |
| Rounded bottom composer; clear add, dictation and send controls; input stays above keyboard | Native rounded composer with explicit accessibility labels. Actual light/dark IME captures are separate acceptance, not inferred from keyboard-hidden screens. |
| History is a first-class navigation destination; current references vary between Home/Explore and sidebar affordances | Retains a searchable native history drawer and new-conversation action. Lattice-specific workspace selection and archive/pin controls remain. |
| Tools and response activity should not dominate ordinary reading | Collapsed provider-exposed thinking summary; expandable real tool details; server-timestamp duration only. |
| Official branding and product-specific capabilities | Deliberately not copied. Lattice retains its name, hub mark, muted green palette, Chat/Work permission controls and explicit server connection. |

## Direct inspection completed

- `01-home-light.png`: Lattice home and suggestion hierarchy; no official logo.
- `02-history.png`: native search/navigation, readable session rows.
- `03-rich-content.png`: code and table layout, message actions.
- `04-agent-picker.png`: model/agent/variant sheet; server-origin descriptions and selection check.
- `06-approval.png`, `07-form.png`: readable permission scope, denial/once actions and conditional form controls. These are keyboard-hidden reference captures, not IME acceptance.
- `08-dark-large-history.png`: dark 300-message conversation; **large history count**, not system-large-font evidence.
- Sibling `../streaming/11`–`16` images: real selected Work mode, exact final correction at response tail, exposed thinking summary, tool-running/failure/server timing and Jump to latest. Assistant clipping was fixed and the corrected captures inspected.

## Final post-repair IME / system-text review

Both `VisualAcceptanceTest.keyboardThemesHistoryAndActivity` runs passed after the bounded-request layout repair: default text **32.290 s**, 1.5× system text **32.277 s**. The harness requires the actual software IME inset to be at least 180 dp and 20% of window height and verifies focused-input geometry; a keyboard toolbar alone is not accepted. Emulator stylus handwriting was temporarily disabled. Font scale, hardware-keyboard and stylus settings were restored.

Directly inspected refreshed `standard-*` and `large-*` home light/dark, history dark, keyboard light/dark, approval, focused form input, scrolled form/Submit, thinking collapsed/expanded, tool running and terminal activity images. The large-text focused-input/form/approval images were inspected individually; the remaining captures were inspected in readable contact sheets. Findings:

- Composer, send/stop and mode controls remain above full Gboard in both themes/text sizes. No selection popup obscures the repaired captures.
- Pending requests remain below the app bar. Their bounded area scrolls: at 1.5× text the focused field is visible above the IME, and Submit is reachable by scrolling without displacing the composer.
- Welcome suggestions are intentionally scrollable/cropped when keyboard or larger text reduces available height; no claim is made that all welcome content fits simultaneously.
- History truncates long session titles with ellipses without covering row controls. Activity labels wrap at larger text; input/error code blocks intentionally scroll horizontally. Completed output remains readable at the response tail, so an earlier activity header can be offscreen.
- Only the synthetic provider-exposed summary is shown. Running/failed tools and paired server-timestamp durations are distinct; the test fixture's error is expected, not an app failure.

Walkthrough video metadata: `standard-walkthrough.mp4` **33.710678 s / 2,355,756 bytes**, `large-walkthrough.mp4` **34.029056 s / 2,914,758 bytes**, both **720×1606**. Decoded and visually inspected frames at **2, 6, 10, 14, 18, 22, 26 and 30 seconds** from each recording. The early launcher/setup frame is not app acceptance evidence; subsequent samples cover keyboard/theme changes, home, exposed activity, terminal tool output and form entry/scrolling. This is sampled visual review, not a claim to have watched every frame or measured animation smoothness from the recordings. Performance is measured separately.

## Rejected evidence and repair history

Earlier accessory-toolbar captures were rejected as full-IME evidence. Actual full-IME review then found large-text form overlap with the app bar. Production layout moved requests out of the unconstrained Scaffold bottom bar into bounded scrollable content above the composer. The first post-repair harness used an ambiguous `Lattice` text selector (the offscreen drawer has the same name); it was corrected to the unique `Open history` app-bar button. Final bounds/focused-field/scroll-to-Submit assertions and recaptures passed. The post-repair full Compose suite passed **18/18 in 110.304 s**; `../tests/compose-results.json` retains sanitized cases.

No physical-device, TalkBack, landscape/foldable/tablet or frame-by-frame visual equivalence acceptance is claimed.
