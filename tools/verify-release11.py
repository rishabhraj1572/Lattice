#!/usr/bin/env python3
"""Independent v1.1 APK, acceptance, preservation and exact-archive verification."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SCOPE = Path("docs/verification/release-1.1")
OUT = ROOT / "delivery/1.1"
PREFIX = "lattice-1.1"
ROOT_FILES = {".gitignore", "README.md", "TASKS.md", "build.gradle.kts", "settings.gradle.kts",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle.kts", "app/proguard-rules.pro", "benchmark/build.gradle.kts"}
FOLDERS = ("app/src", "app/schemas", "benchmark/src", "gradle", "docs", "tools")
FORBIDDEN = {"__pycache__", ".DS_Store", "build", ".gradle", ".signing", ".test-runtime", ".research", ".tools", "delivery"}
SUFFIXES = {".apk", ".aab", ".jks", ".keystore", ".pyc", ".pem", ".key", ".p12", ".pfx", ".log", ".hprof", ".heapdump", ".db", ".sqlite"}
CERT = "d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91"
BUILD_TOOLS = Path.home() / "Library/Android/sdk/build-tools/36.0.0"
GROUPS = ("features", "synthetic-regressions", "shell", "notifications", "sync-policy", "camera", "process-prepare", "process-verify", "image-prepare", "image-verify")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def admitted(path):
    return (not path.is_symlink() and not any(p.is_symlink() for p in path.parents if p != ROOT.parent)
        and not set(path.relative_to(ROOT).parts) & FORBIDDEN and path.suffix.lower() not in SUFFIXES
        and not path.name.startswith(".env") and path.name not in {"local.properties", "signing.properties"})


def preservation():
    baseline = json.loads((ROOT / SCOPE / "preservation-before.json").read_text())
    assert baseline["historical"]
    for name, digest in baseline["historical"].items():
        assert sha((ROOT / name).read_bytes()) == digest, f"Historical file changed: {name}"
    assert baseline["historicalDeliveryCount"] == sum(name.startswith("delivery/") for name in baseline["historical"])
    return {"historicalFilesUnchanged": len(baseline["historical"]), "historicalDeliveryFilesUnchanged": baseline["historicalDeliveryCount"]}


def build_inputs():
    files = {ROOT / name for name in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties", "app/build.gradle.kts", "app/proguard-rules.pro", "benchmark/build.gradle.kts", "gradlew", "gradlew.bat")}
    for folder in ("app/src", "app/schemas", "benchmark/src", "gradle"):
        files.update(p for p in (ROOT / folder).rglob("*") if p.is_file() and admitted(p))
    entries = [{"path": str(p.relative_to(ROOT)), "sha256": sha(p.read_bytes())} for p in sorted(files)]
    return {"files": entries, "aggregateSha256": sha(json.dumps(entries, sort_keys=True, separators=(",", ":")).encode())}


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
    raw.mkdir(parents=True, exist_ok=False)
    apks = {variant: inspect_apk(ROOT / path, raw, variant) for variant, path in {
        "release": "app/build/outputs/apk/release/app-release.apk", "debug": "app/build/outputs/apk/debug/app-debug.apk",
        "androidTest": "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"}.items()}
    assert (apks["release"]["applicationId"], apks["release"]["versionCode"], apks["release"]["versionName"], apks["release"]["debuggable"]) == ("app.lattice", 11, "1.1", False)
    assert apks["release"]["certificateSha256"] == CERT
    assert (apks["debug"]["applicationId"], apks["debug"]["versionCode"], apks["debug"]["versionName"], apks["debug"]["debuggable"]) == ("app.lattice.debug", 11, "1.1-debug", True)
    assert apks["androidTest"]["applicationId"] == "app.lattice.debug.test"
    assert apks["debug"]["certificateSha256"] == apks["androidTest"]["certificateSha256"]
    assert len(apks["release"]["baselineAssets"]) == 2 and all(apks["release"]["baselineAssets"].values())
    mapping = ROOT / "app/build/outputs/mapping/release/mapping.txt"
    mapping_id = re.search(r"# pg_map_id: (\S+)", mapping.read_text())[1]
    with zipfile.ZipFile(ROOT / apks["release"]["path"]) as z:
        matches = [n for n in z.namelist() if n.endswith(".dex") and mapping_id.encode() in z.read(n)]
    assert matches
    inputs = build_inputs()
    # Confirm no build/test input is newer than its corresponding APK, then seal
    # the observed content hashes. This is not a reproducible-build assertion.
    for variant, areas in (("release", ("app/src/main/", "app/src/release/", "gradle/")), ("debug", ("app/src/main/", "app/src/debug/", "gradle/")), ("androidTest", ("app/src/androidTest/",))):
        output = ROOT / apks[variant]["path"]
        for entry in inputs["files"]:
            name = entry["path"]
            if variant == "debug" and name == "app/src/main/baseline-prof.txt":
                continue
            if name.startswith(areas) or name in ROOT_FILES and name.endswith((".kts", ".properties", ".pro")):
                assert (ROOT / name).stat().st_mtime_ns <= output.stat().st_mtime_ns, f"Newer build input: {name}"
    (folder / "build-inputs.json").write_text(json.dumps(inputs, indent=2) + "\n")
    result = {"atUtc": datetime.now(timezone.utc).isoformat(), "apks": apks,
        "mapping": {"sha256": sha(mapping.read_bytes()), "mappingId": mapping_id, "matchingDex": matches},
        "buildInputsSha256": inputs["aggregateSha256"], **preservation()}
    (folder / "package-verification.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


def collect_build_checks():
    folder = ROOT / SCOPE / "build-checks"
    folder.mkdir(exist_ok=False)
    units, lint = {}, {}
    for variant in ("debug", "release"):
        source = ROOT / f"app/build/test-results/test{variant.title()}UnitTest"
        target = folder / f"unit-{variant}"
        target.mkdir()
        xmls = sorted(source.glob("TEST-*.xml"))
        assert xmls
        for p in xmls:
            shutil.copy2(p, target / p.name)
        roots = [ET.parse(p).getroot() for p in xmls]
        summary = {"suites": len(roots), **{key: sum(int(root.get(key, 0)) for root in roots) for key in ("tests", "failures", "errors", "skipped")}}
        summary["passed"] = summary["tests"] - summary["skipped"] - summary["failures"] - summary["errors"]
        summary["skippedCases"] = [f'{root.get("name")}.{case.get("name")}' for root in roots for case in root.findall("testcase") if case.find("skipped") is not None]
        assert summary["failures"] == summary["errors"] == 0
        assert summary["tests"] >= 258 and summary["passed"] >= 245
        units[variant] = summary
        report = ROOT / f"app/build/reports/lint-results-{variant}.xml"
        shutil.copy2(report, folder / report.name)
        issues = ET.parse(report).getroot().findall("issue")
        lint[variant] = {"fatalOrError": sum(x.get("severity") in ("Fatal", "Error") for x in issues), "warnings": sum(x.get("severity") == "Warning" for x in issues)}
        assert lint[variant]["fatalOrError"] == 0
    return units, lint


def verify_instrumentation(folder, summary):
    # Notification acceptance has separate granted, denied and OS-timeout
    # invocations. Verify each real runner result; never invent an aggregate OK.
    runs = summary.get("instrumentationRuns", [{"log": "instrumentation.txt", "exitCode": summary["exitCode"]}])
    total = 0
    for entry in runs:
        assert entry["exitCode"] == 0
        text = (folder / entry["log"]).read_text()
        statuses = [int(s) for s in re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", text)]
        count = statuses.count(0)
        assert count > 0 and all(code not in statuses for code in (-1, -2, -3, -4))
        assert re.search(r"OK \(" + str(count) + r" tests?\)", text) and "FAILURES!!!" not in text
        total += count
    assert total == summary["tests"] == summary["passedTests"]


def report():
    check = json.loads((ROOT / SCOPE / "packaging/package-verification.json").read_text())
    inputs = json.loads((ROOT / SCOPE / "packaging/build-inputs.json").read_text())
    assert build_inputs() == inputs
    units, lint = collect_build_checks()
    attempts = {p.parent.name: json.loads(p.read_text()) for p in sorted((ROOT / SCOPE / "tests").glob("*/summary.json"))}
    accepted, evidence = {}, {}
    for group in GROUPS:
        candidates = [(name, entry) for name, entry in attempts.items() if name.startswith(group + "-attempt-") and entry["passed"] and all(sha((ROOT / p).read_bytes()) == digest for p, digest in entry["apkSha256"].items())]
        assert candidates, f"Missing passing current-APK group: {group}"
        name, entry = max(candidates, key=lambda pair: pair[1]["atUtc"])
        assert entry["failedTests"] == entry["skippedTests"] == 0 and entry["tests"] == entry["passedTests"] and entry["tests"] > 0
        verify_instrumentation(ROOT / SCOPE / "tests" / name, entry)
        accepted[group], evidence[group] = entry, name
    installed = json.loads((ROOT / SCOPE / "installation/receipt.json").read_text())
    assert installed["passed"] and installed["sha256"] == check["apks"]["release"]["sha256"]
    result = {"atUtc": datetime.now(timezone.utc).isoformat(), "result": "passed-with-stated-limitations",
        "versionName": "1.1", "versionCode": 11, "applicationId": "app.lattice", "deliveryScope": "delivery/1.1", "evidenceScope": str(SCOPE),
        "unitTests": units, "lint": lint, "deviceTests": accepted, "deviceTestEvidence": evidence,
        "finalDeviceChecks": sum(entry["tests"] for entry in accepted.values()), "retainedAttempts": attempts,
        "buildInputsSha256": inputs["aggregateSha256"], "packageVerification": check, "installedRelease": installed,
        **preservation(), "uninstallOrDataClear": False, "serverSideReadReceiptsAdded": False,
        "acceptanceLimits": ["Device acceptance uses synthetic debug composables, isolated GET-only mocks or loopback fixture only",
            "13 opt-in live-backend JVM cases skipped per variant; no real-backend inference acceptance",
            "38 lint warnings per variant retained; zero fatal/error findings",
            "Optimized-release acceptance is in-place install/launch/identity smoke only",
            "Earlier intermittent PPTX image-loading timeout retained; passing reruns establish neither root cause nor production fix",
            "Earlier camera fixture failures and unresponsive emulator retained; restart restored connectivity without an established root cause or production networking change",
            "No physical-camera optics, physical/OEM/TalkBack coverage, store publication or reproducible-build claim"]}
    (ROOT / SCOPE / "validation.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps({key: result[key] for key in ("result", "finalDeviceChecks", "historicalFilesUnchanged", "historicalDeliveryFilesUnchanged", "unitTests", "lint")}, indent=2))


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
    assert validation["result"] == "passed-with-stated-limitations" and validation["versionCode"] == 11
    assert (OUT / f"{PREFIX}-validation.json").read_bytes() == (ROOT / SCOPE / "validation.json").read_bytes()
    assert (OUT / f"{PREFIX}-release-notes.md").read_bytes() == (ROOT / "docs/RELEASE_1.1.md").read_bytes()
    inspection = json.loads((ROOT / SCOPE / "packaging/package-verification.json").read_text())
    for variant, suffix in (("release", "release"), ("debug", "debug"), ("androidTest", "android-test")):
        actual = inspect_apk(OUT / f"{PREFIX}-{suffix}.apk")
        recorded = inspection["apks"][variant]
        assert all(actual[key] == value for key, value in recorded.items() if key != "path")
    assert inspection["apks"]["release"]["certificateSha256"] == CERT
    assert sha((OUT / f"{PREFIX}-release-mapping.txt").read_bytes()) == inspection["mapping"]["sha256"]
    assert set(validation["deviceTests"]) == set(GROUPS)
    for name, summary in validation["deviceTests"].items():
        assert summary["passed"] and summary["failedTests"] == summary["skippedTests"] == 0
        for path, digest in summary["apkSha256"].items():
            assert sha((ROOT / path).read_bytes()) == digest, (name, path)
        verify_instrumentation(ROOT / SCOPE / "tests" / validation["deviceTestEvidence"][name], summary)
    for variant in ("debug", "release"):
        roots = [ET.parse(p).getroot() for p in (ROOT / SCOPE / f"build-checks/unit-{variant}").glob("TEST-*.xml")]
        recorded = validation["unitTests"][variant]
        assert recorded["suites"] == len(roots)
        assert all(recorded[key] == sum(int(root.get(key, 0)) for root in roots) for key in ("tests", "failures", "errors", "skipped"))
        assert recorded["tests"] >= 258 and recorded["failures"] == recorded["errors"] == 0
        assert validation["lint"][variant]["fatalOrError"] == 0
    inputs = json.loads((ROOT / SCOPE / "packaging/build-inputs.json").read_text())
    assert inputs == build_inputs() and inputs["aggregateSha256"] == validation["buildInputsSha256"]
    baseline = json.loads((ROOT / SCOPE / "preservation-before.json").read_text())["installedBefore"]
    installed = validation["installedRelease"]
    assert installed["passed"] and installed["sha256"] == inspection["apks"]["release"]["sha256"]
    assert installed["uid"] == baseline["uid"] and installed["firstInstallTime"] == baseline["firstInstallTime"]
    result = {"atUtc": datetime.now(timezone.utc).isoformat(), "result": "passed", "sourceEntries": len(memberships["source"]),
        "evidenceEntries": len(memberships["evidence"]), "screenshots": sum(n.endswith(".png") for n in memberships["evidence"]),
        "archiveCrcExactContentAndMembership": True, "artifactChecksumsAndApkIdentityRechecked": True,
        "r8MappingMatchesVerifiedBuild": True, "testedApkHashesMatch": True, "buildInputsUnchanged": True,
        **preservation(), "privateKeyBlockMatches": 0, "productionCredentialScanPerformed": False,
        "optimizedReleaseAcceptance": "In-place install and launch smoke only"}
    target = ROOT / ".test-runtime/release11-archive-verification.json"
    target.parent.mkdir(exist_ok=True)
    target.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preflight", "report", "archive"))
    globals()[parser.parse_args().mode]()
