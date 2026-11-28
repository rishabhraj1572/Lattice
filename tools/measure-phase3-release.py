#!/usr/bin/env python3
"""Observe only an already-installed isolated optimized target, never production.

No provisioning, data clearing or APK installation. Historical before measurements stay
unchanged; this safe runner supports after only. Node times are observation upper bounds.
"""
from pathlib import Path
import argparse
import fcntl
import hashlib
import json
import math
import re
import shlex
import statistics
import subprocess
import time
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parent.parent
ADB = ['adb', '-s', 'emulator-5554']
TARGET = 'app.lattice.benchmarktarget'
PRODUCTION = 'app.lattice'
OBSERVER = 'app.lattice.benchmark'
SETTINGS = ['show_ime_with_hard_keyboard', 'stylus_handwriting_enabled', 'voice_recognition_service']


def adb(*args):
    return subprocess.check_output(ADB + list(args), text=True, timeout=30)


def metrics():
    with urllib.request.urlopen('http://127.0.0.1:4103/test/metrics', timeout=5) as response:
        return json.load(response)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source_hashes():
    files = set()
    for directory in ['app/src', 'app/schemas', 'benchmark/src', 'gradle']:
        files.update(p for p in (ROOT / directory).rglob('*') if p.is_file())
    files.update(p for p in (ROOT / 'tools').glob('*.py'))
    files.update(ROOT / p for p in ['app/build.gradle.kts', 'app/proguard-rules.pro', 'benchmark/build.gradle.kts',
                                   'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat'])
    return {str(p.relative_to(ROOT)): sha(p) for p in sorted(files) if p.is_file()}


def valid_name(value):
    if not re.fullmatch(r'[a-z0-9][a-z0-9-]{0,63}', value):
        raise argparse.ArgumentTypeError('Use a fresh lowercase alphanumeric/hyphen evidence name')
    return value


def package_snapshot(package):
    assert package in {TARGET, PRODUCTION, OBSERVER}
    raw = adb('shell', 'dumpsys', 'package', package)
    brief = '\n'.join(line for line in raw.splitlines() if any(
        text in line for text in ['versionCode=', 'versionName=', 'codePath=', 'flags=']))
    paths = [line.removeprefix('package:').strip() for line in adb('shell', 'pm', 'path', package).splitlines() if line.startswith('package:')]
    assert len(paths) == 1, 'Expected one non-split installed APK'
    digest = adb('shell', 'sha256sum', paths[0]).split()[0]
    assert re.fullmatch(r'[a-f0-9]{64}', digest)
    return {'package': package, 'details': brief, 'apkSha256': digest}


def owned_recorder(command_line, remote):
    parts = command_line.rstrip(b'\0').split(b'\0')
    return bool(parts and Path(parts[0].decode()).name == 'screenrecord' and remote.encode() in parts)


def stop_recording(process, remote, pid_path):
    """Never enumerate or signal other screenrecord processes; validate this exact output."""
    result = {'signalSent': False}
    if process.poll() is None:
        pid = adb('shell', 'cat', pid_path).strip()
        if not re.fullmatch(r'[1-9][0-9]*', pid):
            raise RuntimeError('Owned recorder did not publish a valid PID; do not guess')
        command_line = subprocess.check_output(ADB + ['exec-out', 'cat', f'/proc/{pid}/cmdline'], timeout=10)
        if not owned_recorder(command_line, remote):
            raise RuntimeError('Recorder identity changed; refusing to signal it')
        adb('shell', 'kill', '-2', pid)
        result.update(pid=int(pid), commandLineValidated=True, signalSent=True)
    process.wait(timeout=20)
    result['processExit'] = process.returncode
    return result


def capture_postconditions(record):
    """Read every safety boundary even after a partial/failed interaction, never retry it."""
    errors = []
    reads = [('productionAfter', lambda: package_snapshot(PRODUCTION), 'productionBefore'),
             ('installedTargetAfter', lambda: package_snapshot(TARGET), 'installedTarget'),
             ('installedObserverAfter', lambda: package_snapshot(OBSERVER), 'installedObserver'),
             ('settingsAfter', lambda: {key: adb('shell', 'settings', 'get', 'secure', key).strip() for key in SETTINGS}, 'settingsBefore'),
             ('fixtureAfter', metrics, None)]
    for key, read, before in reads:
        try:
            record[key] = read()
            if before in record and record[key] != record[before]:
                errors.append(f'{key} changed during observation')
        except Exception as error:
            errors.append(f'{key}: {error!r}')
    record['postconditionErrors'] = errors
    return errors


