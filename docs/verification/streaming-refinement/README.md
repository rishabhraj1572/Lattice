# Progressive streaming refinement (after the 0.8.0 delivery)

This is a presentation-only source refinement, not a new release. Version remains
0.8.0/code 8. The installed main `app.lattice` and the immutable `delivery/phase8/`
artifacts are not updated by this work.

## Behaviour

- Each newly revealed range keeps its own immutable arrival time. Later packets
  cannot restart or dim earlier ranges; cached history is immediate.
- New live responses also animate their first packet. Text begins fully
  transparent and uses a 220 ms smoothstep fade with a 24 ms source-order stagger.
- A five-tap 0.65 dp soft-focus kernel sharpens only the unsettled glyph frontier.
  The four soft samples lose weight as the sharp centre gains weight. Weighted
  offscreen composition preserves text colours and coverage without API-31-only
  `RenderEffect`; settled content uses its normal rendering path.
- Reveal credit is fractional and frame-clock driven, with burst catch-up and a
  12,000-character resynchronisation threshold. No cursor or per-glyph coroutine.
- Reduced motion, non-live history and replacement snapshots bypass the effect.
  Grapheme boundaries are respected within the available text; a live packet
  ending in a high surrogate waits for its continuation without an idle loop.
- Glyph boxes are read after the current text layout, not from a previous packet.
  Source positions are retained through blocks, Markdown links and table cells,
  including repeated code text matching the fence language. RTL gradients follow
  source order. Copying code uses the authoritative full source, not the buffered
  presentation.

## Scope and performance

The implementation changes are limited to progressive/rich text presentation and
source-offset tracking; synthetic unit/UI tests cover the rendering behavior.
No PDF recognition, attachment upload payload, authentication, backend,
persistence or conversation-deletion behaviour changes. No production
credentials are read.

The effect is clipped to visible unsettled glyph boxes and stable text bypasses
it; each sample still asks Compose to draw the text layout, so this is not a
physical-device frame-time benchmark or proof of performance on every GPU/API
level. Arrival bands expire after 244 ms.

## Validation

The baseline is `.test-runtime/streaming-refinement-before.json`. The focused UI
suite passed 14/14 tests on API 36. Debug JVM tests passed (211 passed, 12
skipped); release JVM tests passed (211 passed, 12 skipped), and release
compilation/assembly succeeded. Debug lint completed with 38 warnings. An
initial broader 42-test synthetic sweep passed 40 tests and had two 8-second
preview-retry timeouts in unrelated PDF/PPTX tests; both affected cases passed
on isolated reruns. The final full synthetic sweep passed 42/42 tests. All 58
historical delivery files and the installed main-package version/code, UID and
APK hash match the baseline.

The test runner updates only `app.lattice.debug` and its test package in place,
without uninstalling, clearing app data, or launching authenticated main content.
The existing real-server upload-directory/`sandbox:` compatibility and intermittent
PDF timeout questions are outside this refinement and remain unverified.
