#!/usr/bin/env python3
"""Make aspect-preserving, bar-cropped comparisons from the eight supplied images.

Requires Pillow. Original attachments are read-only and never packaged. Exported
settings identity/email and sidebar profile initials are covered before resizing.
Crop coordinates, scale factors and hashes are written alongside the PNGs.
"""
from pathlib import Path
import hashlib
import json
from PIL import Image, ImageDraw, ImageOps

ROOT = Path(__file__).resolve().parent.parent
INPUT = ROOT / '.opencode/openwork/inbox/chat-attachments/ses_de6cbbb60ffeKpCWXV6JsmnmXI'
VISUAL = ROOT / 'docs/verification/redesign-0.3.0/visual'
OUTPUT = ROOT / 'docs/verification/redesign-0.3.0/comparisons'
MAPPING = (
    ('01-chat-home', '02_05_36', 'standard-home-light.png'),
    ('02-work-home', '02_06_00', 'standard-work-home.png'),
    ('03-code', '02_06_22', 'standard-code.png'),
    ('04-thinking-running', '02_07_12', 'standard-thinking-collapsed.png'),
    ('05-thinking-completed', '02_08_17', 'standard-activity-complete.png'),
    ('06-sidebar', '02_08_50', 'standard-sidebar-light.png'),
    ('07-settings', '02_09_15', 'standard-settings.png'),
    ('08-conversation-menu', '02_09_34', 'standard-conversation-menu.png'),
)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def normalize(path, reference=False, redact=()):
    image = Image.open(path).convert('RGB')
    original_size = image.size
    w, h = original_size
    painter = ImageDraw.Draw(image)
    for box in redact:
        bounds = tuple(round(v * (w if i % 2 == 0 else h)) for i, v in enumerate(box))
        painter.rectangle(bounds, fill='#c7cbd0')
    # Fixed documented crops remove status/navigation chrome, not app controls.
    top, bottom = ((round(h * .062), round(h * .975)) if reference else (126, h - 84))
    crop = (0, top, w, bottom)
    image = image.crop(crop)
    scale = min(450 / image.width, 1000 / image.height)
    scaled = image.resize((round(image.width * scale), round(image.height * scale)), Image.Resampling.LANCZOS)
    panel = Image.new('RGB', (450, 1000), '#e4e5e7')
    panel.paste(scaled, ((450 - scaled.width) // 2, (1000 - scaled.height) // 2))
    return panel, {'originalSize': original_size, 'crop': crop, 'uniformScale': scale,
                   'renderedSize': scaled.size, 'redactionBoxesRelative': redact}


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    rows = []
    for name, marker, capture in MAPPING:
        matches = list(INPUT.glob(f'*{marker}*'))
        if len(matches) != 1:
            raise RuntimeError(f'Expected one supplied reference for {marker}')
        reference = matches[0]
        masks = ()
        if marker == '02_09_15':
            masks = ((.34,.12,.68,.26),(.06,.75,.94,.808),(.65,.81,.95,.855))
        elif marker == '02_08_50':
            masks = ((.595,.90,.72,.97),)
        left, lm = normalize(reference, True, masks)
        right, rm = normalize(VISUAL / capture)
        comparison = Image.new('RGB', (936, 1062), '#f0f1f3')
        draw = ImageDraw.Draw(comparison)
        draw.text((12, 10), name.replace('-', ' '), fill='#202124')
        draw.text((12, 32), 'Supplied reference (system chrome cropped)', fill='#4c4f53')
        draw.text((474, 32), 'Lattice 0.3.0 (synthetic Android capture)', fill='#4c4f53')
        comparison.paste(left, (12, 54)); comparison.paste(right, (474, 54))
        destination = OUTPUT / f'{name}.png'
        comparison.save(destination)
        rows.append({'category': name, 'referenceSha256': digest(reference),
                     'capture': capture, 'captureSha256': digest(VISUAL / capture),
                     'referenceNormalization': lm, 'captureNormalization': rm,
                     'comparison': destination.name, 'comparisonSha256': digest(destination)})
    (OUTPUT / 'manifest.json').write_text(json.dumps({'method': 'Uniform scaling with neutral letterboxing; no stretching, alignment warping or similarity scores. Fixed system-bar crops only.', 'items': rows}, indent=2) + '\n')
    print(f'Created {len(rows)} comparisons in {OUTPUT.relative_to(ROOT)}')


if __name__ == '__main__':
    main()
