#!/usr/bin/env python3
"""Offline reference diagnostics; no transcription, upload or private-content logging."""
import csv
import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1] / "docs/verification/phase3-0.4.0/reference"
index = json.loads((ROOT / "frame-index.json").read_text())
font = ImageFont.truetype("/System/Library/Fonts/Menlo.ttc", 13)
previous = None
with (ROOT / "all-frame-motion.csv").open("w") as out:
    writer = csv.writer(out)
    writer.writerow(["frame", "seconds", "mean_abs_luma_delta", "changed_fraction_gt_12"])
    for n, frame in enumerate(index):
        image = np.asarray(Image.open(ROOT / "all-frames" / frame["file"]).convert("L"), dtype=np.int16)
        delta = np.abs(image - previous) if previous is not None else np.zeros_like(image)
        writer.writerow([n + 1, frame["seconds"], round(float(delta.mean()), 5), round(float((delta > 12).mean()), 6)])
        previous = image

# Every frame (not decimated) in each 0.3 s transition window.
windows = [
    (1.35, "ime-start", True), (1.55, "ime-settle", True),
    (4.12, "reason-open", True), (5.10, "reason-drag", True),
    (6.70, "reason-close", True), (8.82, "attach-open", True),
    (10.25, "attach-close", True), (11.25, "attach-reopen", True),
    (14.75, "first-send", False), (15.05, "first-send-settle", False),
    (17.70, "first-text", False), (22.12, "second-send", False),
    (25.10, "sidebar-open", False), (26.78, "sidebar-close", False),
    (29.70, "sidebar-drag", False), (30.58, "sidebar-release", False),
    (33.24, "dictation-start", True), (36.70, "transcribe-start", True),
    (37.80, "transcribe-result", True), (39.96, "voice-text-send", False),
    (43.65, "dictation-again", True), (47.45, "dictation-stop", True),
    (48.18, "dictation-send", False), (51.12, "last-text", False),
]
(ROOT / "transitions").mkdir(exist_ok=True)
manifest = []
for start, name, crop in windows:
    selected = [(n, f) for n, f in enumerate(index) if start <= f["seconds"] < start + 0.30]
    w, h = (192, 224) if crop else (144, 342)
    cols = 6
    rows = (len(selected) + cols - 1) // cols
    sheet = Image.new("RGB", (cols*w, rows*h), "#dddddd")
    draw = ImageDraw.Draw(sheet)
    for k, (n, f) in enumerate(selected):
        image = Image.open(ROOT / "all-frames" / f["file"])
        if crop:
            image = image.crop((0, 448, 384, 848))
        image.thumbnail((w, h-24))
        x, y = (k % cols)*w, (k // cols)*h
        sheet.paste(image, (x, y+24))
        draw.text((x+2, y+3), f'{f["seconds"]:.3f} f{n+1}', fill="black", font=font)
    path = ROOT / "transitions" / f"{start:05.2f}-{name}.jpg"
    sheet.save(path, quality=94)
    manifest.append({"name": name, "start": start, "end": start+0.30, "consecutiveFrames": len(selected), "cropBottom400px": crop, "sheet": path.name})
(ROOT / "transition-index.json").write_text(json.dumps(manifest, indent=2)+"\n")
print(json.dumps({"decodedFramesAudited": len(index), "transitionSheets": len(manifest), "consecutiveTransitionFrames": sum(x["consecutiveFrames"] for x in manifest)}, indent=2))
