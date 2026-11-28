# Lattice 1.0 — clean Chat activity

Android package `app.lattice`, version **1.0**, version code **10**. This is an
updated, locally development-signed release APK, not a store publication.
R8 optimization, resource shrinking, the existing signing identity, and the
black-on-white Lattice icon are retained.

## Changes

- Chat groups provider-exposed reasoning and every tool step for a logical
  response inside one **Thinking** section, collapsed by default.
- Expanding Thinking reveals the ordered activity and individually expandable
  tool inputs, outputs, progress, and failures. Live changes and saved expansion
  state remain supported; explicit retries keep separate response groups.
- Tool-only assistant steps no longer leave separate cards or empty gaps in
  Chat. Final answers, response-level errors, attachments, and message actions
  remain outside Thinking.
- Conversation search counts only rendered rows, so hiding intermediate tool
  rows does not move search jumps away from the matching answer.
- Work keeps its inline tool timeline. Grouping does not change tool approval
  policy, backend requests, stored messages, or provider payloads.
- Durations remain labelled as provider-reported reasoning intervals or overall
  response time; overall response time is not described as isolated thinking.

## Preservation

Tool-instruction filtering, silent deleted-history reconciliation, immediate
camera attachment, approval-free Work tools, and remembered affirmative Chat
approvals are retained. Their production implementations are unchanged by this
UI update. No uninstall, data clear, credential migration, commit, or push is
part of this delivery.

## Install in place

```sh
adb -s emulator-5554 install -r delivery/1.0-chat-thinking/lattice-1.0-release.apk
```

Use the release APK for `app.lattice`; the debug APK uses the separate
`app.lattice.debug` package. Stop on an install/signature error rather than
uninstalling or clearing data. Version name and code intentionally remain 1.0/10.

## Delivery and verification

The fresh `delivery/1.0-chat-thinking/` folder contains the release and debug
APKs, matching R8 mapping, full allowlisted source, current scoped evidence,
release notes, validation, manifest, and checksums. Earlier deliveries are not
overwritten. The separate installation receipt records the actual emulator
update and launch after packaging.

See `docs/verification/release-1.0-chat-thinking/README.md` for exact test results,
retained unsuccessful attempts, and acceptance limits. Synthetic debug UI tests
are not optimized-release end-to-end acceptance. The optimized release receives
package/signature/alignment/mapping checks and an emulator installation/launch
smoke check. No new real-backend, physical-device, OEM, lower-API, or comprehensive
accessibility acceptance is claimed. Install UID/first-install continuity is
not a byte-for-byte private-data audit.
