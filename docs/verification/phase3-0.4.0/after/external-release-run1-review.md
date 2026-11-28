# Optimized observer run 1 — retained pre-send failure

The original `external-release-run1/` evidence is unchanged. Its run-record SHA-256 is `7c442e3feca1e5fdeed457de3351bd4bb4aaead806144e440804b58cabcb2cdc`; an independent read-only review verified all five file hashes recorded there. Review outputs are in `.test-runtime/phase3-optimized-failure-review-1/`.

## Finding

Instrumentation timed out at `Phase3ReleaseInteractionTest.kt:72`, waiting for the composer before sample 0, not during a submission. The fixture's counters match the provisioning record: two active reads, two approval reads, **zero prompt requests and accepted prompts**, no active execution, pending ACK or pending snapshot. Missing counters mean zero in this fixture. No reset, replay or send occurred during the review.

All 18 available one-second video samples were reviewed in `overview.jpg` (18.011456-second MP4). After profile read-back the observer opened history on an already-fresh welcome screen and immediately clicked an unqualified `Chat` node. The sidebar remained open. Its animation is interruptible and intentionally captures input while settling; merely finding a node does not prove the button is settled or unoccluded. The observer's fallback was unsafe navigation, not evidence that a prompt or app execution failed. The recording cannot distinguish which early `Chat` node received that tap.

## Safety read-back

- Installed optimized target remains build 1: `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- Production remains 0.3.0/code 3 and hash `6984d5c75b1865719b906a77269de5b11e8d54b3fad3f1e44062574bb5d15de3`.
- All 124 selected source/configuration files still matched build 1 before observer correction.
- IME settings remain 1/0; the Google recognition service is unchanged.
- The recording was pulled successfully and FFprobe decodes its metadata. Owned PID 5787 no longer exists; no `screenrecord` is running. The independent review sent no signal. The original runner reported no stop error.

## Narrow correction and acceptance boundary

Only observer navigation needs correction: use the already-fresh welcome composer, close history if necessary, and wait for a visibly stable enabled composer before typing. Do not reopen history and click the first `Chat` node. Add a separate no-send device regression covering profile read-back and repeated fresh-composer preparation before any new ten-send observation.

Build 1 target/release APKs and its attested source archive remain immutable. A rebuilt observer has different provenance and must be verified and recorded separately. This failed run is not an accepted latency sample and proves no Phase 3 latency improvement.
