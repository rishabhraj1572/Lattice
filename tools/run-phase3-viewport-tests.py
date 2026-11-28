#!/usr/bin/env python3
"""Run fresh isolated Phase 3 viewport evidence; never overwrite historical outputs.

Only the debug/test packages and port-4103 synthetic fixture are used. The shared
device lock covers installation, instrumentation, evidence capture and exact
restoration of viewport, rotation, font and IME settings, including on failure.
"""
import argparse
import fcntl
import hashlib
import json
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET


SETTINGS = [("system", "accelerometer_rotation"), ("system", "user_rotation"),
            ("system", "font_scale"), ("secure", "show_ime_with_hard_keyboard"),
            ("secure", "stylus_handwriting_enabled")]
CASES = {"compact": ("960x1920", "0", "1.0"),
         "landscape": ("reset", "1", "1.0"),
         "large-font": ("reset", "0", "1.5")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", help="Fresh phase3- evidence directory under .test-runtime")
    parser.add_argument("--viewport", choices=[*CASES, "all"], default="all")
    args = parser.parse_args()
    if not re.fullmatch(r"phase3-[a-z0-9-]+", args.name):
        parser.error("Use a fresh phase3- prefix with lowercase letters, digits and hyphens")
    root = Path(__file__).resolve().parents[1]
    stage = root / ".test-runtime"
    stage.mkdir(exist_ok=True)
    if any(stage.glob(f"{args.name}.*")) or any(stage.glob(f"{args.name}-*")) or (stage / args.name).exists():
        parser.error("Evidence prefix already exists; choose a fresh name")
    adb = ["adb", "-s", "emulator-5554"]

    def device(*command):
        return subprocess.check_output([*adb, *command], text=True, timeout=20).strip()

    def read_setting(key):
        return device("shell", "settings", "get", *key)

    def put_setting(key, value):
        device("shell", "settings", "delete" if value == "null" else "put", *key,
               *([] if value == "null" else [value]))

    def snapshot():
        return {"size": device("shell", "wm", "size"), "density": device("shell", "wm", "density"),
                "settings": {"/".join(k): read_setting(k) for k in SETTINGS},
                "defaultIme": read_setting(("secure", "default_input_method")),
                "defaultRecognizer": read_setting(("secure", "voice_recognition_service"))}

    def source_hashes():
        files = [p for p in (root / "app/src").rglob("*") if p.is_file() and p.suffix in (".kt", ".java", ".xml")]
        files += [root / p for p in ("app/build.gradle.kts", "build.gradle.kts", "settings.gradle.kts", "gradle.properties", "tools/run-phase3-viewport-tests.py")]
        return {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)}

    with (stage / "phase3-device.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        assert device("get-state") == "device", "Isolated emulator must be online"
        out = stage / args.name
        out.mkdir()
        prior = snapshot()
        override = re.search(r"Override size: (\d+x\d+)", prior["size"])
        manifest = {"prior": prior, "sourceSha256": source_hashes(), "runs": [], "restorationErrors": []}
        (out / "manifest.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
        code = 0
        try:
            for label in CASES if args.viewport == "all" else [args.viewport]:
                with urllib.request.urlopen("http://127.0.0.1:4103/test/metrics", timeout=5) as response:
                    assert json.load(response)["active"] == 0, "Synthetic fixture must be idle"
                size, rotation, scale = CASES[label]
                device("shell", "am", "force-stop", "app.lattice.debug")
                device("shell", "wm", "size", size)
                for key, value in zip(SETTINGS, ["0", rotation, scale, "1", "0"]):
                    put_setting(key, value)
                run_dir = out / label
                run_dir.mkdir()
                command = ["./gradlew", ":app:connectedDebugAndroidTest", "--offline",
                           "-Pandroid.testInstrumentationRunnerArguments.class=app.lattice.ViewportAcceptanceTest",
                           f"-Pandroid.testInstrumentationRunnerArguments.viewport={label}",
                           "-Pandroid.testInstrumentationRunnerArguments.fullIme=true"]
                run = {"label": label, "command": command, "configured": snapshot(), "startedAtEpoch": time.time()}
                manifest["runs"].append(run)
                try:
                    with (run_dir / "instrumentation.log").open("x") as log:
                        result = subprocess.run(command, cwd=root, stdout=log, stderr=subprocess.STDOUT, timeout=480)
                    run["exit"] = result.returncode
                finally:
                    for source, suffix in [("androidTest-results/connected/debug", "results"),
                                           ("connected_android_test_additional_output/debugAndroidTest/connected", "images")]:
                        directory = root / "app/build/outputs" / source
                        if directory.exists() and any(p.stat().st_mtime >= run["startedAtEpoch"] for p in directory.rglob("*") if p.is_file()):
                            shutil.copytree(directory, run_dir / suffix)
                xmls = list((run_dir / "results").rglob("TEST-*.xml"))
                totals = {k: 0 for k in ("tests", "failures", "errors", "skipped")}
                for xml in xmls:
                    suite = ET.parse(xml).getroot()
                    for k in totals:
                        totals[k] += int(suite.get(k, "0"))
                run["totals"] = totals
                run["captures"] = {str(p.relative_to(run_dir)): hashlib.sha256(p.read_bytes()).hexdigest()
                                   for p in sorted((run_dir / "images").rglob("*.png"))}
                run["sourceUnchanged"] = source_hashes() == manifest["sourceSha256"]
                run["dimensions"] = {}
                for image in run["captures"]:
                    data = (run_dir / image).read_bytes()
                    assert data[:8] == b"\x89PNG\r\n\x1a\n", f"Not a PNG: {image}"
                    width, height = struct.unpack(">II", data[16:24])
                    run["dimensions"][image] = {"width": width, "height": height}
                    assert (width > height) if label == "landscape" else (height > width), image
                run["passed"] = (run["exit"] == 0 and totals == {"tests": 1, "failures": 0, "errors": 0, "skipped": 0}
                                 and len(run["captures"]) == 11 and run["sourceUnchanged"])
                print(json.dumps({"viewport": label, "passed": run["passed"], "captures": len(run["captures"]), **totals}), flush=True)
                assert run["sourceUnchanged"], "Source changed during this run; evidence cannot claim one source state"
                if not run["passed"]:
                    code = 1
                    break
        except Exception as error:
            manifest["error"] = f"{type(error).__name__}: {error}"
            code = 1
        finally:
            restoration = [("stop debug app", lambda: device("shell", "am", "force-stop", "app.lattice.debug")),
                           ("viewport", lambda: device("shell", "wm", "size", override.group(1) if override else "reset"))]
            restoration += [("/".join(k), lambda k=k: put_setting(k, prior["settings"]["/".join(k)])) for k in SETTINGS]
            for label, restore in restoration:
                try:
                    restore()
                except Exception as error:
                    manifest["restorationErrors"].append(f"{label}: {error}")
            try:
                manifest["restored"] = snapshot()
                manifest["exactRestoration"] = manifest["restored"] == prior
            except Exception as error:
                manifest["restorationErrors"].append(str(error))
                manifest["exactRestoration"] = False
            (out / "manifest.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
            if not manifest["exactRestoration"] or manifest["restorationErrors"]:
                code = 2
            print(json.dumps({"evidence": str(out.relative_to(root)), "exit": code,
                              "exactRestoration": manifest["exactRestoration"], "restorationErrors": manifest["restorationErrors"]}), flush=True)
        return code


if __name__ == "__main__":
    sys.exit(main())
