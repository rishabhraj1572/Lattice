#!/usr/bin/env python3
"""Capture synthetic default/large-text walkthroughs, restoring device settings.

Build/install the debug and Android-test APKs and start fixture_server.py first.
Only emulator-5554 and the isolated fixture on port 4103 are used. No real
connection profile or pairing link belongs in this workflow.
"""
from pathlib import Path
import json
import os
import subprocess
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
ADB = [str(Path(os.environ.get('ANDROID_HOME', Path.home() / 'Library/Android/sdk')) / 'platform-tools/adb'), '-s', 'emulator-5554']
PACKAGE = 'app.lattice.debug'
RUNTIME = ROOT / '.test-runtime'
OUTPUT = ROOT / 'docs/verification/redesign-0.3.0/visual'


def adb(*args):
    return subprocess.check_output(ADB + list(args), text=True).strip()


def main():
    RUNTIME.mkdir(exist_ok=True)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with urllib.request.urlopen('http://127.0.0.1:4103/test/metrics', timeout=5) as response:
        assert json.load(response)['active'] == 0, 'Finish the isolated fixture task before resetting it.'
    keys = [('system', 'font_scale'), ('secure', 'show_ime_with_hard_keyboard'), ('secure', 'stylus_handwriting_enabled')]
    prior = {(ns, key): adb('shell', 'settings', 'get', ns, key) for ns, key in keys}
    try:
        adb('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1')
        # A visible floating handwriting toolbar is not a full software keyboard.
        adb('shell', 'settings', 'put', 'secure', 'stylus_handwriting_enabled', '0')
        # Gboard can retain its stylus-toolbar mode after the system flag changes.
        # Restart the IME (not its data) so this run uses the requested setting.
        adb('shell', 'am', 'force-stop', 'com.google.android.inputmethod.latin')
        for large in (False, True):
            name = 'large' if large else 'standard'
            adb('shell', 'settings', 'put', 'system', 'font_scale', '1.5' if large else '1.0')
            adb('shell', 'am', 'force-stop', PACKAGE)
            images = f'/sdcard/Android/data/{PACKAGE}/files/screenshots'
            # Remove only this test's previous synthetic screenshots.
            existing = adb('shell', 'ls', images).splitlines()
            for image in existing:
                if image.startswith(name + '-') and image.endswith('.png'):
                    adb('shell', 'rm', f'{images}/{image}')
            movie = f'/sdcard/lattice-redesign-{name}.mp4'
            recording = subprocess.Popen(ADB + ['shell', 'screenrecord', '--bit-rate', '4000000', '--size', '720x1606', '--time-limit', '180', movie], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            try:
                result = subprocess.run(ADB + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'largeText', str(large).lower(), '-e', 'class', 'app.lattice.VisualAcceptanceTest', f'{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner'], capture_output=True, text=True, timeout=180)
                (RUNTIME / f'redesign-visual-{name}-full-ime.log').write_text(result.stdout + result.stderr)
                print(result.stdout, flush=True)
            finally:
                if recording.poll() is None:
                    for line in adb('shell', 'ps', '-A', '-o', 'PID,ARGS').splitlines():
                        if 'screenrecord' in line and movie in line:
                            adb('shell', 'kill', '-2', line.split()[0])
                recording.communicate(timeout=20)
            subprocess.run(ADB + ['pull', movie, str(OUTPUT / f'{name}-walkthrough.mp4')], check=True)
            adb('shell', 'rm', movie)
            for image in adb('shell', 'ls', images).splitlines():
                if image.startswith(name + '-') and image.endswith('.png'):
                    subprocess.run(ADB + ['pull', f'{images}/{image}', str(OUTPUT / image)], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            assert result.returncode == 0 and 'OK (1 test)' in result.stdout, f'{name} visual acceptance failed; inspect the runtime log.'
    finally:
        for (ns, key), value in prior.items():
            adb('shell', 'settings', 'delete', ns, key) if value == 'null' else adb('shell', 'settings', 'put', ns, key, value)
        adb('shell', 'am', 'force-stop', 'com.google.android.inputmethod.latin')
        print('Restored font, hardware-keyboard and stylus-handwriting settings.', flush=True)


if __name__ == '__main__':
    main()
