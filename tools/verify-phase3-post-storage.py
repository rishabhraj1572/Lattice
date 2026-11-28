#!/usr/bin/env python3
"""Independently verify existing post-storage evidence; never replay tests or sends."""
import collections
import fcntl
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
STAGE = ROOT / ".test-runtime"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    output = STAGE / "phase3-post-storage-independent-verification-1.json"
    if output.exists():
        raise SystemExit("Verification already exists; do not overwrite an evidence record")
    inputs = {}

    def track(path):
        inputs[str(path.relative_to(ROOT))] = sha(path)
        return path

    def read_json(path):
        return json.loads(track(path).read_text())

    def read_xml(name):
        totals = dict(tests=0, failures=0, errors=0, skipped=0)
        cases, suites = [], []
        for path in sorted((STAGE / f"{name}-results").rglob("TEST-*.xml")):
            suite = ET.parse(track(path)).getroot()
            suites.append(suite.get("name"))
            for key in totals:
                totals[key] += int(suite.get(key, "0"))
            for case in suite.findall("testcase"):
                failures = case.findall("failure") + case.findall("error")
                cases.append({"name": case.get("name"), "class": case.get("classname"),
                              "status": "failed" if failures else "skipped" if case.find("skipped") is not None else "passed",
                              "failure": [(item.text or "") for item in failures]})
        assert suites and totals["tests"] == len(cases), name
        assert totals["failures"] + totals["errors"] == sum(c["status"] == "failed" for c in cases), name
        assert totals["skipped"] == sum(c["status"] == "skipped" for c in cases), name
        return {"name": name, "totals": totals, "suites": suites, "cases": cases}

    batch = read_json(STAGE / "phase3-post-storage-batch-1.json")
    expected = batch["sourceSha256"]
    assert batch["completed"] and batch["sourceUnchanged"] and len(batch["runs"]) == 12
    assert batch["sourceAfterSha256"] == expected and len(expected) == 101
    assert all(sha(ROOT / path) == value for path, value in expected.items())
    runs, previous = [], batch["startedAtEpoch"]
    device_totals = collections.Counter()
    for entry in batch["runs"]:
        name = entry["name"]
        record = read_json(STAGE / "phase3-source-records" / f"{name}.json")
        assert entry["exit"] == record["exit"] == 0 and entry["sourceUnchanged"] and record["sourceUnchanged"]
        assert record["sourceSha256"] == record["sourceAfterSha256"] == expected
        assert previous <= record["startedAtEpoch"] <= record["finishedAtEpoch"] <= batch["finishedAtEpoch"]
        previous = record["finishedAtEpoch"]
        row = {"name": name, "command": record["command"], "startedAtEpoch": record["startedAtEpoch"],
               "finishedAtEpoch": record["finishedAtEpoch"], "exit": 0, "sourceFiles": 101,
               "beforeAfterAndCurrentSourceMatch": True, "sequential": True}
        log = track(STAGE / f"{name}.log").read_text()
        if "fixture" in name:
            assert "Ran 6 tests" in log and log.rstrip().endswith("OK")
            row["fixtureTests"] = 6
        else:
            row.update(read_xml(name))
            assert row["totals"]["failures"] == row["totals"]["errors"] == 0
            if "jvm" in name:
                assert row["totals"] == dict(tests=148, failures=0, errors=0, skipped=12)
                assert len(row["suites"]) == 21 and "49 actionable tasks: 49 executed" in log
                row["all49GradleTasksExecuted"] = True
            else:
                klass = record["command"][3].split(".")[-1]
                source = track(ROOT / f"app/src/androidTest/java/app/lattice/{klass}.kt").read_text()
                methods = re.findall(r"@Test\s+fun\s+(\w+)\s*\(", source)
                assert sorted(methods) == sorted(c["name"] for c in row["cases"]), name
                assert row["totals"]["skipped"] == 0
                row["caseNamesMatchCurrentAttestedSource"] = True
                device_totals.update(row["totals"])
        runs.append(row)
    assert dict(device_totals) == dict(tests=74, failures=0, errors=0, skipped=0)
    lint_path = STAGE / "phase3-jvm-post-storage-1-reports/lint-results-debug.xml"
    lint = collections.Counter(i.get("severity") for i in ET.parse(track(lint_path)).getroot().findall("issue"))
    jvm_record = runs[1]
    assert lint == {"Warning": 27}
    assert jvm_record["startedAtEpoch"] <= lint_path.stat().st_mtime <= jvm_record["finishedAtEpoch"]
    stale = STAGE / "phase3-jvm-post-storage-1-reports/lint-results-release.xml"
    assert stale.stat().st_mtime < jvm_record["startedAtEpoch"]
    track(stale)

    index = read_json(STAGE / "phase3-post-storage-visual-1/index.json")
    assert len(index["images"]) == 41 and len(index["sheets"]) == 7
    image_counts = collections.Counter()
    for image in index["images"]:
        assert sha(track(ROOT / image["path"])) == image["sha256"]
        image_counts[image["run"]] += 1
    for sheet in index["sheets"]:
        track(STAGE / "phase3-post-storage-visual-1" / sheet)
    timing_path, = (STAGE / "phase3-preferences-post-storage-device-1-images").rglob("diagnostics-integration-timing-only.json")
    timings = read_json(timing_path)
    assert len(timings) == 5 and {t["sample"] for t in timings} == {1}
    final = timings[-1]
    assert final["receivedToDrawP95Ms"] == 34.473542 and final["drawObservationsTotal"] == 21
    speech = []
    for path in sorted((STAGE / "phase3-dictation-post-storage-device-1-images").rglob("*-summary.txt")):
        text = track(path).read_text()
        assert "automaticSends=0" in text and "active=false" in text and "callbackErrors=0" in text
        speech.append(str(path.relative_to(ROOT)))
    assert len(speech) == 11
    for path in sorted((STAGE / "phase3-dictation-post-storage-device-1-images").rglob("*.txt")):
        track(path)

    retained = read_xml("phase3-send-storage-device-1")
    failure, = [c for c in retained["cases"] if c["status"] == "failed"]
    assert "expected:<[]> but was:<[Submitted · syncing…]>" in failure["failure"][0]
    retained["classification"] = "Over-strict harness assertion before history reconciliation; exact ACK may legitimately be confirming, never uncertain. Not another production defect."

    checkpoints = []
    for number, count in [(1, 42), (2, 48), (3, 181), (4, 575)]:
        directory = ROOT / f"docs/verification/phase3-0.4.0/safety-checkpoint-{number}"
        manifest = read_json(directory / "SHA256.json")
        assert len(manifest) == count and all(sha(directory / path) == value for path, value in manifest.items())
        checkpoints.append({"checkpoint": number, "hashesVerified": count, "manifestSha256": sha(directory / "SHA256.json")})
    with (STAGE / "phase3-device.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        settings = {}
        for key in ["show_ime_with_hard_keyboard", "stylus_handwriting_enabled", "voice_recognition_service"]:
            settings[key] = subprocess.check_output(["adb", "-s", "emulator-5554", "shell", "settings", "get", "secure", key], text=True, timeout=15).strip()
    for kind in ["composer", "dictation"]:
        original = read_json(STAGE / f"phase3-{kind}-post-storage-device-1-settings.json")
        assert all(settings[key.split(".", 1)[1]] == value for key, value in original.items())
    assert settings["voice_recognition_service"] == "com.google.android.tts/com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService"
    report = {"verifiedAtEpoch": time.time(), "testsReplayed": False, "runs": runs, "deviceTotals": dict(device_totals),
              "sourceScope": "101 selected source/configuration files, not complete release provenance",
              "freshDebugLint": {"severityCounts": dict(lint), "mtimeWithinFreshJvmRun": True},
              "excludedStaleReport": str(stale.relative_to(ROOT)), "retainedStorageRun1": retained,
              "visualReview": {"images": 41, "sheets": 7, "perRun": dict(image_counts),
                               "review": "All seven sheets visually reviewed in the preceding recorded turn; functional/static synthetic scenes, not motion/audio acceptance"},
              "syntheticSpeech": {"caseSummaries": speech, "automaticSends": 0, "inactiveServicesAndZeroCallbackErrors": True, "genuineAudioAccepted": False},
              "diagnosticTiming": {"independentSends": 1, "incrementalReports": 5, "final": final,
                                   "matchedReleaseBenchmark": False, "latencyImprovementEstablished": False},
              "restoration": {"currentReadOnlySnapshot": settings, "matchesBothSavedImeOriginals": True,
                              "runnerRestoration": "Each full-IME command returned exit 0; unchanged runner verifies its own finally restoration. Current snapshot independently matches."},
              "historicalCheckpoints": checkpoints, "inputSha256": dict(sorted(inputs.items()))}
    with output.open("x") as stream:
        json.dump(report, stream, indent=2, sort_keys=True)
        stream.write("\n")
    print(json.dumps({"report": str(output.relative_to(ROOT)), "sha256": sha(output), "deviceTests": 74,
                      "jvmTests": 148, "jvmSkips": 12, "debugLintWarnings": 27, "capturesReviewed": 41}))


if __name__ == "__main__":
    main()
