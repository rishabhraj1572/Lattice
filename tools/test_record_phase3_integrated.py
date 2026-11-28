"""Mocked safety checks only: never contact a device or fixture."""
import argparse
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location('integrated', Path(__file__).with_name('record-phase3-integrated.py'))
runner = importlib.util.module_from_spec(SPEC); SPEC.loader.exec_module(runner)


class IntegratedSafetyTest(unittest.TestCase):
    def test_actual_model_setup_precedes_variant_control_and_draft(self):
        source = (runner.ROOT / 'benchmark/src/main/java/app/lattice/benchmark/Phase3IntegratedInteractionTest.kt').read_text()
        sequence = source[source.index('@Test fun integratedSequence()'):]
        self.assertLess(sequence.index('chooseModel("Fixture model",captureReadback = true)'), sequence.index('variantButton()'))
        self.assertLess(sequence.index('variantButton()'), sequence.index('field().text = draft'))
        self.assertIn('openModelSheet("Fixture model"); chooseModel(originalModel)', sequence)
        self.assertIn('fixture · 128k context', source)
        self.assertIn('bounds.height() >= 180 * density && bounds.height() >= device.displayHeight * .20f', source)
        self.assertNotIn('val originalModel = "Server default"', sequence)
        self.assertIn('val originalModel = openModelSheet()', sequence)
        self.assertEqual(20, len(runner.EXPECTED_STAGES))
        self.assertEqual(len(runner.EXPECTED_STAGES), len(set(runner.EXPECTED_STAGES)))

    def test_retained_draft_and_native_offsets_gate_all_navigation_and_replacement(self):
        source = (runner.ROOT / 'benchmark/src/main/java/app/lattice/benchmark/Phase3IntegratedInteractionTest.kt').read_text()
        sequence = source[source.index('@Test fun integratedSequence()'):]
        self.assertLess(sequence.index('editor().text?.toString() == expectedRetainedDraft'), sequence.index('capture("00-retained-editor-preflight"'))
        self.assertLess(sequence.index('capture("00-retained-editor-preflight"'), sequence.index('retained.textSelectionStart >= 0 && retained.textSelectionEnd >= 0'))
        self.assertLess(sequence.index('retained.textSelectionStart >= 0 && retained.textSelectionEnd >= 0'), sequence.index('verifyProfile()'))
        self.assertLess(sequence.index('Draft changed during navigation; do not replace it'), sequence.index('field().text = draft'))
        self.assertLess(sequence.index('exact draft focused editable and selection action advertised'), sequence.index('check(editor().performAction'))
        navigation = source[source.index('private fun verifyProfile()'):source.index('private fun openModelSheet')]
        self.assertNotIn('By.desc("New conversation"))?.click()', navigation)
        self.assertIn('Existing conversation requires a separate recovery plan', navigation)
        self.assertIn('if(captureReadback) capture("02b-model-readback"', source)

    def test_navigation_never_taps_settings_through_retained_ime(self):
        source = (runner.ROOT / 'benchmark/src/main/java/app/lattice/benchmark/Phase3IntegratedInteractionTest.kt').read_text()
        navigation = source[source.index('private fun verifyProfile()'):source.index('private fun openModelSheet')]
        self.assertLess(navigation.index('IME hidden before profile navigation'), navigation.index('settings.click()'))
        self.assertIn('settings.visibleBounds.bottom <= it', navigation)
        self.assertIn('App Settings obscured by IME', navigation)

    def test_one_effective_thoughtful_send(self):
        before = {'promptRequests': 30, 'promptsAccepted': 30, 'promptVariants': [''] * 30}
        after = {'promptRequests': 31, 'promptsAccepted': 31, 'promptVariants': [''] * 30 + ['thoughtful'], 'active': 0}
        runner.validate_single_send(before, after)
        for changed in [dict(after, promptRequests=32), dict(after, active=1), dict(after, pendingAcks=1),
                        dict(after, promptVariants=[''] * 31), dict(after, promptsAccepted=30)]:
            with self.assertRaises(AssertionError): runner.validate_single_send(before, changed)

    def test_no_setting_provisioning_install_reset_or_production_actions(self):
        source = Path(runner.__file__).read_text()
        for forbidden in ["'install'", "'force-stop'", "'clear'", "'settings', 'put'", '/test/config', '/test/reset']:
            self.assertNotIn(forbidden, source)
        self.assertIn('LOCK_EX | fcntl.LOCK_NB', source)
        self.assertIn('exist_ok=False', source)

    def test_failure_never_retries_and_reads_postconditions(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve(); folder = root / 'evidence'; folder.mkdir()
            target = root / 'target.apk'; target.write_bytes(b'target')
            observer = root / 'observer.apk'; observer.write_bytes(b'observer')
            args = argparse.Namespace(apk=target, observer_apk=observer, name='failure', expected_retained_draft='Synthetic integrated retained alpha beta')
            snapshots = {runner.safe.PRODUCTION: {'details': '', 'apkSha256': 'production'},
                         runner.safe.TARGET: {'details': '', 'apkSha256': runner.safe.sha(target)},
                         runner.safe.OBSERVER: {'details': '', 'apkSha256': runner.safe.sha(observer)}}
            settings = {'show_ime_with_hard_keyboard': '1', 'stylus_handwriting_enabled': '0', 'voice_recognition_service': 'unchanged'}
            with patch.object(runner, 'ROOT', root), patch.object(runner, 'BUILD1_TARGET', runner.safe.sha(target)), \
                    patch.object(runner.safe, 'source_hashes', return_value={}), \
                    patch.object(runner.safe, 'package_snapshot', side_effect=lambda p: snapshots[p]), \
                    patch.object(runner.safe, 'adb', side_effect=lambda *v: settings[v[-1]]), \
                    patch.object(runner.safe, 'metrics', return_value={'active': 0, 'promptRequests': 30}), \
                    patch.object(runner.time, 'sleep'), patch.object(runner.subprocess, 'Popen'), \
                    patch.object(runner.safe, 'stop_recording', return_value={'signalSent': True, 'processExit': 0}), \
                    patch.object(runner.subprocess, 'run', side_effect=[subprocess.CompletedProcess([], 0, 'FAILURES!!!', ''),
                                                                       subprocess.CompletedProcess([], 0, 'pulled', ''),
                                                                       subprocess.CompletedProcess([], 0, 'pulled', '')]) as run:
                with self.assertRaisesRegex(AssertionError, 'never replay uncertain sends'): runner.run(folder, args)
            self.assertEqual(3, run.call_count)  # One instrumentation, two evidence pulls; no replay.
            command = run.call_args_list[0].args[0]
            self.assertIn("'Synthetic integrated retained alpha beta'", command[-1])
            self.assertIn('expectedRetainedDraft', command[-1])
            record = json.loads((folder / 'run-record.json').read_text())
            self.assertEqual('failed', record['status']); self.assertEqual([], record['postconditionErrors'])
            self.assertTrue(record['sourceUnchanged']); self.assertEqual(record['settingsBefore'], record['settingsAfter'])
            self.assertEqual(record['productionBefore'], record['productionAfter'])

    def test_wrong_target_payload_stops_before_instrumentation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve(); folder = root / 'evidence'; folder.mkdir()
            apk = root / 'wrong.apk'; apk.write_bytes(b'wrong')
            with patch.object(runner, 'ROOT', root), patch.object(runner.safe, 'source_hashes', return_value={}), \
                    patch.object(runner.safe, 'capture_postconditions', return_value=[]), patch.object(runner.subprocess, 'run') as run:
                with self.assertRaisesRegex(AssertionError, 'immutable build-1'): runner.run(folder, argparse.Namespace(apk=apk, observer_apk=apk, name='wrong', expected_retained_draft=''))
            run.assert_not_called()

    def test_unknown_retained_draft_stops_before_device_work(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve(); folder = root / 'evidence'; folder.mkdir()
            apk = root / 'target.apk'; apk.write_bytes(b'target')
            with patch.object(runner, 'ROOT', root), patch.object(runner.safe, 'source_hashes', return_value={}), \
                    patch.object(runner.safe, 'capture_postconditions', return_value=[]), \
                    patch.object(runner.safe, 'package_snapshot') as snapshot, patch.object(runner.subprocess, 'run') as run:
                with self.assertRaisesRegex(AssertionError, 'explicitly expected synthetic'):
                    runner.run(folder, argparse.Namespace(apk=apk, observer_apk=apk, name='unknown', expected_retained_draft='Unrelated personal draft'))
            snapshot.assert_not_called(); run.assert_not_called()


if __name__ == '__main__': unittest.main()
