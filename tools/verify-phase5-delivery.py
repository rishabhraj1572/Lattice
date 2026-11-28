#!/usr/bin/env python3
"""Exact-content Phase 5 verification, without credentials or device mutations.

--snapshot freezes non-documentation sources after the final build/test edits.
Default validation is append-only and writes the standalone validation receipt.
"""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import zipfile

SPEC = importlib.util.spec_from_file_location('phase5_package', Path(__file__).with_name('package-delivery.py'))
PACKAGE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PACKAGE)
ROOT = PACKAGE.ROOT
SCOPE = PACKAGE.evidence_root(PACKAGE.VERSION)
FROZEN_SNAPSHOT_SHA256 = 'a691635d5060fa98ce324117f85841a0897bc3796ff80b45add48d8dc0df26aa'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def files():
    result = {ROOT / name for name in PACKAGE.ROOT_FILES}
    for folder in PACKAGE.SOURCE_DIRS:
        result.update(p for p in (ROOT / folder).rglob('*') if p.is_file() and PACKAGE.admitted(p))
    return result


def historical():
    expected = json.loads((SCOPE / 'safety/before-fingerprints.json').read_text())['historicalDeliveries']
    assert len(expected) == 29, 'Expected captured historical delivery inventory'
    for name, digest in expected.items():
        assert sha(ROOT / name) == digest, 'Historical delivery changed: ' + name
    return expected


def snapshot():
    assert PACKAGE.VERSION == '0.6.0'
    path = SCOPE / 'packaging/build-inputs.json'
    assert not path.exists(), 'Refusing to replace the frozen source inputs'
    entries = [{'path': str(p.relative_to(ROOT)), 'sha256': sha(p)} for p in sorted(files())
               if not p.is_relative_to(ROOT / 'docs')]
    value = {'version': PACKAGE.VERSION, 'files': entries, 'historicalDeliveries': historical()}
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n')
    return {'snapshot': str(path.relative_to(ROOT)), 'nonDocumentationInputs': len(entries)}


def validate_archive(path, expected):
    with zipfile.ZipFile(path) as archive:
        assert archive.testzip() is None
        names = archive.namelist()
        assert len(names) == len(set(names)), 'Duplicate archive entry'
        assert set(names) == {f'{PACKAGE.PREFIX}/{p.relative_to(ROOT)}' for p in expected}, 'Archive membership differs'
        for info in archive.infolist():
            relative = Path(info.filename).relative_to(PACKAGE.PREFIX)
            assert not relative.is_absolute() and '..' not in relative.parts
            source = ROOT / relative
            assert PACKAGE.admitted(source)
            assert (info.external_attr >> 16) & 0o170000 != 0o120000
            assert archive.read(info) == source.read_bytes(), str(relative)
        wrapper = f'{PACKAGE.PREFIX}/gradlew'
        if wrapper in names:
            assert archive.getinfo(wrapper).external_attr >> 16 & 0o777 == 0o755


def validate_frozen_inputs(current):
    path = SCOPE / 'packaging/build-inputs.json'
    assert sha(path) == FROZEN_SNAPSHOT_SHA256, 'Original input snapshot changed'
    frozen = json.loads(path.read_text())
    expected = {row['path']: row['sha256'] for row in frozen['files']}
    actual = {str(p.relative_to(ROOT)): sha(p) for p in current if not p.is_relative_to(ROOT / 'docs')}
    assert len(expected) == 173 and actual.keys() == expected.keys(), 'Frozen input membership changed'
    amendment = json.loads((SCOPE / 'packaging/verifier-amendment.json').read_text())
    assert amendment['originalSnapshotSha256'] == FROZEN_SNAPSHOT_SHA256
    assert amendment['version'] == PACKAGE.VERSION
    assert len(amendment['changes']) == 1, 'Only the delivery verifier may be amended'
    change = amendment['changes'][0]
    name = 'tools/verify-phase5-delivery.py'
    assert change['path'] == name and change['beforeSha256'] == expected[name]
    assert change['afterSha256'] == actual[name] != expected[name]
    assert {p for p in expected if expected[p] != actual[p]} == {name}, 'Unexpected post-freeze edit'
    assert frozen['historicalDeliveries'] == historical()
    return {'originalInputSnapshotUnchanged': True, 'frozenNonDocumentationInputsUnchanged': False,
            'frozenInputCount': len(expected), 'unchangedFrozenInputs': len(expected) - 1,
            'documentedPackagingOnlyAmendments': 1, 'appAndBuildInputsUnchanged': True,
            'amendment': 'packaging/verifier-amendment.json'}


