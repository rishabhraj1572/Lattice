# Authorized retained-editor read — stopped before capture

This is a separately identified follow-up to the immutable `observer11-source-review-1/` snapshot. **It does not change or reseal that earlier review or its four related documents.** Its historical statements about authorization remain statements about that earlier snapshot.

## Authorization received in this turn

- Ownership/disposition answer: **“Mine—disposable test text.”** The person confirms authority over the unexpected draft and identifies it as disposable. This does not establish its origin, current bytes, connection or conversation.
- Scope answer: **“Authorize read-only capture.”** Save exact text and readable scope metadata locally only if the isolated target's editor is already present. No launch, navigation, input, dismissal, selection action, replacement or send. Stop if unavailable, scope uncertain or text differs again. See `authorization.json`.
- A text/hierarchy capture is not a full-state backup or demonstrated restoration procedure. No replacement or recovery operation was authorized.

## Result: `stopped-no-retry`

The single invocation of `capture_once.py --capture-authorized` acquired the shared device lock and verified the previous eight-file seal, expected-text evidence and exact local APK pins. It then performed **six read-only ADB commands** on `emulator-5554`: existing-device status, installed target/observer APK paths and hashes, and one window-focus metadata read.

- The installed isolated target matched build1: `0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45`.
- The installed observer matched observer11: `4ad54da1eca55967a3998ec0fa8654a3be064af9349dbc4249931b295ffc568c`.
- The scope guard **did not establish that the exact target MainActivity was already unambiguously focused**. It stopped with `Target MainActivity is not unambiguously already focused; do not launch or navigate`.
- **No hierarchy command, observer instrumentation, editor read, draft capture, screenshot, target launch, navigation, input, settings write, installation, build, fixture request or send occurred.** No editor/captured-text file exists. There was no retry or postfailure device read.
- Production `app.lattice` and genuine engines were not accessed. Fixture counters and settings were not re-read, so their current state and request/acceptance deltas are **not measured**, not asserted unchanged or zero.

The raw window metadata was used only in memory and was not persisted. The command's output length and SHA-256 remain in `run-record.json`; they do not independently recover the actual foreground window or distinguish a different foreground from an unrecognised dump format. Do not infer the current screen, draft state, or cause from the guard failure.

Run-record SHA-256: `569aa1820d5b64e602228d7afd28b79464a1fe43f5b4b0eeaf7b14b48e387131`.

## Evidence and limits

`capture_once.py` uses a closed device-command allowlist, exclusive initial run-record creation and the shared lock. Its intended hierarchy path would filter to one focused/enabled non-password target editor subtree, preserve exact XML-mediated UTF-8 text, and stop on discrepancy. That path was **not executed**. It does not establish synchronized native offsets; `selected` and `focused` XML attributes are not selection ranges. The archived observer routine was left unused because it also performs fixture reads and whole-screen/hierarchy captures outside this narrowed scope.

`test-results.txt` records **8/8 passing offline synthetic-parser/allowlist tests** in 0.001s. These are not runtime editor, UI-interaction or selection acceptance. `verification.json` checks the saved invocation, six-command ledger, file hashes, absence of editor captures and preservation of the old eight-file seal without another device call. `SHA256SUMS` covers this follow-up's seven other files using workspace-relative paths and excludes itself.

## Remaining gate

**Device interaction is paused again.** Current draft bytes, readable connection/view/conversation scope and native selection offsets remain unobserved. There is no recovery backup and no integrated-run4. The disposable-text classification does not extend the capture authorization into launch, navigation, replacement or a new test. Agree a new bounded access/recovery/disposition plan before any such action; do not rerun this capture or diagnostic4. Strict integrated selection, genuine audio and release acceptance remain open; Phase 3 is **not release-ready**.
