#!/usr/bin/env python3
"""Run one isolated emulator suite and preserve XML/additional output, including failures.

Never installs the production release, clears data or touches the live backend.
Only --full-ime temporarily changes the two documented emulator IME settings.
"""
import argparse
import fcntl
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", help="New evidence prefix within .test-runtime")
    parser.add_argument("test_class", help="Fully qualified instrumentation class, optionally #method")
    parser.add_argument("--full-ime", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"phase3-[a-z0-9-]+", args.name):
        parser.error("Use a phase3- evidence prefix with lowercase letters, digits and hyphens")
    if not re.fullmatch(r"app\.lattice\.[A-Za-z0-9_]+(?:#[A-Za-z0-9_]+)?", args.test_class):
        parser.error("Only explicit app.lattice instrumentation classes/methods are accepted")
    root = Path(__file__).resolve().parents[1]
    stage = root / ".test-runtime"
    stage.mkdir(exist_ok=True)
    log_path = stage / f"{args.name}.log"
    if any(stage.glob(f"{args.name}.*")) or any(stage.glob(f"{args.name}-*")):
        parser.error("Evidence prefix already exists; choose a fresh name")
    adb = ["adb", "-s", "emulator-5554"]
    settings = [("secure", "show_ime_with_hard_keyboard"), ("secure", "stylus_handwriting_enabled")]

    def read_setting(key):
        return subprocess.check_output(adb + ["shell", "settings", "get", *key], text=True).strip()

    with (stage / "phase3-device.lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        subprocess.run(adb + ["get-state"], check=True)
        old = {key: read_setting(key) for key in settings} if args.full_ime else {}
        if old:
            (stage / f"{args.name}-settings.json").write_text(json.dumps({".".join(k): v for k, v in old.items()}, indent=2) + "\n")
        command = ["./gradlew", ":app:connectedDebugAndroidTest", f"-Pandroid.testInstrumentationRunnerArguments.class={args.test_class}", "--offline"]
        if args.full_ime:
            command.append("-Pandroid.testInstrumentationRunnerArguments.fullIme=true")
        started = time.time()
        try:
            if args.full_ime:
                for key, value in zip(settings, ["1", "0"]):
                    subprocess.run(adb + ["shell", "settings", "put", *key, value], check=True)
            with log_path.open("x") as log:
                result = subprocess.run(command, cwd=root, stdout=log, stderr=subprocess.STDOUT, timeout=480)
        finally:
            for key, value in old.items():
                subprocess.run(adb + ["shell", "settings", "delete" if value == "null" else "put", *key] + ([] if value == "null" else [value]), check=True)
            if old:
                restored = {key: read_setting(key) for key in old}
                if restored != old:
                    raise RuntimeError("IME settings were not restored exactly")
                print("Verified original IME settings restored.")
            for source, suffix in [("androidTest-results/connected/debug", "results"), ("connected_android_test_additional_output/debugAndroidTest/connected", "images")]:
                directory = root / "app/build/outputs" / source
                # Do not mislabel stale results if a build failed before instrumentation.
                if directory.exists() and any(p.stat().st_mtime >= started for p in directory.rglob("*") if p.is_file()):
                    shutil.copytree(directory, stage / f"{args.name}-{suffix}")
        xmls = list((stage / f"{args.name}-results").rglob("TEST-*.xml"))
        totals = {key: 0 for key in ["tests", "failures", "errors", "skipped"]}
        for xml in xmls:
            suite = ET.parse(xml).getroot()
            for key in totals:
                totals[key] += int(suite.get(key, "0"))
        print(json.dumps({"name": args.name, "exit": result.returncode, "suites": len(xmls), **totals}, sort_keys=True))
        return result.returncode if result.returncode else (0 if xmls else 2)


if __name__ == "__main__":
    sys.exit(main())
