# Phase 4 packaging protocol

The release is an engineering preview, not complete acceptance. `docs/PHASE4_CHECKLIST.md` remains authoritative. Product APKs are build 26; later instrumentation-only builds update observers/receipts without altering those product binaries.

1. `python3 tools/verify-phase4-delivery.py --snapshot` freezes allowlisted non-documentation inputs, prior delivery files and all six Phase 3 seals. It refuses to replace a freeze.
2. `python3 tools/package-delivery.py` packages existing exact debug/release APKs, R8 mapping, allowlisted source and **current Phase 4** evidence. It refuses stale product inputs. Source additionally retains historical documentation as historical; the scoped evidence archive does not promote it to new acceptance.
3. `python3 tools/verify-phase4-delivery.py` compares every archive member byte-for-byte against its admitted source, rejects extra/duplicate/unsafe entries, verifies CRCs/permissions/checksums, matches APKs/mapping/inspection/release smoke, and rechecks frozen inputs, prior deliveries and historical seals.
4. The validation receipt is delivered as `delivery/lattice-0.5.0-validation.json`, outside the archives to avoid self-referential hashes. Versioned manifest/checksums describe the five primary artifacts. No earlier delivery or seal is rewritten.

Only explicitly sanitized receipts and reviewed synthetic screenshots enter current evidence. Production UI captures, credentials, private runtime data, signing keys, local configuration and build caches are excluded. Verification checks private-key block patterns but deliberately does not read credentials to perform a known-private-value scan. This is not a security certification or extracted-source rebuild claim. Local-development signing is not production distribution.
