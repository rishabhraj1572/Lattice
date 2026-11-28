#!/usr/bin/env python3
"""Fresh isolated single-send recording, pinned to immutable optimized build 1.

No builds, installs, provisioning, setting changes, fixture resets or automatic retries.
Uses the existing after-runner safety/owned-recorder helpers without changing that runner.
"""
from pathlib import Path
import argparse
import fcntl
import importlib.util
import json
import shlex
import subprocess
import time
import uuid

SPEC = importlib.util.spec_from_file_location('phase3_release', Path(__file__).with_name('measure-phase3-release.py'))
safe = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(safe)
ROOT = Path(__file__).resolve().parent.parent
BUILD1_TARGET = '0bf2252ba8b7faa942e3a604ba07b8f78430a1e4c8c52671fa08faeb1e04fb45'
CLASS = 'app.lattice.benchmark.Phase3IntegratedInteractionTest#integratedSequence'
EXPECTED_STAGES = (['00-retained-editor-preflight', '01-profile-readback', '02-idle-composer-retained-draft', '02a-model-picker', '02b-model-readback'] +
                   ['03-full-ime-selection', '04-attachment-menu', '05-menu-dismissed', '06-thoughtful-selected',
                    '07-selection-edited', '08-user-observed', '09-response-observed', '10-response-completed',
                    '11-dictation-disclosure-no-audio', '12-sidebar-held-outward', '13-sidebar-held-reversed',
                    '14-sidebar-open', '15-sidebar-caught-settle', '16-sidebar-closed', '17-finished-variant-restored'])


def validate_single_send(before, after):
    assert all(after.get(k, 0) - before.get(k, 0) == 1 for k in ['promptRequests', 'promptsAccepted']), 'Expected exactly one new request/acceptance; never retry'
    assert after.get('promptVariants', [])[len(before.get('promptVariants', [])):] == ['thoughtful'], 'Effective backend variant is not thoughtful'
    assert all(after.get(k, 0) == 0 for k in ['active', 'pendingAcks', 'pendingSnapshots']), 'Fixture not idle'


