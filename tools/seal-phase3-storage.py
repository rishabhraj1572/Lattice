#!/usr/bin/env python3
"""Promote existing storage evidence once, preserving failures and provenance limits."""
from pathlib import Path
import collections
import hashlib
import json
import shutil
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
STAGE = ROOT / ".test-runtime"
OUT = ROOT / "docs/verification/phase3-0.4.0/safety-checkpoint-5"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, data):
    with path.open("x") as stream:
        json.dump(data, stream, indent=2, sort_keys=True)
        stream.write("\n")


def copy(source, destination):
    assert source.is_file() and not destination.exists(), str(source)
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)
    assert sha(source) == sha(destination)


def main():
    assert sorted(p.name for p in OUT.iterdir()) == ["README.md"], "New checkpoint only; never overwrite a partial/sealed checkpoint"
    report_path = STAGE / "phase3-post-storage-independent-verification-1.json"
    report = json.loads(report_path.read_text())
    assert report["deviceTotals"] == dict(tests=74, failures=0, errors=0, skipped=0)
    assert all(sha(ROOT / name) == value for name, value in report["inputSha256"].items())
    batch = json.loads((STAGE / "phase3-post-storage-batch-1.json").read_text())
    historical = ["phase3-send-storage-compile-1", "phase3-send-storage-device-1", "phase3-send-storage-device-2",
                  "phase3-storage-disable-before-1", "phase3-storage-migration-before-1",
                  "phase3-send-storage-device-3", "phase3-send-storage-device-4",
                  "phase3-history-storage-before-1", "phase3-history-storage-before-2",
                  "phase3-history-storage-before-3", "phase3-history-storage-device-1"]
    names = historical + [r["name"] for r in batch["runs"]]
    for name in names:
        target = OUT / "evidence" / name
        log = STAGE / f"{name}.log"
        if log.exists():
            copy(log, target / "gradle-or-fixture.log")
        for path in sorted((STAGE / f"{name}-results").rglob("TEST-*.xml")):
            copy(path, target / "results" / path.relative_to(STAGE / f"{name}-results"))
        for path in sorted((STAGE / f"{name}-images").rglob("*")):
            if path.is_file() and path.suffix in [".png", ".txt", ".json"]:
                copy(path, target / "images" / path.relative_to(STAGE / f"{name}-images"))
        for suffix in ["settings.json"]:
            path = STAGE / f"{name}-{suffix}"
            if path.exists():
                copy(path, target / suffix)
        record = STAGE / "phase3-source-records" / f"{name}.json"
        if record.exists():
            copy(record, target / "source-record.json")
    copy(STAGE / "phase3-history-storage-before-1-source.json", OUT / "evidence/phase3-history-storage-before-1/original-source-record.json")
    copy(STAGE / "phase3-post-storage-batch-1.json", OUT / "evidence/phase3-post-storage-batch-1.json")
    for name in ["lint-results-debug.xml", "lint-results-release.xml"]:
        copy(STAGE / "phase3-jvm-post-storage-1-reports" / name, OUT / "evidence/phase3-jvm-post-storage-1" / name)
    for name in ["phase3-storage-run4-independent-verification.json", "phase3-history-storage-independent-verification-1.json", report_path.name]:
        copy(STAGE / name, OUT / "review" / name)
    for path in sorted((STAGE / "phase3-post-storage-visual-1").iterdir()):
        copy(path, OUT / "review/phase3-post-storage-visual-1" / path.name)
    for path in ["docs/PHASE3_CHECKLIST.md", "docs/verification/phase3-0.4.0/storage-ownership-review.md"]:
        copy(ROOT / path, OUT / "review" / Path(path).name)
    source_names = set(batch["sourceSha256"])
    source_names.update(str(p.relative_to(ROOT)) for p in (ROOT / "benchmark/src").rglob("*") if p.is_file())
    source_names.update(["benchmark/build.gradle.kts", "tools/measure-phase3-release.py", "tools/run-phase3-viewport-tests.py",
                         "tools/verify-phase3-post-storage.py", "tools/seal-phase3-storage.py"])
    assert all((ROOT / name).is_file() for name in source_names)
    source_names = sorted(source_names)
    sources = {}
    for name in source_names:
        copy(ROOT / name, OUT / "source" / name)
        sources[name] = sha(ROOT / name)
    write(OUT / "source-sha256.json", sources)
    boundaries = []
    for name in names:
        record_path = STAGE / "phase3-source-records" / f"{name}.json"
        if name == "phase3-history-storage-before-1":
            record_path = STAGE / f"{name}-source.json"
        if record_path.exists():
            record = json.loads(record_path.read_text())
            boundaries.append({"name": name, "recordedSourceFiles": len(record["sourceSha256"]),
                               "sourceUnchangedDuringRun": record["sourceUnchanged"],
                               "mismatchesAgainstPromotion": [p for p, h in record["sourceSha256"].items() if sources.get(p) != h]})
        else:
            boundaries.append({"name": name, "recordedSourceFiles": None,
                               "limitation": "No contemporaneous per-run source attestation; promotion is not retroactive evidence"})
    write(OUT / "source-boundaries.json", boundaries)
    totals, counts = [], collections.Counter()
    for name in names:
        row = dict(name=name, suites=0, tests=0, failures=0, errors=0, skipped=0)
        for path in (OUT / "evidence" / name / "results").rglob("TEST-*.xml"):
            suite = ET.parse(path).getroot()
            row["suites"] += 1
            for key in ["tests", "failures", "errors", "skipped"]:
                row[key] += int(suite.get(key, "0"))
        if row["suites"]:
            totals.append(row)
            counts.update({k: row[k] for k in ["tests", "failures", "errors", "skipped"]})
    assert counts == dict(tests=255, failures=4, errors=0, skipped=12), dict(counts)
    write(OUT / "test-totals.json", {"runs": totals, "total": dict(counts), "fixtureTestsSeparately": 6})
    write(OUT / "lint-totals.json", {"currentDebug": {"warnings": 27, "errors": 0},
                                   "excludedStale": "evidence/phase3-jvm-post-storage-1/lint-results-release.xml"})
    checkpoints = []
    for number, count in [(1, 42), (2, 48), (3, 181), (4, 575)]:
        folder = OUT.parent / f"safety-checkpoint-{number}"
        manifest = json.loads((folder / "SHA256.json").read_text())
        assert len(manifest) == count and all(sha(folder / p) == h for p, h in manifest.items())
        checkpoints.append({"checkpoint": number, "hashesVerified": count, "manifestSha256": sha(folder / "SHA256.json")})
    write(OUT / "historical-checkpoints.json", checkpoints)
    manifest = {str(p.relative_to(OUT)): sha(p) for p in sorted(OUT.rglob("*")) if p.is_file()}
    write(OUT / "SHA256.json", manifest)
    assert all(sha(OUT / p) == h for p, h in manifest.items())
    print(json.dumps({"checkpoint": str(OUT.relative_to(ROOT)), "hashedFiles": len(manifest), "runPrefixes": len(names),
                      "sourceFiles": len(sources), "xmlTotals": dict(counts), "manifestSha256": sha(OUT / "SHA256.json")}))


if __name__ == "__main__":
    main()
