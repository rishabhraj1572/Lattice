# Packaging and independent validation — 0.3.0

The delivery is separate from historical 0.2.0 artifacts. `tools/package-delivery.py` copies already tested APKs; it does not build/sign them. It rejects stale product inputs and wrong metadata, packages allowlisted source and current evidence, and emits versioned checksums/manifest. `tools/test-package-delivery.py` passed **7/7** offline regressions covering current evidence scope, stale APK rejection, exclusions, variant-aware profile handling, deterministic archive writing and file modes. `packaging-regressions.txt` retains the result; `validator-self-checks.json` records five synthetic helper checks.

Source excludes local signing keys/settings, `.test-runtime`, `.research`, engine data/logs, caches, APKs and original reference attachments. Public evidence includes masked comparison exports, not private pairing material. The evidence ZIP is limited to `docs/verification/redesign-0.3.0/`; the source ZIP also retains clearly labelled historical public documentation/evidence.

The first packaging invocation stopped before copying APKs: its generic timestamp check treated the final release Baseline Profile as a debug input. Inspection confirmed debug had no profile assets and the retained final Gradle build marked debug up to date; release was rebuilt after profile generation. The corrected check excludes **only** `baseline-prof.txt` for debug, with regression coverage. Release still checks the profile timestamp, and all other product input checks remain. Neither APK was touched, re-signed or replaced to bypass this check.

## Extracted-source build: passed; payload comparison: failed

The source ZIP was extracted into a fresh temporary project with **no copied project outputs, project cache, local settings or signing key**. A fresh local-development release key was generated. The build used the installed JDK/SDK and existing shared Gradle dependency/distribution cache, with `--offline --no-build-cache --rerun-tasks`; this is not a network-empty machine or a fresh global Gradle cache. Live test opt-ins were unset, and no device/account tests were run during this rebuild.

- Gradle: **224/224 tasks executed**, successful in **2m 25s**.
- JVM: **103 discovered / 91 passed / 12 deliberate live skips / zero failures or errors**. All case names are in [clean-rebuild-jvm.json](clean-rebuild-jvm.json).
- Lint: **zero errors / seven warnings per variant**. The 19 missing warning occurrences versus the retained 26-warning report are exclusively dependency/plugin version hints; no new non-version issue was accepted. Exact differences are in [clean-rebuild.json](clean-rebuild.json).
- Extracted debug, release, instrumentation and benchmark APKs built. The rebuilt release signature verified and differs from the delivered local-development certificate, as expected for its fresh key. Rebuilt APKs were not installed or substituted for the tested binaries.

**The strict reproducibility validator exited 1, not success.** Excluding only JAR signatures and the ZIP-external APK signing block:

| Variant | Matching payload entries | Different entries |
|---|---:|---|
| Debug | 159/160 | `classes4.dex` |
| Release | 147/149 | `classes.dex`, `assets/dexopt/baseline.prof` |

The clean release R8 mapping also differs; the delivered mapping remains the original mapping paired with the tested release. Source Baseline Profile text is unchanged, but the compiled profile is not byte-identical. The [generated-code investigation](generated-code-investigation.json) found differences in two debug and three release retained JVM classes, including generated Compose recomposition/memoization checks. Selected normalized `javap` diffs are retained here. This does **not** prove DEX semantic equivalence; the precise cause, clean/incremental compiler-state hypothesis and behavioral impact remain unresolved.

The strict script aborted before writing its normal receipt. [clean-rebuild.json](clean-rebuild.json) explicitly records that failure and was recovered from the completed log, extracted source, test/lint XML and APKs without replaying the build. [clean-rebuild-build.txt](clean-rebuild-build.txt) is the path-sanitized original build transcript. The report's result is `payload_mismatch`; buildability is a separate passed result. `tools/verify-source-rebuild.py` remains strict rather than being weakened to label this a successful reproduction.

## Archive integrity and privacy

Independent archive checks passed after retaining the rebuild failure: exact current source/evidence membership and bytes, CRCs, versioned artifact sizes/SHA-256 values, executable wrapper mode, known private-value/key-block exclusions, unchanged tested APK hashes, and **all seven historical 0.2.0 delivery hashes**. The evidence archive is a subset of source and contains 73 PNGs (including review sheets), two walkthroughs and eight current Perfetto traces. Reference originals are excluded; visual masking and bounded known-private-value scans are separate checks, not exhaustive privacy certification.

Final closure repackages documentation/evidence only. All **83 non-documentation source/tool/build files** retain fingerprint `7f46385495351baae47e6824ba6ac6c495e2072d109283f5ccea993c54790c78` and match the extracted project. The source-archive SHA in the rebuild receipt refers to its initial extraction, not the final documentation-bearing ZIP; it is not presented as a final archive checksum.

The standalone `delivery/lattice-0.3.0-validation.json` records final artifact hashes, archive results and final-versus-extracted source differences outside the archives to avoid a self-hash cycle. Its rebuild result must remain separate from archive integrity. `tools/verify-delivery.py --require-rebuild` intentionally cannot pass this receipt: that option requires a matching release payload. The final archive check is run **without** that option and reports `rebuildRequiredAndVerified: false`; it is not a workaround or a reproducibility acceptance.

See [evidence-integrity.json](evidence-integrity.json), [build-inputs.json](build-inputs.json) and [historical-0.2.0-sha256.json](historical-0.2.0-sha256.json) for retained integrity scope and protected hashes. Final delivery remains a locally signed engineering preview with the visual, performance, device and reproducibility gaps stated in the current compatibility report.