def run(folder, args):
    record_path = folder / 'run-record.json'
    source = safe.source_hashes()
    record = {'status': 'started', 'startedAtEpoch': time.time(), 'sourceSha256': source,
              'scope': 'Single integrated synthetic interaction, not a latency benchmark or genuine audio acceptance',
              'localApk': str(args.apk.resolve().relative_to(ROOT)), 'localApkSha256': safe.sha(args.apk),
              'localObserverApk': str(args.observer_apk.resolve().relative_to(ROOT)),
               'localObserverApkSha256': safe.sha(args.observer_apk), 'target': safe.TARGET,
               'expectedRetainedDraft': args.expected_retained_draft}

    def save():
        record_path.write_text(json.dumps(record, indent=2, sort_keys=True) + '\n')

    save()
    remote_captures = f'/sdcard/Android/data/{safe.OBSERVER}/files/phase3-integrated-{args.name}'
    try:
        assert args.expected_retained_draft == '' or args.expected_retained_draft.startswith('Synthetic integrated '), 'Only explicitly expected synthetic retained drafts may be replaced'
        assert record['localApkSha256'] == BUILD1_TARGET, 'Only exact immutable build-1 target permitted'
        record['productionBefore'] = safe.package_snapshot(safe.PRODUCTION)
        record['installedTarget'] = safe.package_snapshot(safe.TARGET)
        record['installedObserver'] = safe.package_snapshot(safe.OBSERVER)
        assert record['installedTarget']['apkSha256'] == BUILD1_TARGET
        assert 'DEBUGGABLE' not in record['installedTarget']['details']
        assert record['installedObserver']['apkSha256'] == record['localObserverApkSha256'], 'Observer APK mismatch'
        record['settingsBefore'] = {k: safe.adb('shell', 'settings', 'get', 'secure', k).strip() for k in safe.SETTINGS}
        assert record['settingsBefore']['show_ime_with_hard_keyboard'] == '1'
        assert record['settingsBefore']['stylus_handwriting_enabled'] == '0'
        record['fixtureBefore'] = safe.metrics()
        assert all(record['fixtureBefore'].get(k, 0) == 0 for k in ['active', 'pendingAcks', 'pendingSnapshots'])
        remote = f'/sdcard/phase3-integrated-{args.name}-{uuid.uuid4().hex[:12]}.mp4'
        pid_path = remote + '.pid'
        record['recording'] = {'remotePath': remote, 'pidPath': pid_path, 'ownership': 'exact PID and /proc cmdline; no global signals'}
        record['remoteCaptures'] = remote_captures
        save()
        with (folder / 'screenrecord.log').open('x') as log:
            command = f'echo $$ > {shlex.quote(pid_path)}; exec screenrecord --size 640x1428 --bit-rate 6000000 --time-limit 180 {shlex.quote(remote)}'
            recording = subprocess.Popen(safe.ADB + ['shell', command], stdout=log, stderr=subprocess.STDOUT)
            try:
                time.sleep(1)
                command = ['am', 'instrument', '-w', '-r', '-e', 'evidenceName', args.name,
                           '-e', 'expectedRetainedDraft', args.expected_retained_draft,
                           '-e', 'class', CLASS, f'{safe.OBSERVER}/androidx.test.runner.AndroidJUnitRunner']
                record['instrumentationCommand'] = command
                save()
                result = subprocess.run(safe.ADB + ['shell', shlex.join(command)],
                                        capture_output=True, text=True, timeout=180)
                (folder / 'interactions.log').write_text(result.stdout + result.stderr)
            except subprocess.TimeoutExpired as error:
                partial = (error.stdout or b'') + (error.stderr or b'')
                (folder / 'interactions.log').write_bytes(partial if isinstance(partial, bytes) else partial.encode())
                raise
            finally:
                try:
                    record['recording'].update(safe.stop_recording(recording, remote, pid_path))
                except Exception as error:
                    record['recording']['stopError'] = repr(error)
                    raise
                finally:
                    for name, source_path, destination in [('recording', remote, folder / 'interactions.mp4'),
                                                           ('captures', remote_captures, folder / 'captures')]:
                        try:
                            pull = subprocess.run(safe.ADB + ['pull', source_path, str(destination)], capture_output=True, text=True, timeout=40)
                            record[name + 'PullExit'] = pull.returncode
                            (folder / f'{name}-pull.log').write_text(pull.stdout + pull.stderr)
                        except Exception as error:
                            record[name + 'PullError'] = repr(error)
        assert result.returncode == 0 and 'OK (1 test)' in result.stdout, 'Integrated observer failed; preserve evidence, never replay uncertain sends'
        assert record['recordingPullExit'] == record['capturesPullExit'] == 0
        assert (folder / 'interactions.mp4').stat().st_size > 0
        stages = json.loads((folder / 'captures/stages.json').read_text())
        assert [s['name'] for s in stages] == EXPECTED_STAGES, 'Incomplete stage sequence'
        for row in stages:
            for extension in ['png', 'xml']:
                assert (folder / 'captures' / f"{row['name']}.{extension}").stat().st_size > 0
        validate_single_send(record['fixtureBefore'], safe.metrics())
        before_idle = safe.metrics(); time.sleep(10); after_idle = safe.metrics()
        record['tenSecondIdleDelta'] = {k: after_idle[k] - v for k, v in before_idle.items() if isinstance(v, (int, float)) and k in after_idle}
        assert all(v == 0 for v in record['tenSecondIdleDelta'].values())
        record['status'] = 'completed'
    except BaseException as error:
        record['status'] = 'failed'; record['exception'] = repr(error)
        raise
    finally:
        if safe.capture_postconditions(record): record['status'] = 'failed-postconditions'
        record['sourceAfterSha256'] = safe.source_hashes()
        record['sourceUnchanged'] = source == record['sourceAfterSha256']
        if not record['sourceUnchanged']: record['status'] = 'failed-source-drift'
        record['finishedAtEpoch'] = time.time()
        record['filesSha256'] = {str(p.relative_to(folder)): safe.sha(p) for p in sorted(folder.rglob('*')) if p.is_file() and p != record_path}
        save()
    return record


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True, type=safe.valid_name)
    parser.add_argument('--apk', required=True, type=Path)
    parser.add_argument('--observer-apk', required=True, type=Path)
    parser.add_argument('--expected-retained-draft', required=True, help='Exact known synthetic draft, or an explicit empty string; archived before navigation')
    args = parser.parse_args()
    for path in [args.apk, args.observer_apk]:
        if not path.is_file() or not path.resolve().is_relative_to(ROOT): parser.error('Exact APKs must exist under workspace')
    with (ROOT / '.test-runtime/phase3-device.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        folder = ROOT / 'docs/verification/phase3-0.4.0/integrated' / args.name
        folder.mkdir(parents=True, exist_ok=False)
        record = run(folder, args)
        assert record['status'] == 'completed', 'Postconditions failed; inspect preserved record'
        print(json.dumps({'folder': str(folder.relative_to(ROOT)), 'status': record['status'], 'files': len(record['filesSha256'])}, indent=2))


if __name__ == '__main__':
    main()
