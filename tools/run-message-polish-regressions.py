#!/usr/bin/env python3
"""Run explicit loopback sync/policy/camera checks, never a production profile.

Requires tools/fixture_server.py on 127.0.0.1:4103. Updates neither APK nor
production data. Camera permission changes apply only to app.lattice.debug.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
GROUPS = {
    "sync-policy": ["Phase5SyncTest", *["LatticeUiTest#" + name for name in (
        "chatAndWorkPoliciesAreVerifiedAndCommandsCannotBypassChat",
        "chatApprovalCanBeRememberedFromAnotherScreen",
        "toolCatalogsStayHiddenInLiveOutputAndReloadedHistoryInBothModes",
        "deletionFromAnotherClientReconcilesWithoutGoingOffline")]],
    "camera": ["Phase4CameraTest"],
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("group", choices=GROUPS)
    parser.add_argument("attempt")
    args = parser.parse_args()
    assert re.fullmatch(r"[a-z0-9-]+", args.attempt)
    with urlopen("http://127.0.0.1:4103/test/metrics", timeout=5) as response:
        assert isinstance(json.load(response), dict)
    scope = ROOT / "app/build/reports/validation/release-1.0-message-polish/tests" / args.attempt
    scope.mkdir(parents=True, exist_ok=False)
    adb = [str(Path.home() / "Library/Android/sdk/platform-tools/adb"), "-s", "emulator-5554"]
    hashes = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in (
        ROOT / "app/build/outputs/apk/debug/app-debug.apk",
        ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")}
    if args.group == "camera":
        commands = [["shell", "pm", "revoke", "app.lattice.debug", "android.permission.CAMERA"],
                    ["shell", "pm", "clear-permission-flags", "app.lattice.debug", "android.permission.CAMERA", "user-set", "user-fixed"]]
        receipts = []
        for command in commands:
            p = subprocess.run(adb + command, capture_output=True, text=True, timeout=30)
            receipts.append({"command": command, "exitCode": p.returncode, "stdout": p.stdout, "stderr": p.stderr})
            assert p.returncode == 0
        (scope / "debug-camera-permission-preparation.json").write_text(json.dumps(receipts, indent=2) + "\n")
    with (scope / "instrumentation.txt").open("w") as output:
        result = subprocess.run(adb + ["shell", "am", "instrument", "-w", "-r", "-e", "class",
            ",".join("app.lattice." + name for name in GROUPS[args.group]),
            "app.lattice.debug.test/androidx.test.runner.AndroidJUnitRunner"], stdout=output,
            stderr=subprocess.STDOUT, text=True, timeout=1200)
    text = (scope / "instrumentation.txt").read_text()
    statuses = [int(s) for s in re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", text)]
    summary = {"atUtc": datetime.now(timezone.utc).isoformat(), "classes": GROUPS[args.group],
        "passed": result.returncode == 0 and re.search(r"OK \(\d+ tests?\)", text) is not None and "FAILURES!!!" not in text,
        "tests": sum(statuses.count(code) for code in (0, -1, -2, -3, -4)),
        "passedTests": statuses.count(0), "failedTests": statuses.count(-1) + statuses.count(-2),
        "skippedTests": statuses.count(-3) + statuses.count(-4), "exitCode": result.returncode,
        "apkSha256": hashes, "backend": "Synthetic loopback fixture at 10.0.2.2:4103 only",
        "productionPackageInstalledOrLaunched": False, "uninstallOrDataClear": False}
    (scope / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    print(json.dumps(summary, indent=2))
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
