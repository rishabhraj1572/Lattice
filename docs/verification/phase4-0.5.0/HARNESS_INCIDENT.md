# Emulator restart and unavailable production profile

## Observed facts

1. During cycle 18, the existing emulator ceased answering shell echo/getprop and emulator-console commands. The combined synthetic run was interrupted; no real-server prompt was in flight.
2. The identified emulator was terminated with SIGTERM and restarted on the same `Pixel_9_Pro` AVD without `-wipe-data`. The restart included `-no-snapshot-save`, **not** `-no-snapshot-load`.
3. The restart log records `Loading snapshot 'default_boot'` and successful loading. Boot completion was confirmed, but installed application state was not checked before cycle 21.
4. Cycle 21 installed the debug instrumentation APK, then failed before any test because `app.lattice.debug` was absent. Subsequent `pm path`/`pm list packages -u` checks found neither the debug nor production target. The production data-directory and public audit-output directory were also absent in this booted state. No private file contents were read.

## Consequence and response

- The earlier assertion that the existing disk implied preserved app state was insufficient. The old Quick Boot state has no production Lattice profile, so current local draft/profile preservation **cannot be claimed**. These observations do not prove what remains recoverable from other AVD states; no raw disk/Keystore extraction or snapshot manipulation was attempted.
- Existing real-server test receipts remain valid for their recorded attempts. No uncertain creation, prompt, fork or commit was replayed. Remote sessions were not deleted or changed in response to this incident.
- Cycle 22 reinstalls only the isolated debug package to continue synthetic tests. The user subsequently selected **Reinstall for pairing**. Cycle 33 installed the current audit APK (`31baeab967d8e3b43f30f9cbe8ada5f2c4385b56f933fc1aefb124fd886d8b40`) with `adb install -r`, without uninstall/clear-data, and opened Lattice for direct pairing. The user completed pairing; cycle 35 passed the read-only audit and original-fork reconciliation. Credentials were never entered in chat or exported into the project. This authorization and reinstall do not establish recovery of the former local profile/drafts.
- An optimized-release fresh-install smoke can establish launcher/basic UI behavior only. It cannot establish an in-place upgrade preserved the former production profile.

## Prevention

- For an intentionally state-preserving cold restart, disable both snapshot loading and saving (`-no-snapshot-load -no-snapshot-save`) and do not use wipe-data. Do not load a saved snapshot as a substitute for preserving the current runtime.
- Before continuing, verify expected package presence and UID-scoped state through content-free app checks. Stop on unexpected state rather than silently reconstructing production credentials/settings.
- Preserve each failed/interrupted receipt separately; never count a zero-test instrumentation process as functional acceptance.
