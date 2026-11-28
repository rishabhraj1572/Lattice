# Packaging-only amendment after the input freeze

`build-inputs.json` remains immutable, SHA-256 `a691635d5060fa98ce324117f85841a0897bc3796ff80b45add48d8dc0df26aa`, with 173 non-documentation inputs. The final source is **not** byte-identical to all 173 frozen inputs: only `tools/verify-phase5-delivery.py` changed. The other 172 inputs, including every app/build input and packaging implementation, retain their frozen bytes. All 29 historical delivery files retain their captured hashes.

The verifier initially required the earlier passing preservation witness. The forced-rebuild witness actually failed preference-byte identity. The amended verifier checks that raw result, its separate reconciliation receipt, the rebuilt APK hash and release smoke consistently, without declaring state preservation passed. It also pins the original snapshot and checks this one exact verifier amendment through `verifier-amendment.json`. Unlisted edits or input membership changes still fail. The original snapshot is not replaced or regenerated.

The packaging receipt's `result=passed` means exact archive/binary/checksum integrity only. It reports `finalPreservationWitnessPassed=false`, `frozenNonDocumentationInputsUnchanged=false`, 172 unchanged inputs and one documented packaging-only amendment. This is neither a product-acceptance waiver nor evidence that the rebuilt APKs are semantically equivalent to earlier binaries.

`test_final_delivery.py` exercises truthful failure disclosure, rejection of contradictory outcomes, exact amendment hashes, and rejection of extra/missing/modified inputs. Documentation and these tests do not participate in APK compilation.
