# Observer11 / selection-source offline review

Scope: independent recomputation of saved local files and historical records. **No device, network/fixture, build, install, UI/input, recorder or send calls.** This review does not establish present installed state, draft ownership, native-selection acceptance or release readiness.

## Verified inputs and boundaries

- Build1:124 exact archived source/configuration members,39 recorded output hashes and95 currently recorded `app/` entries match. The three older changed selected entries are the release-interaction observer and its two measurement/safety Python files. Three newer integrated observer/runner/test files were added to the selected map. Review documents and runtime files are outside that selected map; this is not exhaustive unrecorded-file coverage.
- Observer4–11: each127-entry archive has exact membership, no duplicate members and matching per-entry hashes; all recorded APK/log/archive hashes match. Observer4 remains a failed compile with no APK. Observer11's127 recorded entries also match the current selected files.
- Observer11: APK/source ZIP/build-record hashes match their prior pins. Its **saved**, not newly executed, log reports31 actionable Gradle tasks,4 executed/27 up-to-date, one deprecated `recycle()` warning and19 passing mocked Python safety tests. These do not establish device acceptance.
- Saved install11 record links the exact build record/APK and historical observer10→11 upgrade. Recorded production/target/settings/fixture snapshots match before/after, with30 requests/acceptances and no pending work. The current installer bytes match its recorded digest. The build record does not hash the builder helper; this review hashes the currently inspected helper only and cannot retroactively attest its historical bytes or prove compilation derivation.
- Source analysis: saved Compose1.10.0 JAR hash, extracted-member equality and offline dependency-log hash match. Source anchors are193 (undefined cursor),3009/3020 (getters) and2622 (semantic selection event). This supports the content-description offset explanation, **not proven runtime causality or an explanation for the missing event**. No redownload/publisher authentication or APK payload reproduction was performed.
- Integrated-runs1–3 and diagnostics1–4: **57** recorded evidence hashes match. Saved request/acceptance deltas are zero. Run2 has `activeReads`/`approvalReads` each+1 and must not be described as whole-fixture-unchanged. Prior recorder-cleanup observations remain historical. Diagnostic4 has just two log files and no captured subtree.
- The latest saved unexpected draft is referenced by its existing review path, UTF-8 digest,40-character length and trailing U+0020, without copying its text into this report. Its origin/ownership remain unknown and present state was not rechecked. Follow `../DRAFT_PRESERVATION.md`; no integrated-run4 has been attempted.

`verification.json` records the consumed input hashes and rechecks all of them before writing. Its artifact inventory prepares later packaging; it is not a final distribution manifest. Existing evidence is read-only. See `../../ARTIFACT_PACKAGING_PLAN.md` and `../../OPTIMIZED_COMPARISON.md` for packaging/acceptance boundaries.

## Persisted report and checksum seal

The exclusive `--write` invocation completed successfully. The report contains **285 consumed input hashes** and verifies **57 recorded run-evidence files**. Its SHA-256 is `c6202e145973714052c1d21834586427e24894b77586aace37fc4b4224572602`. The report was read back before sealing; it retains `releaseReady=false`, unknown draft ownership, no live-state recheck and no native-subtree acceptance.

`SHA256SUMS` covers the four review files (`README.md`, `verify_offline.py`, `test_verify_offline.py`, `verification.json`) and the four related documents (`docs/PHASE3_CHECKLIST.md`, the optimized comparison, packaging plan and draft-preservation plan). It uses workspace-relative paths and excludes itself. Check it from the workspace root:

```sh
shasum -a 256 -c docs/verification/phase3-0.4.0/integrated/observer11-source-review-1/SHA256SUMS
```

This eight-file seal records the reviewed documentation snapshot; it is separate from the report's285-input inventory and all historical evidence manifests. A later documentation change will intentionally invalidate that snapshot check and needs a separately identified review, not silent resealing.

## Recompute without replaying interactions

From the workspace root:

```sh
python3 -B docs/verification/phase3-0.4.0/integrated/observer11-source-review-1/verify_offline.py
```

This reads local evidence and prints a new recomputation; it does not change the sealed report. The original `--write` invocation creates `verification.json` exclusively and refuses overwrite. Do not use build/install/diagnostic runners to retrieve verification results.

The six new offline verifier unit tests passed once in this continuation (**6 tests,0 failures,0.005s**): exact archive, changed content, extra member, duplicate member, unsafe relative names and refusal to overwrite an existing report. Command used:

```sh
python3 -B -m unittest discover -s docs/verification/phase3-0.4.0/integrated/observer11-source-review-1 -p test_verify_offline.py -v
```

This paragraph summarizes the observed tool result, not an invented raw test log. The tests use only fresh temporary directories owned by this verifier and do not invoke Android or existing device tests. `SHA256SUMS` seals this review's files after report read-back; it does not replace historical input manifests.