def summarize(samples):
    assert len(samples) == 10 and sorted(row['sample'] for row in samples) == list(range(10)), 'Incomplete/duplicate samples; never replay uncertain sends'
    summary = {'samples': 10, 'timingMeaning': 'accessibility observation upper bounds; not physical presentation or isolated client-added cost', 'metrics': {}}
    for key in ['clickReturnMs', 'userNodeMs', 'firstTextNodeMs', 'terminalObservedMs', 'messageReads', 'activeMessageReads']:
        values = sorted(row[key] for row in samples)
        assert all(isinstance(v, (int, float)) and math.isfinite(v) and v >= 0 for v in values)
        summary['metrics'][key] = {'median': statistics.median(values), 'p95NearestRank': values[math.ceil(len(values) * .95) - 1]}
    return summary


def run(folder, args):
    source = source_hashes()
    record = {'startedAtEpoch': time.time(), 'sourceSha256': source, 'target': TARGET,
              'localApk': str(args.apk.resolve().relative_to(ROOT)), 'localApkSha256': sha(args.apk),
              'localObserverApk': str(args.observer_apk.resolve().relative_to(ROOT)),
              'localObserverApkSha256': sha(args.observer_apk), 'status': 'started'}
    record_path = folder / 'run-record.json'

    def save():
        record_path.write_text(json.dumps(record, indent=2, sort_keys=True) + '\n')

    save()
    try:
        production = package_snapshot(PRODUCTION)
        record['productionBefore'] = production
        installed = package_snapshot(TARGET)
        record['installedTarget'] = installed
        assert installed['apkSha256'] == record['localApkSha256'], 'Local APK is not the installed measured payload'
        assert 'DEBUGGABLE' not in installed['details'], 'Target must be non-debuggable'
        record['installedObserver'] = package_snapshot(OBSERVER)
        assert record['installedObserver']['apkSha256'] == record['localObserverApkSha256'], 'Local observer APK is not the installed observer payload'
        (folder / 'package.txt').write_text(installed['details'] + '\n')
        settings = {key: adb('shell', 'settings', 'get', 'secure', key).strip() for key in
                    SETTINGS}
        record['settingsBefore'] = settings
        record['fixtureBefore'] = metrics()
        assert all(record['fixtureBefore'].get(key, 0) == 0 for key in ['active', 'pendingAcks', 'pendingSnapshots']), 'Fixture must be idle with no pending requests; never reset/replay from observer'
        adb('shell', 'dumpsys', 'gfxinfo', TARGET, 'reset')
        nonce = uuid.uuid4().hex[:12]
        remote = f'/sdcard/phase3-{args.name}-{nonce}.mp4'
        pid_path = remote + '.pid'
        record['recording'] = {'remotePath': remote, 'pidPath': pid_path, 'ownership': 'exact PID and /proc cmdline; no global signals'}
        save()
        with (folder / 'screenrecord.log').open('x') as log:
            # exec preserves the shell PID recorded here. Only these unique paths are owned.
            command = f'echo $$ > {shlex.quote(pid_path)}; exec screenrecord --size 640x1428 --bit-rate 4000000 --time-limit 180 {shlex.quote(remote)}'
            recording = subprocess.Popen(ADB + ['shell', command], stdout=log, stderr=subprocess.STDOUT)
            try:
                time.sleep(1)
                result = subprocess.run(ADB + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'stage', 'after', '-e', 'class',
                                              'app.lattice.benchmark.Phase3ReleaseInteractionTest#repeatedSend',
                                              'app.lattice.benchmark/androidx.test.runner.AndroidJUnitRunner'],
                                        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=180)
                (folder / 'interactions.log').write_text(result.stdout)
            finally:
                try:
                    record['recording'].update(stop_recording(recording, remote, pid_path))
                except Exception as error:
                    record['recording']['stopError'] = repr(error)
                    save()
                    raise
                finally:
                    pull = subprocess.run(ADB + ['pull', remote, str(folder / 'interactions.mp4')], capture_output=True, text=True, timeout=30)
                    record['recording']['pullExit'] = pull.returncode
                    (folder / 'recording-pull.log').write_text(pull.stdout + pull.stderr)
        assert result.returncode == 0 and 'OK (1 test)' in result.stdout, 'Observer failed; preserve evidence, do not replay uncertain sends'
        assert record['recording']['pullExit'] == 0 and (folder / 'interactions.mp4').stat().st_size > 0
        for filename, command in [('frames.txt', ['dumpsys', 'gfxinfo', TARGET, 'framestats']), ('memory.txt', ['dumpsys', 'meminfo', TARGET])]:
            (folder / filename).write_text(adb('shell', *command))
        pid = adb('shell', 'pidof', TARGET).strip()
        assert re.fullmatch(r'[1-9][0-9]*', pid)
        (folder / 'top.txt').write_text(adb('shell', 'top', '-b', '-n', '1', '-p', pid))
        samples = [json.loads(line.split('phase3_sample=', 1)[1]) for line in result.stdout.splitlines() if 'phase3_sample=' in line]
        summary = summarize(samples)
        (folder / 'samples.json').write_text(json.dumps(samples, indent=2) + '\n')
        before = metrics()
        time.sleep(10)
        after = metrics()
        summary['tenSecondIdleFixtureCounterDelta'] = {key: after[key] - value for key, value in before.items() if isinstance(value, (int, float)) and key in after}
        starts = []
        for kind in ['processCold', 'warmResume']:
            for sample in range(10):
                if kind == 'processCold':
                    adb('shell', 'am', 'force-stop', TARGET)
                else:
                    adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
                time.sleep(.25)
                raw = adb('shell', 'am', 'start', '-W', '-n', f'{TARGET}/app.lattice.MainActivity')
                row = {'kind': kind, 'sample': sample, 'raw': raw}
                for name, number in re.findall(r'^(ThisTime|TotalTime|WaitTime): (\d+)', raw, re.M):
                    row[name + 'Ms'] = int(number)
                starts.append(row)
                time.sleep(1.5)
        (folder / 'startup.json').write_text(json.dumps(starts, indent=2) + '\n')
        summary['startupMeaning'] = 'am start -W launch reporting; process-cold is not storage/OS-cold; warm may report zero for already-resident activity'
        (folder / 'summary.json').write_text(json.dumps(summary, indent=2) + '\n')
        record['status'] = 'completed'
        return summary
    except BaseException as error:
        record['status'] = 'failed'
        record['exception'] = repr(error)
        raise
    finally:
        if capture_postconditions(record):
            record['status'] = 'failed-postconditions'
        record['finishedAtEpoch'] = time.time()
        record['sourceAfterSha256'] = source_hashes()
        record['sourceUnchanged'] = record['sourceAfterSha256'] == source
        record['filesSha256'] = {p.name: sha(p) for p in folder.iterdir() if p.is_file() and p != record_path}
        if not record['sourceUnchanged']:
            record['status'] = 'failed-source-drift'
        save()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('stage', choices=['after'])
    parser.add_argument('--name', required=True, type=valid_name)
    parser.add_argument('--apk', required=True, type=Path, help='Exact already-installed optimized benchmark APK under this workspace')
    parser.add_argument('--observer-apk', required=True, type=Path, help='Exact already-installed observer APK under this workspace')
    args = parser.parse_args()
    for apk in [args.apk, args.observer_apk]:
        if not apk.is_file() or not apk.resolve().is_relative_to(ROOT):
            parser.error('APKs must exist under this workspace; this observer never builds or installs them')
    stage = ROOT / '.test-runtime'
    stage.mkdir(exist_ok=True)
    with (stage / 'phase3-device.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        folder = ROOT / 'docs/verification/phase3-0.4.0/after' / args.name
        folder.mkdir(parents=True, exist_ok=False)
        summary = run(folder, args)
        record = json.loads((folder / 'run-record.json').read_text())
        assert record['status'] == 'completed', 'Run not accepted; inspect preserved record'
        print(json.dumps(summary, indent=2))


if __name__ == '__main__':
    main()
