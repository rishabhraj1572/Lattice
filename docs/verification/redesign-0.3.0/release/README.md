# Actual APK inspection and release smoke — 0.3.0

The inspected APKs are the exact final surface-capped builds used in acceptance, not substitutes from a clean rebuild. `apk-inspection.json` records hashes, public certificate fingerprints and sizes; `*-signature.txt`, `*-badging.txt` and `*-manifest-xmltree.txt` retain Android SDK inspection output.

| Variant | Application ID | Version | Bytes | Properties |
|---|---|---|---:|---|
| Debug | `app.lattice.debug` | 0.3.0-debug / code 3 | 69,382,785 | Separate ID, debuggable, valid debug signature, backup disabled; no Baseline Profile asset requirement |
| Release | `app.lattice` | 0.3.0 / code 3 | 4,062,479 | R8 minification/resource shrinking, non-debuggable, valid local-development signature, backup disabled, compiled Baseline Profile assets |

No benchmark setup component or selected benchmark/fixture endpoint/text marker was found in either production APK's manifest/DEX. This bounded marker check is not a complete security audit. The earlier inspection script incorrectly required profile assets in debug; it stopped after writing debug inspection outputs. The corrected read-only inspection requires them only for release and does not rebuild or replace either APK.

## Actual-release execution

`adb install -r` upgraded the installed 0.2.0 release to 0.3.0 **without clearing app data**. The active existing profile was independently confirmed as the isolated unauthenticated fixture `http://10.0.2.2:4103`. The other saved profile was not selected, edited or forgotten; no genuine-account prompt, mutation or private-message read was used.

`release-smoke.json` and five PNGs verify:

- Connected Chat home and native Kotlin/table rendering, including the synthetic-fixture disclaimer.
- Intermediate streaming prefix and visible Stop control while the server task was running.
- Exact authoritative terminal correction; late delta absent; one user/assistant pair; Chat deny-all policy read back; zero remote interrupts in this smoke. Stop visibility here is distinct from earlier debug cancellation tests.
- Synthetic 300-message history with answer 150 visible.

The external Python fixture is test infrastructure, not an app-bundled response generator. No production inference was claimed. Consent UI for Android dictation is implemented/tested separately, not exercised as a real speech service in this smoke.

## Memory and distribution boundary

Six sequential memory snapshots share PID 15398, three per state at two-second intervals, no forced GC. Median total PSS is **46.254 MiB idle / 49.271 MiB at 300 messages**. `memory-summary.json` and `memory-*.txt` retain the samples. These are not peak/leak measurements.

The supplied release uses a **local-development signing identity**, not a production distribution identity or a security certification. Physical/OEM devices, lower APIs, real audio/optical scanning, long-running background endurance and production deployment remain unverified. Keep the tested APKs: the extracted-source build passed, but strict payload comparison failed for release `classes.dex`/compiled profile and debug `classes4.dex`, not just fresh signatures. The rebuilt release mapping also differs. Behavioral equivalence and the precise cause remain unproven; see [the packaging report](../packaging/README.md). Neither rebuilt APK nor its mapping replaced the tested delivery.
