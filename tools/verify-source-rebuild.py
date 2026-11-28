#!/usr/bin/env python3
"""Rebuild an extracted delivery without replacing any tested project APK.

Uses an installed Android SDK/JDK and the existing Gradle dependency cache.
No connected-device tests or live-engine opt-ins are run.
"""
import argparse
from collections import Counter
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parent.parent


def sha(data):
    return hashlib.sha256(data).hexdigest()


def payload(path):
    with zipfile.ZipFile(path) as archive:
        return {name: sha(archive.read(name)) for name in archive.namelist()
                if not (name.upper() == 'META-INF/MANIFEST.MF' or
                        re.fullmatch(r'META-INF/[^/]+\.(RSA|DSA|EC|SF)', name, re.I))}


def certificate(path, sdk, env):
    text = subprocess.check_output([
        str(sdk / 'build-tools/36.0.0/apksigner'), 'verify', '--verbose',
        '--print-certs', str(path)], env=env, text=True)
    return re.search(r'Signer #1 certificate SHA-256 digest: ([a-f0-9]+)', text)[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--temp-root', type=Path, required=True)
    parser.add_argument('--sdk', type=Path, default=Path(os.environ.get(
        'ANDROID_HOME', str(Path.home() / 'Library/Android/sdk'))))
    parser.add_argument('--java-home', type=Path)
    args = parser.parse_args()
    version = re.search(r'versionName = "([^"]+)"',
                        (ROOT / 'app/build.gradle.kts').read_text())[1]
    prefix = f'lattice-{version}'
    out = ROOT / f'docs/verification/redesign-{version}/packaging'
    runtime = ROOT / '.test-runtime'
    runtime.mkdir(exist_ok=True)
    source = ROOT / f'delivery/{prefix}-source.zip'
    inputs = json.loads((out / 'build-inputs.json').read_text())
    baseline = json.loads((out.parent / 'tests/jvm-lint-final.json').read_text())
    args.temp_root.mkdir(parents=True, exist_ok=True)
    isolated = Path(tempfile.mkdtemp(prefix=f'{prefix}-rebuild-', dir=args.temp_root))
    with zipfile.ZipFile(source) as archive:
        assert archive.testzip() is None
        assert len(archive.namelist()) == len(set(archive.namelist()))
        for entry in archive.infolist():
            parts = Path(entry.filename).parts
            assert parts[0] == prefix and '..' not in parts
            assert (entry.external_attr >> 16) & 0o170000 != 0o120000
        archive.extractall(isolated)
        for entry in archive.infolist():
            (isolated / entry.filename).chmod((entry.external_attr >> 16) & 0o777)
    project = isolated / prefix
    (runtime / 'redesign-clean-rebuild-location.txt').write_text(str(project) + '\n')
    for forbidden in ('.signing', '.gradle', 'app/build', 'benchmark/build',
                      'local.properties', '.test-runtime'):
        assert not (project / forbidden).exists(), forbidden
    for entry in inputs['files']:
        assert sha((project / entry['path']).read_bytes()) == entry['sha256'], entry['path']
    env = {key: value for key, value in os.environ.items()
           if not key.startswith('LATTICE_')}
    if args.java_home:
        env['JAVA_HOME'] = str(args.java_home)
    elif not env.get('JAVA_HOME'):
        env['JAVA_HOME'] = subprocess.check_output([
            '/usr/libexec/java_home', '-v', '21'], text=True).strip()
    env['ANDROID_HOME'] = str(args.sdk)
    subprocess.run(['bash', 'tools/generate-local-signing.sh'], cwd=project,
                   env=env, check=True, capture_output=True, text=True)
    command = ['./gradlew', ':app:assembleDebug', ':app:assembleRelease',
               ':app:assembleDebugAndroidTest', ':app:assembleBenchmark',
               ':benchmark:assembleBenchmark', ':app:testDebugUnitTest',
               ':app:lintDebug', ':app:lintRelease', '--offline',
               '--no-build-cache', '--rerun-tasks', '--console=plain']
    started = time.monotonic()
    result = subprocess.run(command, cwd=project, env=env, text=True,
                            capture_output=True, timeout=1800)
    log = result.stdout + result.stderr
    (runtime / 'redesign-clean-rebuild.log').write_text(log)
    summary = {
        'version': version,
        'sourceArchiveSha256AtExtraction': sha(source.read_bytes()),
        'nonDocumentationInputsSha256': inputs['aggregateSha256'],
        'isolation': 'Fresh extracted source; no copied project outputs, project caches, local settings or keys. Shared existing Gradle dependency/distribution cache and installed SDK only.',
        'freshDevelopmentReleaseKeyGenerated': True,
        'liveOptInEnvironmentUnset': True,
        'command': command, 'gradleExitCode': result.returncode,
        'elapsedSeconds': round(time.monotonic() - started, 3),
        'deviceTestsRerun': False,
        'limitations': 'Offline build/JVM/lint only. Fresh release key changes signature. Payload comparison excludes only JAR signature entries and the ZIP-external APK signing block; debug equivalence is not presumed.',
    }
    if result.returncode:
        summary['result'] = 'failed'
        (out / 'clean-rebuild.json').write_text(json.dumps(summary, indent=2) + '\n')
        print(log[-8000:])
        raise SystemExit(result.returncode)
    tests = [ET.parse(path).getroot() for path in sorted(
        (project / 'app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'))]
    totals = {name: sum(int(test.get(name, '0')) for test in tests)
              for name in ('tests', 'skipped', 'failures', 'errors')}
    totals['executed'] = totals['tests'] - totals['skipped']
    assert totals == {'tests': 103, 'skipped': 12, 'failures': 0,
                      'errors': 0, 'executed': 91}, totals
    summary['jvm'] = totals
    summary['testCases'] = [
        {'class': case.get('classname'), 'name': case.get('name'),
         'skipped': case.find('skipped') is not None}
        for test in tests for case in test.findall('testcase')]
    summary['lint'] = {}
    version_hints = {'GradleDependency', 'AndroidGradlePluginVersion',
                     'NewerVersionAvailable'}
    for variant in ('debug', 'release'):
        issues = ET.parse(project / f'app/build/reports/lint-results-{variant}.xml').getroot().findall('issue')
        current = Counter((issue.get('id'), issue.get('severity'), issue.get('message'))
                          for issue in issues)
        previous = Counter((issue['id'], issue['severity'], issue['message'])
                           for issue in baseline['lint'][variant]['issues'])
        removed = previous - current
        added = current - previous
        errors = sum(issue.get('severity') in ('Error', 'Fatal') for issue in issues)
        assert errors == 0
        assert all(key[0] in version_hints for key in removed + added), (removed, added)
        summary['lint'][variant] = {
            'errors': errors,
            'warnings': sum(issue.get('severity') == 'Warning' for issue in issues),
            'removedVsFinalReport': [{'id': key[0], 'severity': key[1], 'message': key[2], 'count': count}
                                     for key, count in sorted(removed.items())],
            'addedVsFinalReport': [{'id': key[0], 'severity': key[1], 'message': key[2], 'count': count}
                                   for key, count in sorted(added.items())],
            'onlyVersionHintDifferences': True,
        }
    match = re.search(r'(\d+) actionable tasks: (\d+) executed(?:, (\d+) up-to-date)?', log)
    if match:
        summary['gradleTasks'] = {'actionable': int(match[1]), 'executed': int(match[2]),
                                  'upToDate': int(match[3] or 0)}
    summary['artifacts'] = {}
    for variant in ('debug', 'release'):
        rebuilt = project / f'app/build/outputs/apk/{variant}/app-{variant}.apk'
        delivered = ROOT / f'delivery/{prefix}-{variant}.apk'
        ours, theirs = payload(rebuilt), payload(delivered)
        differences = sorted(name for name in set(ours) | set(theirs)
                             if ours.get(name) != theirs.get(name))
        summary['artifacts'][variant] = {
            'bytes': rebuilt.stat().st_size, 'sha256': sha(rebuilt.read_bytes()),
            'verifiedCertificateSha256': certificate(rebuilt, args.sdk, env),
            'payloadEntries': len(ours),
            'payloadMatchesDeliveredExceptSignatures': not differences,
            'differentPayloadEntries': differences,
        }
        if variant == 'release':
            original_cert = certificate(delivered, args.sdk, env)
            summary['artifacts'][variant]['deliveredCertificateSha256'] = original_cert
            assert original_cert != summary['artifacts'][variant]['verifiedCertificateSha256']
            assert not differences, differences
    for entry in inputs['files']:
        for base in (ROOT, project):
            assert sha((base / entry['path']).read_bytes()) == entry['sha256'], entry['path']
    historical = json.loads((out / 'historical-0.2.0-sha256.json').read_text())
    for name, digest in historical.items():
        assert sha((ROOT / 'delivery' / name).read_bytes()) == digest, name
    summary['nonDocumentationInputsUnchanged'] = True
    summary['historicalDeliveryFilesUnchanged'] = len(historical)
    summary['result'] = 'passed'
    (out / 'clean-rebuild.json').write_text(json.dumps(summary, indent=2) + '\n')
    print(json.dumps({key: value for key, value in summary.items()
                      if key != 'testCases'}, indent=2))


if __name__ == '__main__':
    main()
