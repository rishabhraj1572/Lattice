# Freshness rejection and genuine rebuild

The first packaging attempt stopped at its debug freshness guard: `Rebuild app-debug.apk; newer input: app/build.gradle.kts`. It copied no artifacts. The guard was not disabled and no APK/input timestamp was forged.

`./gradlew :app:assembleDebug :app:assembleRelease --rerun-tasks --console=plain` then succeeded: 92 tasks executed. At rebuild time the 173 frozen non-documentation inputs were not edited. A later packaging-only verifier amendment is separately disclosed in `VERIFIER-AMENDMENT.md`; all app/build inputs remain unchanged. New APK hashes:

- Debug: `06eac3790cbc1e9097df523f2922a0e4f236aec6fba571d6d30f053982ed2dd7`
- Release: `8c865f62bf9b65bfbe93de69782b103969bf3c54987dd426083ec15626b7a57b`

Both differ from the previous binaries. ZIP payload comparison found changed debug `classes4.dex`, release `classes.dex` and release `assets/dexopt/baseline.prof`; other entry payloads matched. This does **not** establish semantic equivalence. The exact previous APKs are retained privately, while sanitized hashes/differences are public here. The earlier inspection is retained as `../release/apk-inspection-build13.json`; no historical failure or acceptance receipt is erased.

The final inspection in `../release/apk-inspection.json` verifies the rebuilt APK signatures, package/version, nondebuggable release and both ART profile assets. The release certificate still matches Phase 4; the new R8 mapping hash is `9269ad5d12f86345596881aa76aae282ec621dea96c32ba2ea388cb6195662e7`.

Fresh JVM execution after the rebuild passed 177/189 tests with 12 skips, no failures/errors; debug instrumentation and `lintDebug` built successfully. The rebuilt device suite passed 73/74 with one explicit IME skip, process recovery passed across PID 21912 → 21986, and rebuilt release smoke showed connected My Openwork. The final preservation witness retained UID/first-install identity but failed preference-byte identity; it is disclosed rather than weakened. The original IME failure and unresolved real cross-client/performance acceptance remain open.
