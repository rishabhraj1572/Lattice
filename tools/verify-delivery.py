#!/usr/bin/env python3
"""Independently verify exact archives, tested APKs, hashes and exclusions.

Optional private inputs stay in memory; only match counts are reported.
The receipt is written outside the archives to avoid a self-hash cycle.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import urllib.parse
import zipfile


ROOT = Path(__file__).resolve().parent.parent
ROOT_FILES = {'.gitignore', 'README.md', 'TASKS.md', 'build.gradle.kts',
              'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat',
              'app/build.gradle.kts', 'app/proguard-rules.pro', 'benchmark/build.gradle.kts'}
SOURCE_DIRS = ('app/src', 'app/schemas', 'benchmark/src', 'gradle', 'docs', 'tools')
FORBIDDEN_PARTS = {'__pycache__', '.DS_Store', 'build', '.gradle', '.signing',
                   '.test-runtime', '.research', '.tools', 'delivery'}
FORBIDDEN_SUFFIXES = {'.apk', '.aab', '.jks', '.keystore', '.pyc', '.pem', '.key',
                      '.p12', '.pfx', '.log', '.hprof', '.heapdump', '.db', '.sqlite'}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def admitted(path):
    relative = path.relative_to(ROOT)
    return (not path.is_symlink()
            and not any(parent.is_symlink() for parent in path.parents if parent != ROOT.parent)
            and not set(relative.parts) & FORBIDDEN_PARTS
            and path.suffix.lower() not in FORBIDDEN_SUFFIXES
            and not path.name.startswith('.env')
            and path.name not in {'local.properties', 'signing.properties'})


def private_needles(json_paths, text_paths):
    values = []

    def visit(value, keys=()):
        if isinstance(value, dict):
            for key, child in value.items():
                visit(child, keys + (key.lower(),))
        elif isinstance(value, list):
            for child in value:
                visit(child, keys)
        elif isinstance(value, str) and len(value) >= 16 and any(
                re.search(r'token|password|secret|cookie|authorization|credential', key)
                for key in keys):
            values.append(value)

    for path in json_paths:
        visit(json.loads(path.read_text()))
    for path in text_paths:
        text = path.read_text().strip()
        values.append(text)
        values.extend(re.findall(r'/auth/connect/([^/?#\s]+)', text))
    return {encoded for value in values if len(value) >= 16
            for encoded in (value.encode(), urllib.parse.quote(value, safe='').encode())}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--private-json', action='append', type=Path, default=[])
    parser.add_argument('--private-text', action='append', type=Path, default=[])
    parser.add_argument('--require-rebuild', action='store_true')
    args = parser.parse_args()
    version = re.search(r'versionName = "([^"]+)"',
                        (ROOT / 'app/build.gradle.kts').read_text())[1]
    prefix = f'lattice-{version}'
    delivery = ROOT / 'delivery'
    scope = Path(f'docs/verification/redesign-{version}')
    out = ROOT / scope / 'packaging'
    manifest = json.loads((delivery / f'{prefix}-manifest.json').read_text())
    assert manifest['version'] == version and manifest['evidenceScope'] == str(scope)
    checksums = dict(line.split('  ', 1)[::-1] for line in
                     (delivery / f'{prefix}-SHA256SUMS.txt').read_text().splitlines())
    expected_artifacts = {f'{prefix}-{kind}.{extension}' for kind, extension in (
        ('debug', 'apk'), ('release', 'apk'), ('release-mapping', 'txt'),
        ('source', 'zip'), ('evidence', 'zip'))}
    assert set(checksums) == {entry['file'] for entry in manifest['artifacts']} == expected_artifacts
    needles = private_needles(args.private_json, args.private_text)
    if args.private_json or args.private_text:
        assert needles, 'Requested private-value scan produced no needles'
    files = set(ROOT_FILES)
    for folder in SOURCE_DIRS:
        files.update(str(path.relative_to(ROOT)) for path in (ROOT / folder).rglob('*')
                     if path.is_file() and admitted(path))
    memberships = {}

    def scan(data):
        assert not any(needle in data for needle in needles), 'Private value found in delivery'
        assert not re.search(rb'-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----', data), 'Private key block found'

    for entry in manifest['artifacts']:
        path = delivery / entry['file']
        assert path.stat().st_size == entry['bytes']
        assert sha(path.read_bytes()) == entry['sha256'] == checksums[path.name]
        if path.suffix not in ('.apk', '.zip'):
            scan(path.read_bytes())
            continue
        with zipfile.ZipFile(path) as archive:
            assert archive.testzip() is None
            names = set(archive.namelist())
            assert len(names) == len(archive.namelist())
            kind = 'source' if path.name.endswith('-source.zip') else 'evidence' if path.name.endswith('-evidence.zip') else 'apk'
            for info in archive.infolist():
                data = archive.read(info.filename)
                scan(data)
                if kind in ('source', 'evidence'):
                    relative = Path(info.filename).relative_to(prefix)
                    assert '..' not in relative.parts and not relative.is_absolute()
                    assert admitted(ROOT / relative)
                    assert (info.external_attr >> 16) & 0o170000 != 0o120000
                    assert sha(data) == sha((ROOT / relative).read_bytes()), str(relative)
                    if kind == 'evidence':
                        assert relative.is_relative_to(scope)
            if kind in ('source', 'evidence'):
                memberships[kind] = names
            if kind == 'source':
                assert names == {f'{prefix}/{name}' for name in files}
                assert archive.getinfo(f'{prefix}/gradlew').external_attr >> 16 & 0o777 == 0o755
            if kind == 'evidence':
                assert names == {f'{prefix}/{name}' for name in files if Path(name).is_relative_to(scope)}
    assert memberships['evidence'] <= memberships['source']
    assert manifest['sourceFileCount'] == len(memberships['source'])
    inputs = json.loads((out / 'build-inputs.json').read_text())
    for entry in inputs['files']:
        assert sha((ROOT / entry['path']).read_bytes()) == entry['sha256'], entry['path']
    if args.require_rebuild:
        rebuild = json.loads((out / 'clean-rebuild.json').read_text())
        assert rebuild['result'] == 'passed'
        assert rebuild['nonDocumentationInputsSha256'] == inputs['aggregateSha256']
        assert rebuild['artifacts']['release']['payloadMatchesDeliveredExceptSignatures']
    historical = json.loads((out / 'historical-0.2.0-sha256.json').read_text())
    for name, digest in historical.items():
        assert sha((delivery / name).read_bytes()) == digest, name
    inspection = json.loads((ROOT / scope / 'release/apk-inspection.json').read_text())
    for apk in inspection['apks']:
        assert sha((delivery / f'{prefix}-{apk["variant"]}.apk').read_bytes()) == apk['sha256']
    result = {
        'result': 'passed', 'version': version,
        'sourceEntries': len(memberships['source']),
        'currentEvidenceEntries': len(memberships['evidence']),
        'images': sum(name.lower().endswith(('.png', '.jpg', '.jpeg')) for name in memberships['evidence']),
        'recordings': sum(name.endswith('.mp4') for name in memberships['evidence']),
        'perfettoTraces': sum(name.endswith('.perfetto-trace') for name in memberships['evidence']),
        'archiveCrcExactContentAndMembership': True,
        'artifactChecksumsMatch': True, 'nonDocumentationInputsUnchanged': True,
        'knownPrivateValueScanPerformed': bool(needles),
        'knownPrivateValueAndKeyBlockMatches': 0,
        'historicalDeliveryFilesUnchanged': len(historical),
        'rebuildRequiredAndVerified': args.require_rebuild,
        'artifacts': manifest['artifacts'],
    }
    runtime = ROOT / '.test-runtime'
    runtime.mkdir(exist_ok=True)
    (runtime / 'redesign-final-archive-validation.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    main()
