# Retained failed attempts

These synthetic runs are retained as failures, not counted as acceptance.
All used the isolated debug package and synthetic fixtures, not saved profiles.

- **Device 1:** the host timed out after 120 seconds. Recovered device output
  reported 37 tests and three failures, but there was no normal host receipt.
  PPTX evidence selected two Compose roots; the screenshot now selects the
  dialog. The gallery also lost UiAutomation after the host timeout. Later runs
  use an unbounded host background job (the runner still has a 600-second limit).
- **Device 2:** 38 tests, three failures: the new frame-driven reader test,
  first PDF render, and the 100-image gallery's first-image wait. The original
  runner summary did not count failed runs; the instrumentation text preserves
  the exact counts and failures. The current runner counts both outcomes.
- **Targeted 3:** three tests, one failure. A slow swipe and settled-reader
  assertion passed, as did PDF rendering/cleanup. Gallery semantics proved the
  list had returned to latest immediately after jumping to the first row.
- **Targeted 4:** 15 tests, one failure in the newly added semantic-jump test.
  It selected only the first line of a user message, which is a single multi-line
  Text node. The test now selects the complete, exact user-message text. The
  gallery, settled-reader, initial PDF and PDF retry cases all passed this run.

The reader regression previously sampled a still-moving fling; it now uses a
one-second swipe, settles the clock for three seconds, and asserts both reader
ownership and an unchanged position after appending. This is not a weakened
assertion. Separately, the gallery exposed a real scroll-ownership race: the
generic scrolling observer could see the old bottom at the start of a semantic
jump and restore following. Production now resumes only from consumed nested
scroll movement or the completed explicit jump. A dedicated accessibility-style
jump regression covers this independently of image decoding.

The intermittent PDF timeout has not been explained by a later pass. Diagnostic
request/private-copy counts and semantic-root dumps are retained on any new
timeout; final passing runs do not retroactively turn this attempt into a pass.
