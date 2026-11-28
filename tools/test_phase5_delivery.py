import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

SPEC = importlib.util.spec_from_file_location('phase5_verify', Path(__file__).with_name('verify-phase5-delivery.py'))
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)


class Phase5ArchiveTest(unittest.TestCase):
    def test_phase5_scope_and_output(self):
        self.assertEqual(VERIFY.SCOPE, VERIFY.ROOT / 'docs/verification/phase5-0.6.0')
        self.assertEqual(VERIFY.PACKAGE.OUT, VERIFY.ROOT / 'delivery/phase5')

    def test_exact_content_and_wrapper_mode(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp).resolve()
            source = root / 'gradlew'
            source.write_text('wrapper')
            target = root / 'source.zip'
            with patch.object(VERIFY, 'ROOT', root), patch.object(VERIFY.PACKAGE, 'ROOT', root):
                VERIFY.PACKAGE.write_archive(target, {source})
                VERIFY.validate_archive(target, {source})
                source.write_text('changed')
                with self.assertRaises(AssertionError):
                    VERIFY.validate_archive(target, {source})

    def test_extra_paths_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp).resolve()
            target = root / 'source.zip'
            with zipfile.ZipFile(target, 'w') as archive:
                archive.writestr(f'{VERIFY.PACKAGE.PREFIX}/../outside', 'unexpected')
            with patch.object(VERIFY, 'ROOT', root), patch.object(VERIFY.PACKAGE, 'ROOT', root):
                with self.assertRaises(AssertionError):
                    VERIFY.validate_archive(target, set())


if __name__ == '__main__':
    unittest.main()
