#!/usr/bin/env python3
"""Independently verify sealed 0.9.0 archives, evidence, APKs and historical files.

Uses its own allowlist rather than importing the packager. Never installs,
launches the main app, or reads private profiles, credentials or databases.
Writes a post-package runtime receipt outside the immutable source/evidence.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parent.parent
PREFIX = 'lattice-0.9.0'
SCOPE = Path('docs/verification/phase9-0.9.0')
DELIVERY = ROOT / 'delivery/phase9'
ROOT_FILES = {'.gitignore', 'README.md', 'TASKS.md', 'build.gradle.kts',
              'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat',
              'app/build.gradle.kts', 'app/proguard-rules.pro', 'benchmark/build.gradle.kts'}
SOURCE_DIRS = ('app/src', 'app/schemas', 'benchmark/src', 'gradle', 'docs', 'tools')
FORBIDDEN_PARTS = {'__pycache__', '.DS_Store', 'build', '.gradle', '.signing',
                   '.test-runtime', '.research', '.tools', 'delivery'}
FORBIDDEN_SUFFIXES = {'.apk', '.aab', '.jks', '.keystore', '.pyc', '.pem', '.key',
                      '.p12', '.pfx', '.log', '.hprof', '.heapdump', '.db', '.sqlite'}
PRIVATE_KEY = rb'-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----'


def sha(data):
    return hashlib.sha256(data).hexdigest()


def admitted(path):
    return (not path.is_symlink()
            and not any(p.is_symlink() for p in path.parents if p != ROOT.parent)
            and not set(path.relative_to(ROOT).parts) & FORBIDDEN_PARTS
            and path.suffix.lower() not in FORBIDDEN_SUFFIXES
            and not path.name.startswith('.env')
            and path.name not in {'local.properties', 'signing.properties'})


def verify_apk(path, expected):
    sdk = Path(os.environ.get('ANDROID_HOME', str(Path.home() / 'Library/Android/sdk')))
    build_tools = sdk / 'build-tools/36.0.0'
    def run(*command):
        return subprocess.check_output(command, text=True, timeout=120)
    signature = run(str(build_tools / 'apksigner'), 'verify', '--verbose', '--print-certs', str(path))
    run(str(build_tools / 'zipalign'), '-c', '-P', '16', '4', str(path))
    badging = run(str(build_tools / 'aapt'), 'dump', 'badging', str(path))
    package = re.search(r"package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging)
    assert package[1] == expected['applicationId']
    assert (int(package[2]) if package[2] else None) == expected['versionCode']
    assert package[3] == expected['versionName']
    assert ('application-debuggable' in badging) == expected['debuggable']
    assert re.search(r'Signer #1 certificate SHA-256 digest: ([a-f0-9]+)', signature)[1] == expected['certificateSha256']
    assert sha(path.read_bytes()) == expected['sha256'] and path.stat().st_size == expected['bytes']
    with zipfile.ZipFile(path) as archive:
        assets = {name: archive.getinfo(name).file_size for name in archive.namelist()
                  if name in ('assets/dexopt/baseline.prof', 'assets/dexopt/baseline.profm')}
        assert assets == expected['baselineAssets']
    assert expected['signatureVerified'] and expected['alignment16KiBVerified']


def main():
    manifest = json.loads((DELIVERY / f'{PREFIX}-manifest.json').read_text())
    lines = (DELIVERY / f'{PREFIX}-SHA256SUMS.txt').read_text().splitlines()
    checksums = dict(line.split('  ', 1)[::-1] for line in lines)
    kinds = ('debug.apk', 'release.apk', 'release-mapping.txt', 'source.zip',
             'evidence.zip', 'release-notes.md', 'validation.json')
    assert manifest['version'] == '0.9.0' and manifest['evidenceScope'] == str(SCOPE)
    assert len(lines) == len(checksums) == len(manifest['artifacts']) == len(kinds)
    assert set(checksums) == {a['file'] for a in manifest['artifacts']} == {f'{PREFIX}-{k}' for k in kinds}
    files = set(ROOT_FILES)
    for folder in SOURCE_DIRS:
        files.update(str(p.relative_to(ROOT)) for p in (ROOT / folder).rglob('*') if p.is_file() and admitted(p))
    memberships = {}
    for artifact in manifest['artifacts']:
        path = DELIVERY / artifact['file']
        data = path.read_bytes()
        assert len(data) == artifact['bytes'] and sha(data) == artifact['sha256'] == checksums[path.name]
        if path.suffix not in ('.zip', '.apk'):
            assert not re.search(PRIVATE_KEY, data)
            continue
        with zipfile.ZipFile(path) as archive:
            assert archive.testzip() is None
            names = set(archive.namelist())
            assert len(names) == len(archive.namelist())
            kind = 'source' if path.name.endswith('-source.zip') else 'evidence' if path.name.endswith('-evidence.zip') else 'apk'
            for info in archive.infolist():
                content = archive.read(info)
                assert not re.search(PRIVATE_KEY, content)
                if kind == 'apk':
                    continue
                relative = Path(info.filename).relative_to(PREFIX)
                assert '..' not in relative.parts and not relative.is_absolute()
                assert admitted(ROOT / relative)
                assert (info.external_attr >> 16) & 0o170000 != 0o120000
                assert sha(content) == sha((ROOT / relative).read_bytes()), str(relative)
                if kind == 'evidence':
                    assert relative.is_relative_to(SCOPE)
            if kind in ('source', 'evidence'):
                expected = {f'{PREFIX}/{p}' for p in files if kind == 'source' or Path(p).is_relative_to(SCOPE)}
                assert names == expected
                memberships[kind] = names
            if kind == 'source':
                assert archive.getinfo(f'{PREFIX}/gradlew').external_attr >> 16 & 0o777 == 0o755
    assert memberships['evidence'] <= memberships['source']
    assert manifest['sourceFileCount'] == len(memberships['source'])
    validation = json.loads((ROOT / SCOPE / 'validation.json').read_text())
    assert (DELIVERY / f'{PREFIX}-validation.json').read_bytes() == (ROOT / SCOPE / 'validation.json').read_bytes()
    assert (DELIVERY / f'{PREFIX}-release-notes.md').read_bytes() == (ROOT / 'docs/RELEASE_0.9.0.md').read_bytes()
    assert validation['result'] == 'passed-with-stated-limitations' and validation['versionCode'] == 9
    device = validation['deviceTests']['full']
    assert device == json.loads((ROOT / SCOPE / 'tests/full-device.json').read_text())
    assert device['passed'] and device['tests'] == 45 and device['failures'] == device['skipped'] == 0
    assert device['allHistoricalDeliveriesUnchanged'] and device['historicalDeliveryFileCount'] == 58
    assert not device['productionPackageInstalledOrLaunched'] and not device['uninstallOrDataClear']
    for relative, digest in device['apkSha256'].items():
        assert sha((ROOT / relative).read_bytes()) == digest, relative
    for variant in ('debug', 'release'):
        tests = validation['unitTests'][variant]
        assert tests['tests'] == 225 and tests['passed'] == 213 and tests['skipped'] == 12
        assert tests['failures'] == tests['errors'] == validation['lint'][variant]['fatalOrError'] == 0
        suites = [ET.parse(path).getroot() for path in (ROOT / f'app/build/test-results/test{variant.title()}UnitTest').glob('TEST-*.xml')]
        assert tests['suites'] == len(suites)
        for key in ('tests', 'failures', 'errors', 'skipped'):
            assert tests[key] == sum(int(suite.attrib.get(key, 0)) for suite in suites)
        assert checksums[f'{PREFIX}-{variant}.apk'] == validation['apks'][variant]['sha256']
        assert checksums[f'{PREFIX}-{variant}.apk'] == sha((ROOT / f'app/build/outputs/apk/{variant}/app-{variant}.apk').read_bytes())
        verify_apk(DELIVERY / f'{PREFIX}-{variant}.apk', validation['apks'][variant])
    verify_apk(ROOT / validation['androidTestApk']['path'], validation['androidTestApk'])
    assert sha((DELIVERY / f'{PREFIX}-release-mapping.txt').read_bytes()) == sha((ROOT / 'app/build/outputs/mapping/release/mapping.txt').read_bytes())
    release = validation['apks']['release']
    assert not release['debuggable'] and release['versionCode'] == 9 and release['versionName'] == '0.9.0'
    assert release['certificateSha256'] == 'd31a9c12187e0ab6aa7e6554f5f2ec9e9fbb6ce36028608afd9c2822d5084e91'
    assert all(release['baselineAssets'].get(name, 0) > 0 for name in ('assets/dexopt/baseline.prof', 'assets/dexopt/baseline.profm'))
    inputs = json.loads((ROOT / SCOPE / 'packaging/build-inputs.json').read_text())
    expected_inputs = {p for p in files if not Path(p).is_relative_to('docs') and p not in ('README.md', 'TASKS.md')}
    assert {entry['path'] for entry in inputs['files']} == expected_inputs
    assert len(inputs['files']) == len(expected_inputs)
    for entry in inputs['files']:
        content = (ROOT / entry['path']).read_bytes()
        assert len(content) == entry['bytes'] and sha(content) == entry['sha256'], entry['path']
    aggregate = sha(json.dumps(inputs['files'], sort_keys=True, separators=(',', ':')).encode())
    assert aggregate == inputs['aggregateSha256'] == validation['buildInputsSha256']
    historical = json.loads((ROOT / SCOPE / 'packaging/historical-delivery-sha256.json').read_text())
    assert len(historical) == 58
    for name, digest in historical.items():
        assert sha((ROOT / name).read_bytes()) == digest, name
    assert historical == json.loads((ROOT / '.test-runtime/phase9-before.json').read_text())['historicalDeliverySha256']
    result = {
        'result': 'passed', 'version': '0.9.0',
        'sourceEntries': len(memberships['source']), 'currentEvidenceEntries': len(memberships['evidence']),
        'screenshots': sum(n.endswith('.png') for n in memberships['evidence']),
        'exactArchiveContentsMembershipAndCrc': True, 'artifactChecksumsAndTestedApksMatch': True,
        'apkSignaturesMetadataAnd16KiBAlignmentRechecked': True,
        'sourceInputsUnchanged': True, 'historicalDeliveryFilesUnchanged': len(historical),
        'privateKeyBlockMatches': 0, 'productionCredentialScanPerformed': False,
        'buildInputsSha256': aggregate, 'artifacts': manifest['artifacts'],
    }
    (ROOT / '.test-runtime/phase9-final-archive-validation.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    main()
