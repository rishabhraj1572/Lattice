#!/usr/bin/env python3
"""Verify current Phase 4 archives against exact source, tested APKs and old seals.

No device operations, credential reads, test replays or builds. --snapshot freezes
non-documentation inputs and pre-existing deliveries before packaging.
"""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import zipfile

SPEC = importlib.util.spec_from_file_location('package_delivery', Path(__file__).with_name('package-delivery.py'))
PACKAGE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PACKAGE)
ROOT = PACKAGE.ROOT
# This is a historical verifier, not an alias for the current release's evidence.
SCOPE = PACKAGE.evidence_root('0.5.0')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def files():
    result = {ROOT / name for name in PACKAGE.ROOT_FILES}
    for folder in PACKAGE.SOURCE_DIRS:
        result.update(p for p in (ROOT / folder).rglob('*') if p.is_file() and PACKAGE.admitted(p))
    return result


def verify_seals():
    checks = []
    for seal in sorted((ROOT / 'docs/verification/phase3-0.4.0').rglob('SHA256.json')):
        entries = json.loads(seal.read_text())
        for name, digest in entries.items():
            assert sha((seal.parent / name).read_bytes()) == digest, str(seal.parent / name)
        checks.append({'seal': str(seal.relative_to(ROOT)), 'entries': len(entries), 'sha256': sha(seal.read_bytes())})
    assert checks, 'Historical seals missing'
    return checks


def snapshot():
    assert PACKAGE.VERSION == '0.5.0', 'This verifier records Phase 4 only'
    out = SCOPE / 'packaging'
    out.mkdir(parents=True, exist_ok=True)
    records = [{'path': str(p.relative_to(ROOT)), 'sha256': sha(p.read_bytes())}
               for p in sorted(files()) if not p.is_relative_to(ROOT / 'docs')]
    historical = {p.name: sha(p.read_bytes()) for p in sorted((ROOT / 'delivery').glob('*'))
                  if p.is_file() and not p.name.startswith(PACKAGE.PREFIX + '-')}
    document = {'version': PACKAGE.VERSION, 'files': records,
                'aggregateSha256': sha(json.dumps(records, sort_keys=True).encode()),
                'historicalDelivery': historical, 'phase3Seals': verify_seals()}
    path = out / 'build-inputs.json'
    assert not path.exists(), 'Refuse to replace an existing input freeze'
    path.write_text(json.dumps(document, indent=2) + '\n')
    return {'snapshot': str(path.relative_to(ROOT)), 'inputs': len(records), 'historicalArtifacts': len(historical)}


def validate_archive(path, expected):
    with zipfile.ZipFile(path) as archive:
        assert archive.testzip() is None
        assert len(archive.namelist()) == len(set(archive.namelist())), 'Duplicate archive entry'
        assert set(archive.namelist()) == {f'{PACKAGE.PREFIX}/{p.relative_to(ROOT)}' for p in expected}, 'Archive membership differs'
        for info in archive.infolist():
            relative = Path(info.filename).relative_to(PACKAGE.PREFIX)
            assert not relative.is_absolute() and '..' not in relative.parts
            source = ROOT / relative
            assert PACKAGE.admitted(source)
            assert (info.external_attr >> 16) & 0o170000 != 0o120000
            assert archive.read(info) == source.read_bytes(), str(relative)
        executable = f'{PACKAGE.PREFIX}/gradlew'
        if executable in archive.namelist():
            assert archive.getinfo(executable).external_attr >> 16 & 0o777 == 0o755


def verify():
    assert PACKAGE.VERSION == '0.5.0', 'This verifier records Phase 4 only'
    delivery = ROOT / 'delivery'
    manifest = json.loads((delivery / f'{PACKAGE.PREFIX}-manifest.json').read_text())
    assert manifest['version'] == PACKAGE.VERSION
    assert manifest['evidenceScope'] == str(SCOPE.relative_to(ROOT))
    entries = manifest['artifacts']
    expected_names = {f'{PACKAGE.PREFIX}-{kind}.{extension}' for kind, extension in (
        ('debug', 'apk'), ('release', 'apk'), ('release-mapping', 'txt'), ('source', 'zip'), ('evidence', 'zip'))}
    assert {x['file'] for x in entries} == expected_names and len(entries) == len(expected_names)
    sums = dict(line.split('  ', 1)[::-1] for line in (delivery / f'{PACKAGE.PREFIX}-SHA256SUMS.txt').read_text().splitlines())
    assert set(sums) == expected_names
    current = files()
    for entry in entries:
        path = delivery / entry['file']
        assert path.stat().st_size == entry['bytes']
        assert sha(path.read_bytes()) == entry['sha256'] == sums[path.name]
        if path.name.endswith('-source.zip'):
            validate_archive(path, current)
        elif path.name.endswith('-evidence.zip'):
            validate_archive(path, {p for p in current if p.is_relative_to(SCOPE)})
        elif path.suffix == '.apk':
            variant = 'release' if path.name.endswith('-release.apk') else 'debug'
            build = ROOT / f'app/build/outputs/apk/{variant}/app-{variant}.apk'
            assert path.read_bytes() == build.read_bytes(), 'Delivered APK differs from tested build'
            PACKAGE.assert_current_build(build, variant)
        else:
            assert path.read_bytes() == (ROOT / 'app/build/outputs/mapping/release/mapping.txt').read_bytes()
        if path.suffix in ('.zip', '.apk'):
            with zipfile.ZipFile(path) as archive:
                for name in archive.namelist():
                    assert not re.search(rb'-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----', archive.read(name)), 'Private key block found'
    assert manifest['sourceFileCount'] == len(current)
    frozen = json.loads((SCOPE / 'packaging/build-inputs.json').read_text())
    assert frozen['version'] == PACKAGE.VERSION
    for entry in frozen['files']:
        assert sha((ROOT / entry['path']).read_bytes()) == entry['sha256'], entry['path']
    assert sha(json.dumps(frozen['files'], sort_keys=True).encode()) == frozen['aggregateSha256']
    for name, digest in frozen['historicalDelivery'].items():
        assert sha((delivery / name).read_bytes()) == digest, name
    assert verify_seals() == frozen['phase3Seals']
    inspection = json.loads((SCOPE / 'release/apk-inspection.json').read_text())
    for apk in inspection['apks']:
        assert sha((delivery / f'{PACKAGE.PREFIX}-{apk["variant"]}.apk').read_bytes()) == apk['sha256']
    smoke = json.loads((SCOPE / 'release/smoke.json').read_text())
    assert smoke['releaseSha256'] == sums[f'{PACKAGE.PREFIX}-release.apk'] and smoke['launchVerified']
    result = {'result': 'passed', 'version': PACKAGE.VERSION, 'sourceEntries': len(current),
              'currentEvidenceEntries': sum(p.is_relative_to(SCOPE) for p in current),
              'archiveCrcExactContentMembershipAndChecksums': True,
              'testedApksAndMappingMatch': True, 'nonDocumentationInputsUnchanged': True,
              'phase3SealsUnchanged': len(frozen['phase3Seals']),
              'historicalDeliveriesUnchanged': len(frozen['historicalDelivery']),
              'privateKeyBlockMatches': 0,
              'knownPrivateValueScanPerformed': False,
              'limitation': 'Allowlisted source and key-block scan; no credentials read and no extracted-source rebuild claimed.',
              'artifacts': entries}
    out = ROOT / '.test-runtime/phase4-before-1/final-archive-validation.json'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(result, indent=2) + '\n')
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--snapshot', action='store_true')
    args = parser.parse_args()
    print(json.dumps(snapshot() if args.snapshot else verify(), indent=2))
