#!/usr/bin/env python3
"""Independent scoped APK/archive verification; no install or private-data reads."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SCOPE = Path("docs/verification/release-1.0-message-polish")
OUT = ROOT / "delivery/1.0-message-polish"
PREFIX = "lattice-1.0-message-polish"
ROOT_FILES = {".gitignore", "README.md", "TASKS.md", "build.gradle.kts", "settings.gradle.kts",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle.kts", "app/proguard-rules.pro", "benchmark/build.gradle.kts"}
FOLDERS = ("app/src", "app/schemas", "benchmark/src", "gradle", "docs", "tools")
FORBIDDEN = {"__pycache__", ".DS_Store", "build", ".gradle", ".signing", ".test-runtime", ".research", ".tools", "delivery"}
SUFFIXES = {".apk", ".aab", ".jks", ".keystore", ".pyc", ".pem", ".key", ".p12", ".pfx", ".log", ".hprof", ".heapdump", ".db", ".sqlite"}
CERT = "d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91"
BUILD_TOOLS = Path.home() / "Library/Android/sdk/build-tools/36.0.0"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def admitted(path):
    return (not path.is_symlink() and not any(p.is_symlink() for p in path.parents if p != ROOT.parent)
        and not set(path.relative_to(ROOT).parts) & FORBIDDEN and path.suffix.lower() not in SUFFIXES
        and not path.name.startswith(".env") and path.name not in {"local.properties", "signing.properties"})


def inspect_apk(path, raw=None, label=None):
    def run(name, *args):
        p = subprocess.run([str(BUILD_TOOLS / name), *args, str(path)], capture_output=True, text=True, timeout=120)
        if raw:
            (raw / f"{label}-{name}.txt").write_text(p.stdout + p.stderr)
        assert p.returncode == 0, f"{name} failed: {p.stderr}"
        return p.stdout
    signature = run("apksigner", "verify", "--verbose", "--print-certs")
    run("zipalign", "-c", "-P", "16", "4")
    badging = run("aapt", "dump", "badging")
    package = re.search(r"package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging)
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        assets = {i.filename: i.file_size for i in z.infolist() if i.filename in ("assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm")}
    return {"path": str(path.relative_to(ROOT)), "sha256": sha(path.read_bytes()), "bytes": path.stat().st_size,
        "applicationId": package[1], "versionCode": int(package[2]) if package[2] else None, "versionName": package[3],
        "debuggable": "application-debuggable" in badging,
        "certificateSha256": re.search(r"Signer #1 certificate SHA-256 digest: ([a-f0-9]+)", signature)[1],
        "signatureVerified": True, "alignment16KiBVerified": True, "baselineAssets": assets}


def preflight():
    folder = ROOT / SCOPE / "packaging"
    raw = folder / "raw"
    raw.mkdir(parents=True, exist_ok=True)
    apks = {variant: inspect_apk(ROOT / path, raw, variant) for variant, path in {
        "release": "app/build/outputs/apk/release/app-release.apk", "debug": "app/build/outputs/apk/debug/app-debug.apk",
        "androidTest": "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"}.items()}
    assert (apks["release"]["applicationId"], apks["release"]["versionCode"], apks["release"]["versionName"], apks["release"]["debuggable"]) == ("app.lattice", 10, "1.0", False)
    assert apks["release"]["certificateSha256"] == CERT
    assert (apks["debug"]["applicationId"], apks["debug"]["versionName"], apks["debug"]["debuggable"]) == ("app.lattice.debug", "1.0-debug", True)
    assert apks["androidTest"]["applicationId"] == "app.lattice.debug.test"
    assert apks["debug"]["certificateSha256"] == apks["androidTest"]["certificateSha256"]
    assert len(apks["release"]["baselineAssets"]) == 2 and all(apks["release"]["baselineAssets"].values())
    mapping = ROOT / "app/build/outputs/mapping/release/mapping.txt"
    mapping_id = re.search(r"# pg_map_id: (\S+)", mapping.read_text())[1]
    with zipfile.ZipFile(ROOT / apks["release"]["path"]) as z:
        matches = [n for n in z.namelist() if n.endswith(".dex") and mapping_id.encode() in z.read(n)]
    assert matches
    result = {"atUtc": datetime.now(timezone.utc).isoformat(), "apks": apks,
        "mapping": {"sha256": sha(mapping.read_bytes()), "mappingId": mapping_id, "matchingDex": matches}}
    (folder / "package-verification.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


def archive():
    manifest = json.loads((OUT / f"{PREFIX}-manifest.json").read_text())
    sums = dict(line.split("  ", 1)[::-1] for line in (OUT / f"{PREFIX}-SHA256SUMS.txt").read_text().splitlines())
    expected = {f"{PREFIX}-{suffix}" for suffix in ("release.apk", "debug.apk", "android-test.apk", "release-mapping.txt", "release-notes.md", "validation.json", "source.zip", "evidence.zip")}
    assert set(sums) == {a["file"] for a in manifest["artifacts"]} == expected
    files = set(ROOT_FILES)
    for folder in FOLDERS:
        files.update(str(p.relative_to(ROOT)) for p in (ROOT / folder).rglob("*") if p.is_file() and admitted(p))
    memberships = {}
    for artifact in manifest["artifacts"]:
        p = OUT / artifact["file"]
        assert sha(p.read_bytes()) == artifact["sha256"] == sums[p.name]
        assert p.stat().st_size == artifact["bytes"]
        if p.suffix not in (".zip", ".apk"):
            assert not re.search(rb"-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----", p.read_bytes())
            continue
        with zipfile.ZipFile(p) as z:
            assert z.testzip() is None and len(set(z.namelist())) == len(z.namelist())
            kind = "source" if p.name.endswith("-source.zip") else "evidence" if p.name.endswith("-evidence.zip") else "apk"
            for info in z.infolist():
                data = z.read(info)
                assert not re.search(rb"-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----", data)
                if kind == "apk":
                    continue
                relative = Path(info.filename).relative_to(PREFIX)
                assert not relative.is_absolute() and ".." not in relative.parts and admitted(ROOT / relative)
                assert (info.external_attr >> 16) & 0o170000 != 0o120000
                assert sha(data) == sha((ROOT / relative).read_bytes()), str(relative)
            if kind != "apk":
                names = {f"{PREFIX}/{name}" for name in files if kind == "source" or Path(name).is_relative_to(SCOPE)}
                assert set(z.namelist()) == names
                memberships[kind] = names
                if kind == "source":
                    assert z.getinfo(f"{PREFIX}/gradlew").external_attr >> 16 & 0o777 == 0o755
    assert memberships["evidence"] <= memberships["source"]
    assert manifest["sourceFileCount"] == len(memberships["source"])
    assert manifest["evidenceFileCount"] == len(memberships["evidence"])
    validation = json.loads((ROOT / SCOPE / "validation.json").read_text())
    assert validation["result"] == "passed-with-stated-limitations" and validation["versionCode"] == 10
    assert (OUT / f"{PREFIX}-validation.json").read_bytes() == (ROOT / SCOPE / "validation.json").read_bytes()
    assert (OUT / f"{PREFIX}-release-notes.md").read_bytes() == (ROOT / SCOPE / "RELEASE_NOTES.md").read_bytes()
    inspection = json.loads((ROOT / SCOPE / "packaging/package-verification.json").read_text())
    for variant, suffix in (("release", "release"), ("debug", "debug"), ("androidTest", "android-test")):
        actual = inspect_apk(OUT / f"{PREFIX}-{suffix}.apk")
        recorded = inspection["apks"][variant]
        assert all(actual[key] == value for key, value in recorded.items() if key != "path")
    assert inspection["apks"]["release"]["certificateSha256"] == CERT
    assert sha((OUT / f"{PREFIX}-release-mapping.txt").read_bytes()) == inspection["mapping"]["sha256"]
    for name, summary in validation["deviceTests"].items():
        assert summary["passed"] and summary["failedTests"] == summary["skippedTests"] == 0
        for path, digest in summary["apkSha256"].items():
            assert sha((ROOT / path).read_bytes()) == digest, (name, path)
    assert validation["deviceTests"]["synthetic"]["tests"] == 72
    for variant in ("debug", "release"):
        recorded = validation["unitTests"][variant]
        roots = [ET.parse(p).getroot() for p in (ROOT / f"app/build/test-results/test{variant.title()}UnitTest").glob("TEST-*.xml")]
        assert recorded["suites"] == len(roots)
        for key in ("tests", "failures", "errors", "skipped"):
            assert recorded[key] == sum(int(root.get(key, 0)) for root in roots)
        assert recorded["tests"] == 251 and recorded["failures"] == recorded["errors"] == 0
        assert validation["lint"][variant]["fatalOrError"] == 0
    inputs = json.loads((ROOT / SCOPE / "packaging/build-inputs.json").read_text())
    for entry in inputs["files"]:
        assert sha((ROOT / entry["path"]).read_bytes()) == entry["sha256"]
    aggregate = sha(json.dumps(inputs["files"], sort_keys=True, separators=(",", ":")).encode())
    assert aggregate == inputs["aggregateSha256"] == validation["buildInputsSha256"]
    baseline = json.loads((ROOT / SCOPE / "preservation-before.json").read_text())
    assert len(baseline["historical"]) == 108
    assert all(sha((ROOT / name).read_bytes()) == digest for name, digest in baseline["historical"].items())
    installed = validation["installedRelease"]
    assert installed["passed"] and installed["sha256"] == inspection["apks"]["release"]["sha256"]
    assert installed["uid"] == 10221 and installed["firstInstallTime"] == "2026-11-28 03:11:36"
    result = {"atUtc": datetime.now(timezone.utc).isoformat(), "result": "passed", "sourceEntries": len(memberships["source"]),
        "evidenceEntries": len(memberships["evidence"]), "screenshots": sum(n.endswith(".png") for n in memberships["evidence"]),
        "archiveCrcExactContentAndMembership": True, "artifactChecksumsAndApkIdentityRechecked": True,
        "r8MappingMatchesVerifiedBuild": True, "testedApkHashesMatch": True, "buildInputsUnchanged": True,
        "historicalDeliveryFilesUnchanged": 108, "privateKeyBlockMatches": 0,
        "productionCredentialScanPerformed": False, "optimizedReleaseAcceptance": "In-place install and launch smoke only"}
    runtime = ROOT / ".test-runtime"
    runtime.mkdir(exist_ok=True)
    (runtime / "message-polish-archive-verification.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preflight", "archive"))
    mode = parser.parse_args().mode
    preflight() if mode == "preflight" else archive()
