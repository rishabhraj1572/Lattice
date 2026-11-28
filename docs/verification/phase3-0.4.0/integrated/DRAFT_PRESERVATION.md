# Unexpected retained draft — preservation and recovery gate

Status: **interaction paused; no recovery, replacement or new integrated run performed**. This is a plan, not evidence that the device still holds the saved state or that a restorable app-state backup exists.

## Preserved observation

- Historical expected text and requested `beta` selection belong to diagnostic3, not the present device.
- Diagnostic4's run-record SHA-256 is `27da3b1bdfbcb2d6442c5e0b2c11864773a4a81440080c7ebe2979db07827de3`. Its `Retained draft differs; leave it untouched` failure occurred before its first capture. It performed no navigation, text replacement, selection action or send. Do not rerun it.
- The subsequent saved read-back is in `selection-diagnostic4-review-1/verification.json`, key `currentTargetEditor.text`. It records a different, non-synthetic draft. Preserve those exact UTF-8 text bytes: **40 characters, final U+0020**, SHA-256 `266b2763c624b5ce5e262d4c5fd8871da7487b5b9075baf412ea5c37cceddfdc`. Do not trim or normalize it. This document deliberately points to the existing text instead of making additional copies of potentially user-owned content.
- That review records a focused/enabled target editor and then-current package/settings/fixture snapshots. Its `current*` JSON property names are historical labels, **not fresh assertions**. Origin, timing, connection/conversation ownership and disposition of the different draft are unresolved; do not attribute a cause.
- `observer11-source-review-1/verification.json` recomputes saved hashes only. No live state was read in this continuation.

## Frozen boundaries

Do not navigate, press Back, dismiss a keyboard/menu, change focus, choose a model, replace text, start a conversation, re-provision, clear data, force-stop or otherwise prepare a supposedly clean composer. Do not use a send to diagnose ownership. Do not reset fixture4103 or call its mutating `/test/config` endpoint. Preserve memory-only attachment/privacy rules; never copy attachment bytes into a recovery ledger.

Keep production `app.lattice`, its historical task/data and genuine engines54980/55005 outside this work. No app rebuild/install, IME substitution, default-recognizer change, semantics workaround or weakened selection assertion is a recovery step. Existing installation provenance does not authorize further UI mutation.

## Required sequence before resuming interaction

1. **Obtain an explicit ownership/disposition decision.** Explain that the latest saved target read-back differs from the earlier synthetic text. Establish whether the person owns/intends to keep that draft and what recovery route they authorize. Do not assume that non-synthetic means disposable, that its origin is known, or that a prior synthetic test authorizes overwriting it. This continuation has not obtained that decision.
2. **Agree a bounded read-only capture first.** If authorized, use a fresh evidence name and the exact immutable target/observer identities with the shared lock. Inspect only the isolated target's already-present editor/subtree and relevant scope metadata, without input, launch/navigation, dismissal, picker activity or network submission. Compare raw text including trailing whitespace to the expected state. If the editor is not already available, the scope is uncertain or the text differs again, stop and preserve the discrepancy; do not navigate to make the read work. Do not replay diagnostic4.
3. **Record recovery limits honestly.** Keep the captured text in explicitly approved local evidence, preserve its exact encoding/hash and note any readable connection/view/conversation ownership and selection. Do not infer unreadable native offsets. A text/screenshot capture does not back up durable revisions, all saved state or memory-only attachments and is not a demonstrated restoration procedure. Do not alter the draft until the person has a sufficient recovery route and expressly approves its disposition. No automatic restore, reset or retry is permitted.
4. **Resolve strict selection evidence without changing build1.** Observer11's bounded subtree method is compiled but has not produced a capture. Start read-only if permitted. If it cannot expose exact, target-owned, synchronized native offsets, retain that blocker. Any later selection action needs its own fresh-name, explicitly scoped single-action plan; an accepted action/highlight or unrelated IME cursor dump cannot satisfy the assertion. Do not switch IMEs, alter app semantics or lower the full-IME threshold to obtain a pass.
5. **Re-establish all gates before an integrated send.** Only an explicitly permitted empty/synthetic retained state, reliable native offsets, known profile/ownership and a fresh evidence name can enter the existing integrated runner. Archive the expected retained draft before navigation; discover the actual original model/variant rather than assuming them. Build/archive/install a fresh-number observer only if necessary, keeping build1 app bytes unchanged. Stop after any uncertain failure; restore preferences only after successful completion. No integrated-run4 has been attempted.

Until those gates are met, continue only offline evidence/documentation or clearly provisional exact-byte packaging. Genuine audio acceptance remains a separate unmet requirement; synthetic speech or disclosure Cancel cannot close it.
