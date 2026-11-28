# Source and delivery verification — 0.2.0

This folder records the archive/build gate for the engineering-preview delivery. It does not convert scoped emulator acceptance into production certification. Historical 0.1.0 delivery files are preserved separately.

## Actual outcome

Clean offline Gradle build **succeeded in 3m 4s, 224/224 actionable tasks executed**. Debug/release/Android-test/benchmark APKs built. JVM: **96 discovered, 84 executed, 12 opt-in live cases skipped, zero failures/errors**. Both offline lint variants: **zero errors / 6 warnings**, versus zero errors / 25 warnings in the earlier build. The 19 absent warning occurrences are dependency/version hints; the remaining six issues are unchanged. Nothing was suppressed or upgraded. The first verifier expected exactly 25 warnings and stopped **after the successful build**; the completed outputs were inspected without replaying that build or generating another key.

The rebuilt release verifies with a distinct fresh development certificate and matches **all 149 uncompressed ZIP payload entries** of the tested delivered release after excluding only signature material. Release source-to-payload equivalence is verified; a newly signed APK hash is expected to differ. All 70 non-documentation input hashes and all six historical delivery files remained unchanged.

Final regenerated archives passed CRC, exact allowlisted membership/current-file-content, checksum/manifest, inspected-APK and known-private-value/key-block checks. Source: **237 entries**. Revision evidence: **94 entries**, including **47 images, two walkthrough videos and eight Perfetto traces**. The checked executable wrapper mode is preserved. Delivery paths are the seven versioned `delivery/lattice-0.2.0-*` files listed in the root README; final sizes/hashes are in the external manifest/checksum file.

**Debug reproducibility limitation:** rebuilt debug differs in `classes3.dex` and `classes4.dex`. All 30,703 class descriptors match, including each DEX's inventory, but semantic equivalence of those differing bytes and the cause of nondeterminism were **not** proved. Do not claim a byte-reproducible debug build. The delivered debug is the original tested artifact; it was not silently replaced with this fresh build. See `debug-dex-comparison.json` and `clean-rebuild.json`.

## Reproducible input boundary

`build-inputs.json` enumerates **70 non-documentation files** with per-file byte sizes and SHA-256 values: application/test/benchmark source, Room schema, Gradle files/wrapper and tools. It excludes README/TASKS, `.gitignore` and `docs/`. Aggregate **`f6a2365f3f5b905ca62ec0ad932ec1ad5687239d45bf1edfce664426b6ff69a1`** uses the explicitly documented sorted per-file digest-line algorithm.

The final-code Baseline Profile hash independently matches `../performance/baseline-collection.json`. This fully specified packaging fingerprint complements the earlier collection-time source digest; it does not pretend they use the same algorithm. Documentation/evidence may be updated after the clean build; production, test, benchmark, Gradle and tool bytes must remain identical.

## Clean extraction and offline rebuild

`clean-rebuild.json` records the result, command, elapsed time, case names/counts, lint totals, rebuilt artifact hashes, signing certificates and payload comparison. The source ZIP's extraction-time hash is retained there. Final delivery archives are regenerated to include this report; their hashes therefore differ from the extraction-time ZIP. The non-documentation fingerprint is the bridge between those archive snapshots, not a claim that a self-containing report was present before its own build.

The verification uses a fresh isolated extracted directory, no copied project build outputs or local settings, and a newly generated **development** release key. Only the installed SDK/JDK and previously cached Gradle distribution/dependencies are reused. `--offline --no-build-cache --rerun-tasks` prevents dependency downloading/build-cache reuse and forces task execution; live/inference opt-in environment variables are unset. It is not a claim of a freshly downloaded toolchain, hermetic machine image or network-denying OS sandbox.

Reproduction after following `docs/BUILD_AND_CONNECT.md` prerequisites and extracting the source:

```sh
unset LATTICE_LIVE_TESTS LATTICE_INFERENCE_TESTS
bash tools/generate-local-signing.sh
./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest \
  :app:assembleBenchmark :benchmark:assembleBenchmark :app:testDebugUnitTest \
  :app:lintDebug :app:lintRelease \
  --offline --no-build-cache --rerun-tasks --console=plain
```

Offline mode requires dependencies to have already been cached. Release signing certificates are expected to differ for a new key; compare uncompressed ZIP payload entries excluding only JAR signature files and the APK's ZIP-external signing block, not signed APK hashes. The delivered APK keeps the original locally tested identity, not the newly generated rebuild key. No device instrumentation or performance run is repeated by this source-only build.

## Archive safety and final checks

The source allowlist includes scripts/wrapper, native sources/tests, schemas, docs, screenshots and evidence. It excludes `.signing/`, local SDK/signing properties, `.test-runtime/`, `.research/`, build caches/outputs, APKs and private/runtime binary types. Both symlink files and files reached through a symlink parent are rejected. The separate evidence ZIP contains only `docs/verification/revision/` and is a subset of the source ZIP.

`archive-safety.json` describes scoped path, known-private-value and key-block checks. Exact private comparison values are loaded only inside the verifier and never printed or archived. This is not a comprehensive independent secret scan; synthetic-only capture provenance and prior visual inspection are also essential.

After final regeneration, verify every artifact against `delivery/lattice-0.2.0-SHA256SUMS.txt` and the versioned manifest; verify ZIP integrity, exact allowlisted membership/file contents, executable wrapper mode, required images/recordings/traces, inspected APK hashes and unchanged non-documentation inputs. Final metadata hashes are deliberately external to the source archive to avoid self-reference. Original historical delivery hashes must also remain unchanged.
