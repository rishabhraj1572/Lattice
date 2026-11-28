#!/usr/bin/env python3
"""Offline checks for the delivery allowlist; no engine or credentials required."""
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('package_delivery', Path(__file__).with_name('package-delivery.py'))
package = importlib.util.module_from_spec(spec)
spec.loader.exec_module(package)


class PackagingTest(unittest.TestCase):
    def test_current_evidence_is_not_historical_revision(self):
        self.assertEqual(package.evidence_root('0.2.0'), package.ROOT / 'docs/verification/revision')
        self.assertEqual(package.evidence_root('0.3.0'), package.ROOT / 'docs/verification/redesign-0.3.0')
        self.assertEqual(package.evidence_root('0.5.0'), package.ROOT / 'docs/verification/phase4-0.5.0')
        self.assertEqual(package.evidence_root('0.6.0'), package.ROOT / 'docs/verification/phase5-0.6.0')
        self.assertEqual(package.evidence_root('0.8.0'), package.ROOT / 'docs/verification/phase8-0.8.0')
        self.assertEqual(package.evidence_root('0.9.0'), package.ROOT / 'docs/verification/phase9-0.9.0')
        self.assertEqual(package.evidence_root('1.0'), package.ROOT / 'docs/verification/release-1.0')

    def test_phase5_delivery_is_separate_from_phase4(self):
        self.assertEqual(package.delivery_directory('0.5.0'), package.ROOT / 'delivery')
        self.assertEqual(package.delivery_directory('0.6.0'), package.ROOT / 'delivery/phase5')
        self.assertEqual(package.delivery_directory('0.7.0'), package.ROOT / 'delivery/phase7')
        self.assertEqual(package.delivery_directory('0.8.0'), package.ROOT / 'delivery/phase8')
        self.assertEqual(package.delivery_directory('0.9.0'), package.ROOT / 'delivery/phase9')
        self.assertEqual(package.delivery_directory('1.0'), package.ROOT / 'delivery/1.0')

    def test_existing_delivery_is_never_overwritten(self):
        with tempfile.TemporaryDirectory(dir=package.ROOT / '.test-runtime') as tmp:
            root = Path(tmp)
            published = root / f'{package.PREFIX}-release.apk'
            published.write_bytes(b'historical seal')
            with patch.object(package, 'OUT', root):
                with self.assertRaisesRegex(AssertionError, 'refusing overwrite'):
                    package.main()
            self.assertEqual(published.read_bytes(), b'historical seal')

    def test_stale_same_version_apk_is_rejected(self):
        import os
        with tempfile.TemporaryDirectory(dir=package.ROOT / '.test-runtime') as tmp:
            source, apk = Path(tmp) / 'source.kt', Path(tmp) / 'app.apk'
            source.write_text('newer'); apk.write_bytes(b'older')
            os.utime(apk, ns=(1_000_000_000, 1_000_000_000))
            os.utime(source, ns=(2_000_000_000, 2_000_000_000))
            with patch.object(package, 'product_inputs', return_value={source}):
                with self.assertRaisesRegex(AssertionError, 'newer input'):
                    package.assert_current_build(apk)
                os.utime(apk, ns=(3_000_000_000, 3_000_000_000))
                package.assert_current_build(apk)

    def test_private_runtime_and_binary_files_are_excluded(self):
        for name in ('.signing/key.jks', '.test-runtime/auth.json', '.research/dump.txt',
                     'app/build/outputs/x.apk', 'docs/accidental.apk', 'docs/accidental.APK',
                     'tools/.env.local', 'docs/key.pem', 'docs/session.db', 'local.properties'):
            with self.subTest(name=name):
                self.assertFalse(package.admitted(package.ROOT / name))

    def test_debug_ignores_only_release_profile_for_staleness(self):
        profile = package.ROOT / 'app/src/main/baseline-prof.txt'
        source = package.ROOT / 'app/src/main/java/app/lattice/ui/LatticeApp.kt'
        all_inputs = package.product_inputs()
        self.assertIn(profile, all_inputs)
        self.assertEqual(package.product_inputs('debug'), all_inputs - {profile})
        self.assertEqual(package.product_inputs('release'), all_inputs)
        self.assertIn(source, package.product_inputs('debug'))

    def test_variant_is_passed_to_staleness_inputs(self):
        with patch.object(package, 'product_inputs', return_value={package.ROOT / 'README.md'}) as inputs:
            package.assert_current_build(package.ROOT / 'README.md', 'release')
            inputs.assert_called_once_with('release')

    def test_required_sources_and_public_evidence_are_admitted(self):
        for name in ('gradlew', 'gradle/wrapper/gradle-wrapper.jar',
                     'app/src/main/AndroidManifest.xml', 'app/src/main/baseline-prof.txt',
                     'docs/verification/revision/PLATFORM.md'):
            with self.subTest(name=name):
                self.assertTrue(package.admitted(package.ROOT / name))

    def test_small_archive_is_deterministic_and_contains_only_requested_source(self):
        files = {package.ROOT / 'README.md', package.ROOT / 'gradlew'}
        with tempfile.TemporaryDirectory(dir=package.ROOT / '.test-runtime') as tmp:
            one, two = Path(tmp) / 'one.zip', Path(tmp) / 'two.zip'
            package.write_archive(one, files)
            package.write_archive(two, files)
            self.assertEqual(one.read_bytes(), two.read_bytes())
            with zipfile.ZipFile(one) as archive:
                self.assertEqual(len(archive.namelist()), 2)
                self.assertEqual(archive.getinfo(package.PREFIX + '/gradlew').external_attr >> 16 & 0o777, 0o755)


if __name__ == '__main__':
    unittest.main()
