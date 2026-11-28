# Lattice 1.0 — message polish

28 November 2026 · engineering preview · existing local-development signing identity

## Changes

- Replaced the pre-response “Processing…” placeholder with one gently expanding and contracting blue circle. Fetch/history skeletons and active Thinking presentation are unchanged.
- Matched light and dark user-bubble colors to the supplied references while retaining the existing layout and message actions.
- Added blue unread dots to conversation history. Read status is local to this installation and scoped to the connection profile; no server read receipts are sent.
- Existing history starts quietly. New assistant replies remain unread until the latest reply version is displayed at the conversation tail in an unobscured, foreground, idle conversation. Opening a conversation or viewing earlier messages does not clear its dot.

## Compatibility and preservation

Package `app.lattice`, version name `1.0`, and version code `10` are unchanged. The release was installed in place on the emulator with the existing signing identity. No uninstall or app-data clear occurred; UID and first-install timestamp are preserved. All 108 historical delivery files are unchanged. Changes remain uncommitted and unpushed.

Thinking grouping, tool-instruction filtering, silent deletion reconciliation, immediate camera attachment, approval-free Work tools, and remembered affirmative Chat approvals remain intact under the synthetic regression checks.

## Verification

- Final device acceptance: 99/99 checks passed (72 synthetic, 24 synchronization/policy, 3 camera).
- Each debug/release JVM suite: 238 passed, 13 live-backend cases skipped, no failures/errors.
- Each debug/release lint report: 38 warnings, zero fatal/errors. Optimized release assembly passed.
- APK signature/identity/16 KiB alignment, baseline profile assets, and R8 mapping were verified. The installed release hash matches the staged artifact, and the app resumed successfully.
- Earlier fixture failures and one transient PPTX-preview timeout are retained in the evidence. The diagnostic run and full final rerun passed without changing production preview code.

Feature verification used synthetic debug instrumentation and loopback fixtures. Optimized-release acceptance is limited to package inspection and in-place install/launch smoke. Real-backend inference and physical-camera optics were not validated. See `README.md` and `validation.json` in the matching verification scope for full results and limitations.
