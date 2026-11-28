# Lattice 1.1

## Changes

- Completed grouped Chat activity now reads **Thought for X seconds** (with natural minute/hour formatting for longer durations). Complete provider reasoning intervals take precedence; overlaps count once. If reasoning timing is absent/incomplete, complete server response intervals are used and the expanded row explicitly identifies **Response time**, including generation and tools—not isolated thinking. If neither is available, the row says **Thought · duration unavailable** rather than inventing a number. Active, failure, Work-mode, grouping and expansion behavior are preserved.
- A cold app launch starts a new conversation instead of reopening the previous one. Only the last-session navigation pointer is reset. Saved history, conversation-specific drafts, prepared files, recovery records, preferences and unread state are retained. A separate unsent **new-chat** draft can still restore; a previous conversation's draft/files are not moved into it. Home/background resume and configuration recreation keep the same ViewModel and chat. Explicit task-notification navigation still opens its requested conversation; connection links are not replayed on recreation.
- Added a non-interactive, theme-aware bottom scroll fade. Its transparent edge matches the list's bottom content inset; it fades across the 20 dp gap above the measured composer column and stays solid behind the composer. Resizing, keyboard changes, jumping to latest and reader-owned scrolling continue to use the existing padding/following behavior. The existing top fade is unchanged.
- Android version name **1.1**, version code **11**; package and signing identity unchanged.

## Preserved behavior

Single logical-response activity grouping, instruction filtering in display/copy/share,
silent remote-deletion reconciliation, immediate in-app camera attachment,
approval-free Work tools, remembered affirmative Chat approvals and strictly
device-local unread acknowledgement. No server-side read receipts were added.

## Delivery and acceptance

Use the versioned files in `delivery/1.1/`, not mutable Gradle outputs. The exact
tests, screenshots, APK/signature/mapping checks and installation receipt are in
`docs/verification/release-1.1/` and its validation report. Earlier deliveries and
evidence are preserved byte-for-byte; there is no uninstall or app-data clear.

Current-APK device acceptance passes **126 checks across ten groups**. Each JVM
variant passes **245 tests**, with **13 opt-in live-backend cases skipped**;
lint has **zero fatal/errors and 38 retained warnings per variant**. The emulator's
main package was updated in place to **1.1/code 11**, retaining its UID and
first-install timestamp. The settled optimized-release launch was visually checked
as a new chat. See the scoped evidence for exact hashes, attempts and limitations.

This is a locally development-signed engineering release. Device tests use synthetic
composables, isolated GET-only mocks and a local loopback fixture. Optimized-release
acceptance is an in-place install/launch/identity smoke, not live-backend inference,
real-camera optics, physical/OEM/accessibility coverage, store publication or a
reproducible-build claim. Existing backend/attachment compatibility limitations remain.
An intermittent PPTX image-loading timeout was retained in earlier acceptance
attempts; later passing runs do not establish a root cause or a production fix.
Earlier camera fixture failures and an unresponsive emulator are also retained;
restarting the same AVD without wiping data restored connectivity, and the unchanged
full camera group passed. No root cause or production networking fix is claimed.
