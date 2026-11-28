"""Read-only/mocked observer safety tests. No adb calls or synthetic sends."""
import argparse
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch

SPEC = importlib.util.spec_from_file_location('phase3_observer', Path(__file__).with_name('measure-phase3-release.py'))
observer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(observer)


class ObserverSafetyTest(unittest.TestCase):
    def test_only_isolated_target_is_configured(self):
        self.assertEqual('app.lattice.benchmarktarget', observer.TARGET)
        source = Path(observer.__file__).read_text()
        self.assertNotIn("'pidof', 'screenrecord'", source)
        self.assertIn("'force-stop', TARGET", source)
        self.assertNotIn("'force-stop', PRODUCTION", source)
        self.assertIn("choices=['after']", source)

    def test_names_cannot_escape_output_folder_or_inject_shell(self):
        for value in ['../x', '/tmp/x', 'a b', 'a;kill', 'Upper', '', 'a' * 65]:
            with self.assertRaises(argparse.ArgumentTypeError):
                observer.valid_name(value)
        self.assertEqual('external-release-run1', observer.valid_name('external-release-run1'))

    def test_recording_identity_requires_exact_path_and_program(self):
        remote = '/sdcard/owned.mp4'
        self.assertTrue(observer.owned_recorder(b'/system/bin/screenrecord\0--size\0' + b'640x1428\0/sdcard/owned.mp4\0', remote))
        for command in [b'sh\0/sdcard/owned.mp4\0', b'screenrecord\0/sdcard/other.mp4\0', b'screenrecord\0/sdcard/owned.mp4-extra\0', b'']:
            self.assertFalse(observer.owned_recorder(command, remote))

    def test_only_owned_pid_is_signaled(self):
        process = Mock()
        process.poll.return_value = None
        with patch.object(observer, 'adb', side_effect=['123\n', '']) as adb, patch.object(observer.subprocess, 'check_output', return_value=b'screenrecord\0/sdcard/owned.mp4\0'):
            observer.stop_recording(process, '/sdcard/owned.mp4', '/sdcard/owned.mp4.pid')
        self.assertEqual([unittest.mock.call('shell', 'cat', '/sdcard/owned.mp4.pid'), unittest.mock.call('shell', 'kill', '-2', '123')], adb.call_args_list)
        process.wait.assert_called_once_with(timeout=20)

    def test_recycled_or_other_recording_pid_is_not_signaled(self):
        process = Mock()
        process.poll.return_value = None
        with patch.object(observer, 'adb', return_value='123\n') as adb, patch.object(observer.subprocess, 'check_output', return_value=b'screenrecord\0/sdcard/other.mp4\0'):
            with self.assertRaisesRegex(RuntimeError, 'refusing to signal'):
                observer.stop_recording(process, '/sdcard/owned.mp4', '/sdcard/owned.mp4.pid')
        self.assertEqual(1, adb.call_count)
        process.wait.assert_not_called()

    def test_invalid_pid_is_not_signaled(self):
        process = Mock()
        process.poll.return_value = None
        with patch.object(observer, 'adb', return_value='123 456\n') as adb:
            with self.assertRaisesRegex(RuntimeError, 'valid PID'):
                observer.stop_recording(process, '/sdcard/owned.mp4', '/sdcard/owned.mp4.pid')
        self.assertEqual(1, adb.call_count)

    def test_completed_recorder_needs_no_signal(self):
        process = Mock()
        process.poll.return_value = 0
        with patch.object(observer, 'adb') as adb:
            observer.stop_recording(process, '/sdcard/owned.mp4', '/sdcard/owned.mp4.pid')
        adb.assert_not_called()
        process.wait.assert_called_once()

    def test_summary_requires_ten_distinct_complete_observations(self):
        rows = [dict(sample=i, clickReturnMs=i, userNodeMs=i, firstTextNodeMs=i, terminalObservedMs=i, messageReads=1, activeMessageReads=0) for i in range(10)]
        self.assertEqual(4.5, observer.summarize(rows)['metrics']['userNodeMs']['median'])
        for invalid in [[], rows[:9], rows[:9] + [rows[0]]]:
            with self.assertRaises(AssertionError):
                observer.summarize(invalid)

    def test_failure_postconditions_read_every_boundary_without_writes(self):
        before = {key: key for key in observer.SETTINGS}
        record = dict(status='failed', productionBefore={'apk': 'p'}, installedTarget={'apk': 't'},
                      installedObserver={'apk': 'o'}, settingsBefore=before)
        with patch.object(observer, 'package_snapshot', side_effect=[{'apk': 'p'}, {'apk': 't'}, {'apk': 'o'}]) as packages, \
                patch.object(observer, 'adb', side_effect=lambda *args: args[-1]), \
                patch.object(observer, 'metrics', return_value={'active': 0, 'promptRequests': 0}):
            self.assertEqual([], observer.capture_postconditions(record))
        self.assertEqual(3, packages.call_count)
        self.assertEqual(0, record['fixtureAfter']['promptRequests'])
        self.assertEqual(before, record['settingsAfter'])

    def test_postcondition_read_error_does_not_skip_other_checks(self):
        record = dict(productionBefore={}, installedTarget={'apk': 'expected'})
        with patch.object(observer, 'package_snapshot', side_effect=[RuntimeError('unavailable'), {'apk': 'changed'}, {}]), \
                patch.object(observer, 'adb', return_value='1'), patch.object(observer, 'metrics', return_value={'active': 0}):
            errors = observer.capture_postconditions(record)
        self.assertEqual(2, len(errors))
        self.assertIn('fixtureAfter', record)
        self.assertIn('settingsAfter', record)

    def test_failed_instrumentation_is_not_replayed_and_keeps_postconditions(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve(); folder = root / 'evidence'; folder.mkdir()
            target = root / 'target.apk'; target.write_bytes(b'target')
            harness = root / 'observer.apk'; harness.write_bytes(b'observer')
            snapshots = {observer.PRODUCTION: {'details': '', 'apkSha256': 'production'},
                         observer.TARGET: {'details': '', 'apkSha256': observer.sha(target)},
                         observer.OBSERVER: {'details': '', 'apkSha256': observer.sha(harness)}}
            args = argparse.Namespace(apk=target, observer_apk=harness, name='failure')
            with patch.object(observer, 'ROOT', root), patch.object(observer, 'source_hashes', return_value={}), \
                    patch.object(observer, 'package_snapshot', side_effect=lambda p: snapshots[p]), \
                    patch.object(observer, 'metrics', return_value={'active': 0, 'promptRequests': 0}), \
                    patch.object(observer, 'adb', return_value='1'), patch.object(observer.time, 'sleep'), \
                    patch.object(observer.subprocess, 'Popen'), \
                    patch.object(observer, 'stop_recording', return_value={'signalSent': True, 'processExit': 0}), \
                    patch.object(observer.subprocess, 'run', side_effect=[subprocess.CompletedProcess([], 0, 'FAILURES!!!', ''), subprocess.CompletedProcess([], 0, 'pulled', '')]) as run:
                with self.assertRaisesRegex(AssertionError, 'do not replay uncertain sends'):
                    observer.run(folder, args)
            record = json.loads((folder / 'run-record.json').read_text())
            self.assertEqual(2, run.call_count)  # One instrumentation, one recording pull. No retry.
            self.assertEqual('failed', record['status'])
            self.assertEqual([], record['postconditionErrors'])
            self.assertEqual(record['fixtureBefore'], record['fixtureAfter'])
            self.assertEqual(record['productionBefore'], record['productionAfter'])
            self.assertTrue(record['recording']['signalSent'])
            self.assertTrue(record['sourceUnchanged'])


if __name__ == '__main__':
    unittest.main()
