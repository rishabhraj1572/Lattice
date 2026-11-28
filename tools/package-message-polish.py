#!/usr/bin/env python3
"""Append-only v1.0 message-polish staging/sealing; never builds or signs."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "delivery/1.0-message-polish"
SCOPE = ROOT / "docs/verification/release-1.0-message-polish"
PREFIX = "lattice-1.0-message-polish"
STAGED = {
    "release.apk": "app/build/outputs/apk/release/app-release.apk",
    "debug.apk": "app/build/outputs/apk/debug/app-debug.apk",
    "android-test.apk": "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
    "release-mapping.txt": "app/build/outputs/mapping/release/mapping.txt",
}


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("stage", "seal"))
    args = parser.parse_args()
    spec = importlib.util.spec_from_file_location("packaging_helpers", ROOT / "tools/package-delivery.py")
    helper = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(helper)
    helper.PREFIX = PREFIX
    for variant in ("release", "debug"):
        helper.assert_current_build(ROOT / STAGED[f"{variant}.apk"], variant)
    baseline = json.loads((ROOT / "app/build/reports/validation/release-1.0-message-polish/preservation-before.json").read_text())
    assert len(baseline["historical"]) == 108
    assert all(sha(ROOT / name) == digest for name, digest in baseline["historical"].items())
    if args.mode == "stage":
        OUT.mkdir(parents=True, exist_ok=False)
        for suffix, source in STAGED.items():
            shutil.copy2(ROOT / source, OUT / f"{PREFIX}-{suffix}")
        print(json.dumps({"staged": {suffix: sha(OUT / f"{PREFIX}-{suffix}") for suffix in STAGED}}, indent=2))
        return
    assert {p.name for p in OUT.iterdir()} == {f"{PREFIX}-{suffix}" for suffix in STAGED}, "Refusing to overwrite a sealed or unknown delivery"
    for suffix, source in STAGED.items():
        assert sha(OUT / f"{PREFIX}-{suffix}") == sha(ROOT / source)
    validation = json.loads((SCOPE / "validation.json").read_text())
    assert validation["result"] == "passed-with-stated-limitations"
    assert validation["installedRelease"]["passed"]
    extras = {"release-notes.md": SCOPE / "RELEASE_NOTES.md", "validation.json": SCOPE / "validation.json"}
    for suffix, source in extras.items():
        shutil.copy2(source, OUT / f"{PREFIX}-{suffix}")
    files = {ROOT / name for name in helper.ROOT_FILES}
    for folder in helper.SOURCE_DIRS:
        files.update(p for p in (ROOT / folder).rglob("*") if p.is_file() and helper.admitted(p))
    assert all(p.is_file() and helper.admitted(p) for p in files)
    assert SCOPE / "README.md" in files and SCOPE / "validation.json" in files
    evidence = {p for p in files if p.is_relative_to(SCOPE)}
    assert len([p for p in evidence if p.suffix == ".png"]) >= 6
    helper.write_archive(OUT / f"{PREFIX}-source.zip", files)
    helper.write_archive(OUT / f"{PREFIX}-evidence.zip", evidence)
    artifacts = [{"file": p.name, "bytes": p.stat().st_size, "sha256": sha(p)} for p in sorted(OUT.iterdir())]
    assert len(artifacts) == 8
    (OUT / f"{PREFIX}-SHA256SUMS.txt").write_text("".join(f'{x["sha256"]}  {x["file"]}\n' for x in artifacts))
    manifest = {"version": "1.0", "versionCode": 10, "applicationId": "app.lattice", "artifacts": artifacts,
        "sourceFileCount": len(files), "evidenceFileCount": len(evidence), "evidenceScope": str(SCOPE.relative_to(ROOT)),
        "signing": "Existing local-development identity, not public production distribution",
        "sourceExcludes": ["signing keys", "local.properties", "credentials", "engine data", "build caches", "APKs", "delivery archives"],
        "status": "Engineering preview; synthetic device acceptance and optimized-release install/launch smoke only"}
    (OUT / f"{PREFIX}-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