def validate_final_witness(witness, smoke, reconciliation, release_sha):
    assert witness['kind'] == 'in-place-installed-state-witness' and witness['runner'] == 'android-sdk-only'
    assert witness['stage'] == 'after' and witness['versionName'] == '0.6.0'
    assert witness['uid'] == 10221 and witness['versionCode'] == 6
    checks = ('sameUid', 'sameFirstInstallTime', 'preferencesByteIdentical', 'preparedFilesByteIdentical')
    assert all(type(witness[key]) is bool for key in (*checks, 'passed'))
    assert witness['passed'] == all(witness[key] for key in checks), 'Inconsistent preservation outcome'
    assert witness['sameUid'] and witness['sameFirstInstallTime'] and witness['preparedFileCount'] == 0
    assert witness['credentialsExported'] is False and witness['serverMutations'] == 0
    assert reconciliation['releaseSha256'] == smoke['releaseSha256'] == release_sha
    assert reconciliation['installedMatchesFinalBuild'] and reconciliation['inPlaceInstallSuccess']
    assert reconciliation['privateSnapshotExported'] is False and reconciliation['dispatchReplayed'] is False
    assert reconciliation['freshWitness'] == 'after-sdk-rebuild17.json'
    assert reconciliation['passed'] is witness['passed']
    assert smoke['stateWitness'] == 'safety/after-sdk-rebuild17.json'
    assert smoke['stateWitnessPassed'] is witness['passed']
    assert smoke['preferencesMatchOriginalCapture'] is witness['preferencesByteIdentical']
    assert smoke['promptsSubmitted'] == reconciliation['promptsSubmitted'] == 0
    assert smoke['credentialsExported'] is False and smoke['connectionSettingsChangedDuringSmoke'] is False
    return witness['passed']


def verify():
    assert PACKAGE.VERSION == '0.6.0'
    out = PACKAGE.OUT
    target = out / f'{PACKAGE.PREFIX}-validation.json'
    assert not target.exists(), 'Refusing to replace an existing validation receipt'
    manifest = json.loads((out / f'{PACKAGE.PREFIX}-manifest.json').read_text())
    expected = {f'{PACKAGE.PREFIX}-{kind}.{ext}' for kind, ext in (
        ('release', 'apk'), ('debug', 'apk'), ('source', 'zip'), ('evidence', 'zip'), ('release-mapping', 'txt'))}
    assert manifest['version'] == PACKAGE.VERSION
    assert manifest['evidenceScope'] == str(SCOPE.relative_to(ROOT))
    assert len(manifest['artifacts']) == len(expected)
    assert {row['file'] for row in manifest['artifacts']} == expected
    sums = dict(line.split('  ', 1)[::-1] for line in (out / f'{PACKAGE.PREFIX}-SHA256SUMS.txt').read_text().splitlines())
    assert set(sums) == expected
    current = files()
    for row in manifest['artifacts']:
        path = out / row['file']
        assert path.stat().st_size == row['bytes']
        assert sha(path) == row['sha256'] == sums[path.name]
        if path.name.endswith('-source.zip'):
            validate_archive(path, current)
        elif path.name.endswith('-evidence.zip'):
            validate_archive(path, {p for p in current if p.is_relative_to(SCOPE)})
        elif path.suffix == '.apk':
            variant = 'release' if path.name.endswith('-release.apk') else 'debug'
            build = ROOT / f'app/build/outputs/apk/{variant}/app-{variant}.apk'
            assert path.read_bytes() == build.read_bytes()
            PACKAGE.assert_current_build(build, variant)
        else:
            assert path.read_bytes() == (ROOT / 'app/build/outputs/mapping/release/mapping.txt').read_bytes()
        if path.suffix in ('.zip', '.apk'):
            with zipfile.ZipFile(path) as archive:
                for name in archive.namelist():
                    assert not re.search(rb'-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----', archive.read(name))
    assert manifest['sourceFileCount'] == len(current)
    input_status = validate_frozen_inputs(current)
    inspection = json.loads((SCOPE / 'release/apk-inspection.json').read_text())
    for row in inspection['apks']:
        assert sums[f'{PACKAGE.PREFIX}-{row["variant"]}.apk'] == row['sha256']
    smoke = json.loads((SCOPE / 'release/smoke.json').read_text())
    assert smoke['releaseSha256'] == sums[f'{PACKAGE.PREFIX}-release.apk']
    assert smoke['optimizedReleaseLaunched'] and smoke['settingsConnectedStatus'] and smoke['myOpenworkProfileVisible']
    # The first witness remains as historical evidence. The final forced-rebuild
    # witness is checked separately and is allowed to fail honestly; packaging
    # must never turn a preservation failure into a pass.
    witness = json.loads((SCOPE / 'safety/after-sdk-rebuild17.json').read_text())
    reconciliation = json.loads((SCOPE / 'safety/reconciliation-rebuild17.json').read_text())
    final_witness_passed = validate_final_witness(witness, smoke, reconciliation, sums[f'{PACKAGE.PREFIX}-release.apk'])
    result = {'result': 'passed', 'version': PACKAGE.VERSION, 'sourceEntries': len(current),
              'resultScope': 'Package integrity only, not product acceptance or state preservation',
              'evidenceEntries': sum(p.is_relative_to(SCOPE) for p in current),
              'exactContentMembershipCrcAndChecksums': True, 'builtApksAndMappingMatch': True,
              **input_status, 'historicalDeliveriesUnchanged': 29,
              'optimizedReleaseUiConnectionVerified': True, 'finalPreservationWitnessPassed': final_witness_passed,
              'privateKeyBlockMatches': 0,
              'credentialsReadOrExportedByPackaging': False,
              'acceptance': 'engineering preview; unresolved acceptance is documented',
              'limitations': ['No extracted-source rebuild', 'No matched cross-client latency acceptance',
                              'No proof of true server ephemerality', 'Attachment preservation count was zero',
                              'Final forced-rebuild preservation witness did not retain preferences byte-identically'],
              'artifacts': manifest['artifacts']}
    target.write_text(json.dumps(result, indent=2) + '\n')
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--snapshot', action='store_true')
    args = parser.parse_args()
    print(json.dumps(snapshot() if args.snapshot else verify(), indent=2))
