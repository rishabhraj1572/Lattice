import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

SPEC = importlib.util.spec_from_file_location('phase4_delivery', Path(__file__).with_name('verify-phase4-delivery.py'))
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)


class CurrentArchiveTest(unittest.TestCase):
    def test_exact_archive_and_executable(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            (root / 'gradlew').write_text('test wrapper')
            archive = root / 'test.zip'
            with patch.object(VERIFY, 'ROOT', root), patch.object(VERIFY.PACKAGE, 'ROOT', root):
                VERIFY.PACKAGE.write_archive(archive, {root / 'gradlew'})
                VERIFY.validate_archive(archive, {root / 'gradlew'})
                (root / 'gradlew').write_text('changed')
                with self.assertRaises(AssertionError):
                    VERIFY.validate_archive(archive, {root / 'gradlew'})

    def test_extra_path_and_duplicate_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            archive = root / 'test.zip'
            with patch.object(VERIFY, 'ROOT', root), patch.object(VERIFY.PACKAGE, 'ROOT', root):
                with zipfile.ZipFile(archive, 'w') as stream:
                    stream.writestr(f'{VERIFY.PACKAGE.PREFIX}/../outside', 'unsafe')
                with self.assertRaises(AssertionError):
                    VERIFY.validate_archive(archive, set())

    def test_current_scope_is_phase4(self):
        self.assertEqual(VERIFY.SCOPE, VERIFY.ROOT / 'docs/verification/phase4-0.5.0')


if __name__ == '__main__':
    unittest.main()
