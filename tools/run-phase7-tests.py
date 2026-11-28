#!/usr/bin/env python3
"""Focused synthetic debug suites without uninstalling or clearing any app.

Installs debug/test APK updates in place and invokes the runner directly. Does
not launch MainActivity, read profiles, call a real backend, or touch Phase 5 delivery.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", help="Fresh phase7- evidence directory name")
    parser.add_argument("--classes", default="app.lattice.Phase7UiTest,app.lattice.Phase7FilesTest,app.lattice.Phase7LoadingTest,app.lattice.Phase7WarningsTest,app.lattice.Phase5GalleryTest")
    args = parser.parse_args()
    if not re.fullmatch(r"phase7-[a-z0-9-]+", args.name):
        parser.error("Use a fresh phase7- prefix with lowercase letters, digits and hyphens")
    if any(not re.fullmatch(r"app\.lattice\.(Phase7(?:Ui|Files|Loading|Warnings)Test|Phase5GalleryTest)(?:#[A-Za-z0-9_]+)?", value) for value in args.classes.split(",")):
        parser.error("Only synthetic Phase 7/Phase 5 gallery suites are allowed")
    root = Path(__file__).resolve().parents[1]
    evidence = root / ".test-runtime" / args.name
    evidence.mkdir(exist_ok=False)
    adb = ["adb", "-s", "emulator-5554"]

    def delivery_hashes():
        folder = root / "delivery"
        return {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(folder.rglob("*")) if p.is_file()}

    before = delivery_hashes()
    apk_hashes = {}
    for relative in ["app/build/outputs/apk/debug/app-debug.apk", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]:
        path = root / relative
        apk_hashes[relative] = hashlib.sha256(path.read_bytes()).hexdigest()
        result = subprocess.run(adb + ["install", "-r", "-t", str(path)], capture_output=True, text=True, timeout=120)
        (evidence / (path.name + ".install.log")).write_text(result.stdout + result.stderr)
        result.check_returncode()
    with (evidence / "instrumentation.log").open("w") as output:
        result = subprocess.run(adb + ["shell", "am", "instrument", "-w", "-r", "-e", "class", args.classes,
                                       "app.lattice.debug.test/androidx.test.runner.AndroidJUnitRunner"],
                                stdout=output,stderr=subprocess.STDOUT,text=True,timeout=600)
    log = (evidence / "instrumentation.log").read_text()
    # am instrument can exit zero even when JUnit reports a failure.
    passed = result.returncode == 0 and re.search(r"OK \(\d+ tests?\)", log) is not None and "FAILURES!!!" not in log
    total = re.search(r"OK \((\d+) tests?\)", log) or re.search(r"Tests run: (\d+)", log)
    failures = re.search(r"Tests run: \d+,\s+Failures: (\d+)", log)
    report = {"classes": args.classes.split(","), "passed": passed,
              "tests": int(total.group(1)) if total else None,
              "failures": int(failures.group(1)) if failures else 0 if passed else None,
              "skipped": len(re.findall(r"INSTRUMENTATION_STATUS_CODE: -[34](?:\s|$)", log)),
              "apkSha256": apk_hashes, "phase5DeliveryUnchanged": all(delivery_hashes().get(p) == sha for p,sha in before.items() if p.startswith("delivery/phase5/")),
              "allHistoricalDeliveriesUnchanged": before == delivery_hashes(), "historicalDeliveryFileCount": len(before),
              "productionPackageInstalledOrLaunched": False, "uninstallOrDataClear": False,
              "backend": "synthetic loopback MockWebServer only"}
    (evidence / "summary.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps(report, indent=2))
    return 0 if passed and report["allHistoricalDeliveriesUnchanged"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
