#!/usr/bin/env python3
"""Run synthetic/loopback debug acceptance without uninstall or data clearing."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
ALLOWED = {"MessagePolishUiTest", "MessagePolishReadTest", "ChatThinkingUiTest",
           "Phase7UiTest", "Phase7FilesTest", "Phase7LoadingTest", "Phase7WarningsTest", "Phase5GalleryTest"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name")
    parser.add_argument("--classes", default="MessagePolishUiTest,MessagePolishReadTest,ChatThinkingUiTest,Phase7UiTest,Phase7FilesTest,Phase7LoadingTest,Phase7WarningsTest,Phase5GalleryTest")
    parser.add_argument("--no-install", action="store_true")
    args = parser.parse_args()
    assert re.fullmatch(r"[a-z0-9-]+", args.name)
    classes = args.classes.split(",")
    assert all(c.split("#")[0] in ALLOWED and re.fullmatch(r"[A-Za-z0-9_]+(?:#[A-Za-z0-9_]+)?", c) for c in classes)
    scope = ROOT / "app/build/reports/validation/release-1.0-message-polish/tests" / args.name
    scope.mkdir(parents=True, exist_ok=False)
    adb = [str(Path.home() / "Library/Android/sdk/platform-tools/adb"), "-s", "emulator-5554"]
    hashes = {}
    for variant in ["debug/app-debug.apk", "androidTest/debug/app-debug-androidTest.apk"]:
        apk = ROOT / "app/build/outputs/apk" / variant
        hashes[str(apk.relative_to(ROOT))] = hashlib.sha256(apk.read_bytes()).hexdigest()
        if not args.no_install:
            p = subprocess.run(adb + ["install", "-r", "-t", str(apk)], capture_output=True, text=True, timeout=120)
            (scope / f"{apk.name}.install.txt").write_text(p.stdout + p.stderr)
            assert p.returncode == 0 and "Success" in p.stdout
    with (scope / "instrumentation.txt").open("w") as out:
        result = subprocess.run(adb + ["shell", "am", "instrument", "-w", "-r", "-e", "class", ",".join("app.lattice." + c for c in classes),
                                       "app.lattice.debug.test/androidx.test.runner.AndroidJUnitRunner"], stdout=out, stderr=subprocess.STDOUT, text=True, timeout=900)
    text = (scope / "instrumentation.txt").read_text()
    passed = result.returncode == 0 and re.search(r"OK \(\d+ tests?\)", text) is not None and "FAILURES!!!" not in text
    statuses = [int(s) for s in re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", text)]
    summary = {"atUtc": datetime.now(timezone.utc).isoformat(), "classes": classes, "passed": passed,
               "tests": statuses.count(0) + statuses.count(-1) + statuses.count(-2) + statuses.count(-3) + statuses.count(-4),
               "passedTests": statuses.count(0), "failedTests": statuses.count(-1) + statuses.count(-2),
               "skippedTests": statuses.count(-3) + statuses.count(-4), "exitCode": result.returncode,
               "apkSha256": hashes, "apkReinstalled": not args.no_install,
               "uninstallOrDataClear": False, "backend": "Synthetic composables or isolated in-process loopback only"}
    (scope / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    print(json.dumps(summary, indent=2))
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
