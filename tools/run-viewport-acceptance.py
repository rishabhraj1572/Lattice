#!/usr/bin/env python3
"""Run isolated compact/landscape checks and restore all host-changed settings."""
from pathlib import Path
import json
import hashlib
import os
import re
import shutil
import struct
import subprocess
import time
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
ADB = [str(Path(os.environ.get('ANDROID_HOME', Path.home() / 'Library/Android/sdk')) / 'platform-tools/adb'), '-s', 'emulator-5554']
PACKAGE = 'app.lattice.debug'
OUTPUT = ROOT / 'docs/verification/redesign-0.3.0/viewports'
RUNTIME = ROOT / '.test-runtime'


def adb(*args):
    return subprocess.check_output(ADB + list(args), text=True).strip()


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    keys = [('system', 'accelerometer_rotation'), ('system', 'user_rotation'),
            ('system', 'font_scale'), ('secure', 'show_ime_with_hard_keyboard'),
            ('secure', 'stylus_handwriting_enabled')]
    prior = {(ns, key): adb('shell', 'settings', 'get', ns, key) for ns, key in keys}
    prior_size = adb('shell', 'wm', 'size')
    override = re.search(r'Override size: (\d+x\d+)', prior_size)
    manifest = {'priorSize': prior_size, 'priorSettings': {f'{ns}/{key}': value for (ns, key), value in prior.items()}, 'runs': []}
    stage = RUNTIME / f'redesign-viewport-staged-{time.time_ns()}'
    stage.mkdir(parents=True)
    try:
        adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
        adb('shell', 'settings', 'put', 'system', 'font_scale', '1.0')
        adb('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1')
        adb('shell', 'settings', 'put', 'secure', 'stylus_handwriting_enabled', '0')
        for label, size, rotation in [('compact', '960x1920', '0'), ('landscape', 'reset', '1')]:
            with urllib.request.urlopen('http://127.0.0.1:4103/test/metrics', timeout=5) as response:
                assert json.load(response)['active'] == 0, 'Fixture must be idle before viewport acceptance.'
            adb('shell', 'am', 'force-stop', PACKAGE)
            adb('shell', 'wm', 'size', size)
            adb('shell', 'settings', 'put', 'system', 'user_rotation', rotation)
            adb('shell', 'am', 'force-stop', 'com.google.android.inputmethod.latin')
            images = f'/sdcard/Android/data/{PACKAGE}/files/screenshots'
            for image in adb('shell', 'ls', images).splitlines():
                if image.startswith(label + '-') and image.endswith('.png'):
                    adb('shell', 'rm', f'{images}/{image}')
            result = subprocess.run(ADB + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'viewport', label,
                '-e', 'class', 'app.lattice.ViewportAcceptanceTest', f'{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner'],
                capture_output=True, text=True, timeout=180)
            (RUNTIME / f'redesign-viewport-{label}.log').write_text(result.stdout + result.stderr)
            print(label, result.stdout, flush=True)
            captures = []
            for image in adb('shell', 'ls', images).splitlines():
                if image.startswith(label + '-') and image.endswith('.png'):
                    subprocess.run(ADB + ['pull', f'{images}/{image}', str(stage / image)], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    captures.append(image)
            passed = result.returncode == 0 and 'OK (1 test)' in result.stdout
            manifest['runs'].append({'label': label, 'wmSize': adb('shell', 'wm', 'size'), 'rotation': rotation,
                                     'density': adb('shell', 'wm', 'density'), 'passed': passed, 'captures': captures})
            assert passed, f'{label} viewport acceptance failed; inspect its runtime log.'
            assert len(captures) == 10, f'Expected ten fresh {label} captures, not stale device files.'
            dimensions = {}
            for image in captures:
                data = (stage / image).read_bytes()
                assert data[:8] == b'\x89PNG\r\n\x1a\n'
                width, height = struct.unpack('>II', data[16:24])
                assert (width > height) if label == 'landscape' else (height > width), image
                dimensions[image] = {'width': width, 'height': height, 'sha256': hashlib.sha256(data).hexdigest()}
            manifest['runs'][-1]['dimensions'] = dimensions
    finally:
        adb('shell', 'am', 'force-stop', PACKAGE)
        adb('shell', 'wm', 'size', override.group(1) if override else 'reset')
        for (ns, key), value in prior.items():
            adb('shell', 'settings', 'delete', ns, key) if value == 'null' else adb('shell', 'settings', 'put', ns, key, value)
        adb('shell', 'am', 'force-stop', 'com.google.android.inputmethod.latin')
        manifest['restoredSize'] = adb('shell', 'wm', 'size')
        manifest['restoredSettings'] = {f'{ns}/{key}': adb('shell', 'settings', 'get', ns, key) for ns, key in keys}
        (stage / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
        assert manifest['restoredSize'] == prior_size
        assert manifest['restoredSettings'] == manifest['priorSettings']
        print('Restored and verified viewport, rotation, font and IME settings.', flush=True)
    assert len(manifest['runs']) == 2 and all(run['passed'] for run in manifest['runs'])
    for file in stage.iterdir():
        shutil.copy2(file, OUTPUT / file.name)
    for label in ('compact', 'landscape'):
        shutil.copy2(RUNTIME / f'redesign-viewport-{label}.log', OUTPUT / f'{label}-instrumentation.txt')


if __name__ == '__main__':
    main()
