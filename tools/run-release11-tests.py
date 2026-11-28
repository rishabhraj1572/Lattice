#!/usr/bin/env python3
"""Scoped v1.1 synthetic acceptance. Never uninstall, clear data, or target production."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
from urllib.request import urlopen
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SCOPE = ROOT / "docs/verification/release-1.1/tests"
ADB = [str(Path.home() / "Library/Android/sdk/platform-tools/adb"), "-s", "emulator-5554"]
GROUPS = {
    "features": ["ChatThinkingUiTest", "MessagePolishReadTest", "Release11UiTest"],
    "synthetic-regressions": ["MessagePolishUiTest", "Phase7UiTest", "Phase7FilesTest", "Phase7LoadingTest", "Phase7WarningsTest", "Phase5GalleryTest"],
    "shell": ["Release11ShellTest", "MainActivityEntryTest"],
    "notifications": ["TaskNotificationsTest"],
    "sync-policy": ["Phase5SyncTest", *["LatticeUiTest#" + name for name in (
        "chatAndWorkPoliciesAreVerifiedAndCommandsCannotBypassChat",
        "chatApprovalCanBeRememberedFromAnotherScreen",
        "toolCatalogsStayHiddenInLiveOutputAndReloadedHistoryInBothModes",
        "deletionFromAnotherClientReconcilesWithoutGoingOffline")]],
    "camera": ["Phase4CameraTest"],
    "process-prepare": ["ProcessRecoveryTest#prepareHeldTask"],
    "process-verify": ["ProcessRecoveryTest#verifyAfterForceStop"],
    "image-prepare": ["Phase5ImageRecoveryTest#prepareImagesAndDraft"],
    "image-verify": ["Phase5ImageRecoveryTest#verifyImagesAfterForceStop"],
}
NOTIFICATION_GRANTED_METHODS = (
    "optOutNeverStartsMonitoringForRunningTask",
    "profileSwitchStopsOldMonitorWithoutCancellingTask",
    "reconnectUsesUnknownOutcomeInsteadOfInventingSuccess",
    "stopMonitoringActionLeavesServerWorkUntouched",
    "approvalAndFailureAlertsAreGenericAndNeverApproveOrInterrupt",
    "backgroundCompletionIsGenericHistoryFreeAndOpensItsConversation",
    "recreationKeepsOptInAndSecondRunCanBeWatched",
)


def run(*args, **kwargs):
    return subprocess.run(ADB + list(args), capture_output=True, timeout=120, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("group", choices=GROUPS)
    parser.add_argument("attempt")
    parser.add_argument("--install-debug", action="store_true")
    args = parser.parse_args()
    assert re.fullmatch(r"[a-z0-9-]+", args.attempt)
    scope = SCOPE / args.attempt
    scope.mkdir(parents=True, exist_ok=False)
    if args.group not in ("features", "synthetic-regressions"):
        with urlopen("http://127.0.0.1:4103/test/metrics", timeout=5) as r:
            assert isinstance(json.load(r), dict)
    hashes = {}
    for relative in ("debug/app-debug.apk", "androidTest/debug/app-debug-androidTest.apk"):
        apk = ROOT / "app/build/outputs/apk" / relative
        hashes[str(apk.relative_to(ROOT))] = hashlib.sha256(apk.read_bytes()).hexdigest()
        if args.install_debug:
            p = run("install", "-r", "-t", str(apk), text=True)
            (scope / f"{apk.name}.install.txt").write_text(p.stdout + p.stderr)
            assert p.returncode == 0 and "Success" in p.stdout
    if args.group.endswith("-verify"):
        p = run("shell", "am", "force-stop", "app.lattice.debug", text=True)
        assert p.returncode == 0
        (scope / "debug-force-stop.txt").write_text("am force-stop app.lattice.debug\n" + p.stdout + p.stderr)
    if args.group == "camera":
        for index, command in enumerate((
            ("shell", "pm", "revoke", "app.lattice.debug", "android.permission.CAMERA"),
            ("shell", "pm", "clear-permission-flags", "app.lattice.debug", "android.permission.CAMERA", "user-set", "user-fixed"))):
            p = run(*command, text=True)
            (scope / f"camera-permission-{index}.txt").write_text(p.stdout + p.stderr)
            assert p.returncode == 0
    started = int(run("shell", "date", "+%s", text=True).stdout.strip())
    classes = GROUPS[args.group]
    runs = []

    def instrument(selected, path):
        command = ADB + ["shell", "am", "instrument", "-w", "-r", "-e", "class", ",".join("app.lattice." + c for c in selected)]
        if args.group.startswith("image-"):
            command += ["-e", "phase5Recovery", "true"]
        command += ["app.lattice.debug.test/androidx.test.runner.AndroidJUnitRunner"]
        with path.open("w") as f:
            result = subprocess.run(command, stdout=f, stderr=subprocess.STDOUT, timeout=1500)
        output = path.read_text()
        runs.append({"classes": selected, "log": path.name, "exitCode": result.returncode,
            "passed": result.returncode == 0 and re.search(r"OK \(\d+ tests?\)", output) is not None and "FAILURES!!!" not in output})

    def permission_line():
        result = run("shell", "dumpsys", "package", "app.lattice.debug", text=True)
        assert result.returncode == 0
        match = re.search(r"^\s*android\.permission\.POST_NOTIFICATIONS: granted=(true|false),.*$", result.stdout, re.M)
        assert match, "Missing debug notification permission state"
        return match[0].strip(), match[1] == "true"

    def timeout_setting(*operation):
        result = run("shell", "device_config", *operation, "activity_manager", "data_sync_fgs_timeout_duration", text=True)
        assert result.returncode == 0, result.stderr
        return result.stdout.strip()

    def set_timeout(value):
        if value == "null":
            timeout_setting("delete")
        else:
            result = run("shell", "device_config", "put", "activity_manager", "data_sync_fgs_timeout_duration", value, text=True)
            assert result.returncode == 0, result.stderr
        assert timeout_setting("get") == value
    keyboard = []
    if args.group == "shell":
        # The emulator exposes virtual styluses; Gboard otherwise shows only a
        # handwriting toolbar. Require a docked IME for inset acceptance.
        for key, during in (("show_ime_with_hard_keyboard", "1"), ("stylus_handwriting_enabled", "0")):
            before = run("shell", "settings", "get", "secure", key, text=True)
            assert before.returncode == 0
            keyboard.append({"key": key, "before": before.stdout.strip(), "during": during})
    try:
        for setting in keyboard:
            changed = run("shell", "settings", "put", "secure", setting["key"], setting["during"], text=True)
            assert changed.returncode == 0
        if args.group == "shell":
            # Gboard caches the prior virtual-stylus editor configuration. The
            # two settings alone do not replace its already-bound input session.
            ime = run("shell", "settings", "get", "secure", "default_input_method", text=True)
            assert ime.returncode == 0 and ime.stdout.strip().split("/")[0] == "com.google.android.inputmethod.latin"
            preparation = ["Default IME unchanged: " + ime.stdout.strip()]
            for command in (("shell", "am", "force-stop", "com.google.android.inputmethod.latin"),
                    ("shell", "am", "force-stop", "app.lattice.debug"),
                    ("shell", "am", "start", "-W", "-n", "app.lattice.debug/app.lattice.MainActivity")):
                result = run(*command, text=True)
                preparation.append(" ".join(command) + "\n" + result.stdout + result.stderr)
                assert result.returncode == 0
            hierarchy_path = "/sdcard/Android/data/app.lattice.debug/files/release11-keyboard-prime.xml"
            dumped = run("shell", "uiautomator", "dump", hierarchy_path, text=True)
            assert dumped.returncode == 0
            hierarchy = run("exec-out", "cat", hierarchy_path)
            assert hierarchy.returncode == 0
            editors = [node for node in ET.fromstring(hierarchy.stdout).iter("node") if node.get("class") == "android.widget.EditText" and node.get("package") == "app.lattice.debug"]
            assert len(editors) == 1, "Expected one debug composer for touch/IME preparation"
            bounds = [int(n) for n in re.findall(r"\d+", editors[0].get("bounds", ""))]
            assert len(bounds) == 4
            touch = run("shell", "input", "touchscreen", "tap", str((bounds[0] + bounds[2]) // 2), str((bounds[1] + bounds[3]) // 2), text=True)
            assert touch.returncode == 0
            preparation.append("Touch-focused debug composer bounds: " + str(bounds))
            time.sleep(1)
            state = run("shell", "dumpsys", "input_method", text=True)
            assert state.returncode == 0
            (scope / "keyboard-prime-input-method.txt").write_text(state.stdout)
            screenshot = run("exec-out", "screencap", "-p")
            assert screenshot.returncode == 0 and screenshot.stdout.startswith(b"\x89PNG")
            (scope / "keyboard-prime.png").write_bytes(screenshot.stdout)
            (scope / "keyboard-preparation.txt").write_text("\n".join(preparation) + "\n")
        if args.group == "notifications":
            # These existing tests intentionally require mutually exclusive OS
            # states. Keep each phase separate without rebuilding either APK.
            before_line, before_granted = permission_line()
            before_timeout = timeout_setting("get")
            settings = {"package": "app.lattice.debug", "permissionBefore": before_line,
                "timeoutBefore": before_timeout, "phases": []}
            try:
                for phase, granted, timeout, methods in (
                    ("granted", True, "null", NOTIFICATION_GRANTED_METHODS),
                    ("denied", False, "null", ("permissionDenialKeepsOptInOffAndPreventsService",)),
                    ("timeout", True, "2000", ("androidTimeoutStopsOnlyTheLocalMonitor",)),
                ):
                    changed = run("shell", "pm", "grant" if granted else "revoke", "app.lattice.debug", "android.permission.POST_NOTIFICATIONS", text=True)
                    assert changed.returncode == 0, changed.stderr
                    line, actual_granted = permission_line()
                    assert actual_granted == granted
                    set_timeout(timeout)
                    settings["phases"].append({"name": phase, "permission": line, "timeout": timeout})
                    instrument(["TaskNotificationsTest#" + name for name in methods], scope / f"instrumentation-{phase}.txt")
                    if not runs[-1]["passed"]:
                        break
            finally:
                restored = run("shell", "pm", "grant" if before_granted else "revoke", "app.lattice.debug", "android.permission.POST_NOTIFICATIONS", text=True)
                set_timeout(before_timeout)
                after_line, after_granted = permission_line()
                settings.update({"permissionAfter": after_line, "timeoutAfter": timeout_setting("get"),
                    "restored": restored.returncode == 0 and after_granted == before_granted and after_line == before_line and timeout_setting("get") == before_timeout})
                (scope / "notification-settings.json").write_text(json.dumps(settings, indent=2) + "\n")
                (scope / "instrumentation.txt").write_text("\n".join((scope / entry["log"]).read_text() for entry in runs))
                assert settings["restored"], "Notification test OS settings were not restored"
        else:
            instrument(classes, scope / "instrumentation.txt")
    finally:
        for setting in reversed(keyboard):
            operation = ("delete", "secure", setting["key"]) if setting["before"] == "null" else ("put", "secure", setting["key"], setting["before"])
            restored = run("shell", "settings", *operation, text=True)
            after = run("shell", "settings", "get", "secure", setting["key"], text=True)
            setting.update({"after": after.stdout.strip(), "restored": restored.returncode == after.returncode == 0 and after.stdout.strip() == setting["before"]})
        if keyboard:
            (scope / "keyboard-settings.json").write_text(json.dumps(keyboard, indent=2) + "\n")
            assert all(setting["restored"] for setting in keyboard), "Emulator keyboard settings were not restored"
    text = (scope / "instrumentation.txt").read_text()
    statuses = [int(s) for s in re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", text)]
    evidence = []
    folders = {"features": ["chat-thinking", "release-1.1"], "shell": ["release-1.1-shell"], "notifications": ["screenshots"], "camera": ["phase4-camera"],
        "process-prepare": ["phase4-process-recovery"], "process-verify": ["phase4-process-recovery"],
        "image-prepare": ["phase5-image-recovery"], "image-verify": ["phase5-image-recovery"]}.get(args.group, [])
    for folder in folders:
        target = scope / "screenshots" / folder
        target.parent.mkdir(parents=True, exist_ok=True)
        pull = run("pull", "-a", f"/sdcard/Android/data/app.lattice.debug/files/{folder}", str(target), text=True)
        (scope / f"{folder}-pull.txt").write_text(pull.stdout + pull.stderr)
        if pull.returncode == 0:
            for file in target.rglob("*"):
                if not file.is_file():
                    continue
                if int(file.stat().st_mtime) < started - 2:
                    file.unlink()  # Only stale copies in this new attempt, never the device/source.
                else:
                    evidence.append(str(file.relative_to(scope)))
    summary = {"atUtc": datetime.now(timezone.utc).isoformat(), "classes": classes,
        "passed": bool(runs) and all(entry["passed"] for entry in runs) and (args.group != "notifications" or len(runs) == 3),
        "tests": sum(statuses.count(c) for c in (0, -1, -2, -3, -4)),
        "passedTests": statuses.count(0), "failedTests": statuses.count(-1) + statuses.count(-2),
        "skippedTests": statuses.count(-3) + statuses.count(-4), "exitCode": next((entry["exitCode"] for entry in runs if entry["exitCode"]), 0), "instrumentationRuns": runs,
        "apkSha256": hashes, "evidence": sorted(evidence), "installedDebug": args.install_debug,
        "productionPackageInstalledOrDataRead": False, "uninstallOrDataClear": False,
        "backend": "Synthetic composables, isolated in-process GET-only mock, or 10.0.2.2:4103 loopback only"}
    (scope / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    print(json.dumps(summary, indent=2))
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
