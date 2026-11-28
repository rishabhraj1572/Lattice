#!/usr/bin/env python3
"""Install the staged v1.1 release once, in place, retaining package/data identity."""
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SCOPE = ROOT / "docs/verification/release-1.1"
APK = ROOT / "delivery/1.1/lattice-1.1-release.apk"
ADB = [str(Path.home() / "Library/Android/sdk/platform-tools/adb"), "-s", "emulator-5554"]
BEFORE_SHA = "dc6f79a288ebf6ba8ecfdbcf77428ecfce966554cdb8a6e444d2963d6e00c58e"
CERT = "d31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91"


def adb(*args):
    p = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=180)
    assert p.returncode == 0, p.stderr
    return p.stdout


def installed():
    package = adb("shell", "dumpsys", "package", "app.lattice")
    fields = {key: re.search(r"^\s*" + key + r"=(.*)$", package, re.M)[1] for key in ("versionCode", "versionName", "firstInstallTime", "lastUpdateTime")}
    fields["uid"] = int(re.search(r"package:app\.lattice uid:(\d+)", adb("shell", "pm", "list", "packages", "-U", "app.lattice"))[1])
    paths = adb("shell", "pm", "path", "app.lattice").splitlines()
    assert len(paths) == 1 and paths[0].startswith("package:")
    fields["apkPath"] = paths[0].removeprefix("package:")
    fields["sha256"] = adb("shell", "sha256sum", fields["apkPath"]).split()[0]
    return fields


def main():
    baseline = json.loads((SCOPE / "preservation-before.json").read_text())
    check = json.loads((SCOPE / "packaging/package-verification.json").read_text())["apks"]["release"]
    assert hashlib.sha256(APK.read_bytes()).hexdigest() == check["sha256"]
    assert check["certificateSha256"] == CERT and check["signatureVerified"] and check["alignment16KiBVerified"]
    before = installed()
    for key, value in baseline["installedBefore"].items():
        assert before[key] == value, (key, before[key], value)
    assert before["sha256"] == BEFORE_SHA
    assert int(before["versionCode"].split()[0]) < 11
    folder = SCOPE / "installation"
    folder.mkdir(exist_ok=False)
    (folder / "before.json").write_text(json.dumps(before, indent=2) + "\n")
    result = adb("install", "-r", str(APK))
    (folder / "adb-install.txt").write_text(result)
    assert "Success" in result
    after = installed()
    assert after["sha256"] == check["sha256"]
    assert after["uid"] == before["uid"] and after["firstInstallTime"] == before["firstInstallTime"]
    assert after["versionName"] == "1.1" and int(after["versionCode"].split()[0]) == 11
    # Launch from the normal launcher, without a production profile mutation.
    launch = adb("shell", "am", "start", "-W", "-n", "app.lattice/.MainActivity")
    (folder / "launch.txt").write_text(launch)
    assert "Status: ok" in launch and "Error" not in launch
    foreground = adb("shell", "dumpsys", "activity", "activities")
    focus = [line.strip() for line in foreground.splitlines() if "ResumedActivity" in line or "topResumedActivity" in line]
    assert any("app.lattice/.MainActivity" in line for line in focus)
    screenshot = subprocess.run(ADB + ["exec-out", "screencap", "-p"], capture_output=True, timeout=30)
    assert screenshot.returncode == 0 and screenshot.stdout.startswith(b"\x89PNG")
    (folder / "release-launch.png").write_bytes(screenshot.stdout)
    receipt = {"atUtc": datetime.now(timezone.utc).isoformat(), "passed": True, **after,
        "certificateSha256": CERT, "apkHashMatchesStagedVerifiedSignature": True,
        "before": before, "foreground": focus, "installCommand": "adb -s emulator-5554 install -r delivery/1.1/lattice-1.1-release.apk",
        "uninstallOrDataClear": False, "privateAppDataRead": False,
        "acceptance": "Optimized-release in-place install, launcher and identity smoke only; no real-backend inference"}
    (folder / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")
    print(json.dumps(receipt, indent=2))


if __name__ == "__main__":
    main()
