# Reference mapping and native implementation specification

The eight supplied images are the visual authority. Names below use their visible timestamp suffix; original UUID-prefixed files remain in the attachment inbox and must not enter distributable source/evidence (personal information in settings reference).

| Reference | Target | Key treatment |
|---|---|---|
| 02_05_36 PM | Chat home | Near-white empty center; floating left circle; centered Chat/Work capsule; small bottom suggestions; one-row composer |
| 02_06_00 PM | Work home | Same proportions, Work selected, `Work with AI` placeholder |
| 02_06_22 PM | Work conversation/code | Floating header, right neutral user bubble; full-width assistant; rounded light code with language/copy header |
| 02_07_12 PM | Thinking | Muted inline collapsed label and chevron, not a filled card or automatic reasoning dump |
| 02_08_17 PM | Completed thinking/composer | Human-readable actual duration, collapsed details; content under floating composer |
| 02_08_50 PM | Sidebar | Most-width navigation, large app title/search circle; clean rows/history; translated rounded conversation sliver; blue new button/profile circle |
| 02_09_15 PM | Settings | Gray canvas, circular close, centered neutral editable local identity, large white groups and subtle separators |
| 02_09_34 PM | Conversation menu | Floating upper-right rounded translucent surface, muted title, outline rows, red destructive action |

## Scale and structure

Use Android dp/sp rather than stretching screenshot pixels. Reference screenshots are portrait phone captures with iOS system chrome; crop only for comparison, never draw that chrome. Native Android status/navigation/IME insets remain real. Target 16 dp outer horizontal home margins (conversation 20 dp), 48 dp header touch targets, 44–48 dp visible circular surfaces, roughly 180 × 48 dp two-segment capsule, 56–60 dp empty composer, 24–30 dp composer radius and 24–28 dp large surface radius. These are initial reference-proportioned values to refine against emulator captures, not claims of pixel identity.

Roboto/system sans is the platform-safe legal equivalent to the iOS system font. Body target 16 sp / 25 sp, normal weight; header/selector 16 sp medium or semibold; compact metadata 12–14 sp. User text is not Markdown-styled unnecessarily. Code 13 sp / 21 sp monospace. Light canvas #FFFFFF / #FCFCFC, neutral surfaces #F4F4F4, text #191919, secondary #777777, blue accent #1685F8. Dark equivalent uses #171717 canvas, #252525 surfaces and neutral gray borders, not inverted greens.

## Functional boundaries

- No temporary-chat, feedback, lock, remote project assignment or memory control unless a real safe implementation exists. No cosmetic unsupported controls.
- Empty blue waveform starts Android dictation with explicit service privacy consent; not a claim of real-time voice conversation.
- Model/agent/effort and mode permission explanation remain accessible from contextual controls/settings. Chat tools remain backend denied; Work tools require approval.
- Glass fallback uses translucent fill, hairline stroke and restrained elevation. Do not blur the content itself or incur full-screen offscreen rendering. Actual backdrop blur is not promised.
- Provider-exposed reasoning only. Server timestamp pairs supply `Thought for …`; tool-only activity is labeled processing rather than falsely called thinking.
- Streaming remains immediate 32 ms batching with authoritative terminal corrections and no synthetic token delays. Scroll ownership remains with the reader.
- Settings identity is app-local, not a server account. Never copy names/email/phone from reference images.

## Evidence rules

Only synthetic content appears in captures, comparisons and recordings. Original images containing personal information stay out of delivery; use a neutral redacted reference thumbnail in delivered settings comparison. Record image dimensions, density and inset crops. Aspect ratios must be preserved with padding rather than nonuniform resize. Measurements and limitations belong in a separate redesign verification report; do not overwrite historical performance results.
