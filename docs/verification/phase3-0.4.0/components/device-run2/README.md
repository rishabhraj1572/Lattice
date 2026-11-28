# Component evidence — device run2

Reviewed on 27 November 2026. Android 16 ARM64 `emulator-5554`, 1280 × 2856, density 480. Separate debug/test packages only; the installed 0.3.0 production release and live connection were not changed.

## Results

- `phase3-composer-device-4.xml`: five tests, zero failures/errors/skips; full software IME explicitly enabled.
- `phase3-sidebar-device-3.xml`: four pointer tests, zero failures/errors/skips.
- Independent strict full-IME run6 also passed; its evidence and failed runs3–5 remain under `.test-runtime/`.
- `capture-manifest.json` records the six PNG source paths and SHA-256 hashes. `component-contact-sheet.jpg` is a derived overview, not an original capture.

## Visual review

The selection, attachment-menu and dismissed-menu images show the full Gboard keyboard, a composer entirely above it, and a preserved insertion cursor within the same synthetic draft. The menu stays above the keyboard. Keyboard suggestions can change; that is not a changed editor selection.

The outward, reversed and caught-settlement images show the foreground at different intermediate horizontal positions, with its rounded edge/shadow attached. The sidebar is intentionally empty in this component harness and its long synthetic line starts at the top; these are not integrated app layout defects or proof of reference fidelity. Continuity and stationary-finger assertions come from the pointer tests, not inference from screenshots.

Earlier full-IME failures were not waived. System/hierarchy captures showed Gboard's physical-keyboard toolbar (`input shown`, zero bottom inset). The test now requests its observed “Show on-screen keyboard” action, still requires an inset of at least 180 dp and 20% of window height, and checks composer bounds. Production code was not changed to mask the emulator configuration. `tools/run-phase3-component-tests.py` temporarily sets and then reads back/restores the exact original IME settings; originals are retained in the run's settings JSON.

## Not established

Physical presentation/touch/haptic latency, reference-matched integrated motion, actual picker lifecycle, microphone/transcription quality, TalkBack, OEM/physical-device and 120 Hz acceptance remain unverified. These component passes establish no optimized-release performance improvement.
