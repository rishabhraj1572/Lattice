# v1.1 publishing scope

The GitHub publication is separate from the already sealed local engineering delivery. No product source, APK, signing identity, R8 mapping, acceptance result, or historical delivery is changed merely to improve repository presentation.

## What belongs in Git

- Root Gradle configuration/wrappers, Android production sources/resources, Room schemas, JVM/instrumentation tests, and isolated benchmark targets.
- Source tools, project documentation, version-scoped Markdown reports, and reviewed/resized README screenshots with provenance.
- `README.md` and the explicitly named `AGENT.md` contributor/agent guide.

Build outputs, private runtime data, signing material, local configuration, caches, and delivery ZIPs/APKs are excluded. Large raw historical screenshots, traces, videos, fixture captures, copied source snapshots, and device logs are not duplicated into Git history. References in historical evidence narratives describe their original archive-relative paths; extract the sealed source/evidence archives to inspect that raw material. Those narratives are records of their own versions, not current behavior or fresh acceptance.

## Sealed release assets

The files originally sealed in `delivery/1.1/` are intended for the GitHub release named `v1.1`:

| Artifact | Purpose |
|---|---|
| `lattice-1.1-release.apk` | Optimized, locally development-signed `app.lattice` APK |
| `lattice-1.1-debug.apk` | Separate debug application |
| `lattice-1.1-android-test.apk` | Matching debug instrumentation APK |
| `lattice-1.1-release-mapping.txt` | Exact R8 mapping for the supplied release |
| `lattice-1.1-release-notes.md` | Original sealed release notes |
| `lattice-1.1-validation.json` | Version-scoped acceptance/installation validation |
| `lattice-1.1-source.zip` | Original allowlisted source and retained historical evidence |
| `lattice-1.1-evidence.zip` | Full scoped v1.1 evidence, including failed attempts |
| `lattice-1.1-SHA256SUMS.txt` | Checksums for the eight original payload artifacts |
| `lattice-1.1-manifest.json` | Original artifact sizes/hashes and packaging scope |

The original checksum list intentionally does not list itself or the subsequently written manifest. Preserve its contents; do not rewrite it to disguise that original scope. Publication/upload status is verified separately rather than inferred from this list.

## Documentation added after sealing

The professional README, `AGENT.md`, this publication note, screenshot derivatives/provenance, additional ignore rules, and targeted corrections to current build/architecture/compatibility documentation postdate the sealed binary. Historical raw evidence and archives remain unchanged. GitHub's automatic source archives represent the tagged repository tree; they are not byte-identical to `lattice-1.1-source.zip` and are not a reproducible-build guarantee.

The current documentation corrects stale Chat/Work descriptions in earlier guides: v1.1 V2 Chat asks for tool approval and Work allows tools, with session-policy read-back before send. Old phase reports retain their original wording as historical evidence. Camera behavior is immediate attachment, not a new confirmation step.

For acceptance counts and unresolved limitations, use [the v1.1 verification narrative](verification/release-1.1/README.md) and the unchanged validation/evidence assets. The release remains a locally development-signed engineering release, not store publication or public production-distribution certification.
