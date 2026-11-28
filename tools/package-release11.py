#!/usr/bin/env python3
"""Append-only v1.1 staging and sealing. Never build, sign, install, or alter history."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "delivery/1.1"
SCOPE = ROOT / "docs/verification/release-1.1"
PREFIX = "lattice-1.1"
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
    baseline = json.loads((SCOPE / "preservation-before.json").read_text())
    assert baseline["historical"]
    assert all(sha(ROOT / name) == digest for name, digest in baseline["historical"].items())
    inspection = json.loads((SCOPE / "packaging/package-verification.json").read_text())
    for variant, suffix in (("release", "release"), ("debug", "debug"), ("androidTest", "android-test")):
        assert sha(ROOT / STAGED[f"{suffix}.apk"]) == inspection["apks"][variant]["sha256"]
    assert sha(ROOT / STAGED["release-mapping.txt"]) == inspection["mapping"]["sha256"]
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
    assert validation["result"] == "passed-with-stated-limitations" and validation["versionCode"] == 11
    assert validation["installedRelease"]["passed"]
    for suffix, source in {"release-notes.md": ROOT / "docs/RELEASE_1.1.md", "validation.json": SCOPE / "validation.json"}.items():
        shutil.copy2(source, OUT / f"{PREFIX}-{suffix}")
    files = {ROOT / name for name in helper.ROOT_FILES}
    for folder in helper.SOURCE_DIRS:
        files.update(p for p in (ROOT / folder).rglob("*") if p.is_file() and helper.admitted(p))
    assert all(p.is_file() and helper.admitted(p) for p in files)
    assert SCOPE / "README.md" in files and SCOPE / "validation.json" in files
    evidence = {p for p in files if p.is_relative_to(SCOPE)}
    assert len([p for p in evidence if p.suffix == ".png"]) >= 10
    helper.write_archive(OUT / f"{PREFIX}-source.zip", files)
    helper.write_archive(OUT / f"{PREFIX}-evidence.zip", evidence)
    artifacts = [{"file": p.name, "bytes": p.stat().st_size, "sha256": sha(p)} for p in sorted(OUT.iterdir())]
    assert len(artifacts) == 8
    (OUT / f"{PREFIX}-SHA256SUMS.txt").write_text("".join(f'{x["sha256"]}  {x["file"]}\n' for x in artifacts))
    manifest = {"version": "1.1", "versionCode": 11, "applicationId": "app.lattice", "artifacts": artifacts,
        "sourceFileCount": len(files), "evidenceFileCount": len(evidence), "evidenceScope": str(SCOPE.relative_to(ROOT)),
        "signing": "Existing local-development identity, not public production distribution",
        "sourceExcludes": ["signing keys", "local.properties", "credentials", "engine data", "build caches", "APKs", "delivery archives"],
        "status": "Engineering release; synthetic device acceptance and optimized-release install/launch smoke only"}
    (OUT / f"{PREFIX}-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
