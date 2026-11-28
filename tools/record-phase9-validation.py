#!/usr/bin/env python3
"""Record existing Phase 9 results, public APK facts and pre-install continuity.

Does not build, install, launch an app, read private app data, or package a release.
Run after final source edits and successful build/device checks, before packaging.
"""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
from datetime import datetime, timezone
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parent.parent
SCOPE = ROOT / 'docs/verification/phase9-0.9.0'
SDK = Path(os.environ.get('ANDROID_HOME', str(Path.home() / 'Library/Android/sdk')))
BUILD_TOOLS = SDK / 'build-tools/36.0.0'
ADB = ['adb', '-s', 'emulator-5554']


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n')


def output(command):
    return subprocess.check_output(command, cwd=ROOT, text=True, timeout=120).strip()


def inspect_apk(relative):
    path = ROOT / relative
    signature = output([str(BUILD_TOOLS / 'apksigner'), 'verify', '--verbose', '--print-certs', str(path)])
    output([str(BUILD_TOOLS / 'zipalign'), '-c', '-P', '16', '4', str(path)])
    badging = output([str(BUILD_TOOLS / 'aapt'), 'dump', 'badging', str(path)])
    package = re.search(r"package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging)
    with zipfile.ZipFile(path) as archive:
        assert archive.testzip() is None
        assets = {name: archive.getinfo(name).file_size for name in archive.namelist()
                  if name in ('assets/dexopt/baseline.prof', 'assets/dexopt/baseline.profm')}
    return {
        'path': relative, 'sha256': sha(path), 'bytes': path.stat().st_size,
        'applicationId': package[1], 'versionCode': int(package[2]) if package[2] else None,
        'versionName': package[3],
        'certificateSha256': re.search(r'Signer #1 certificate SHA-256 digest: ([a-f0-9]+)', signature)[1],
        'signatureVerified': True, 'alignment16KiBVerified': True,
        'baselineAssets': assets, 'debuggable': 'application-debuggable' in badging,
    }


def main():
    spec = importlib.util.spec_from_file_location('packaging', ROOT / 'tools/package-delivery.py')
    package = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(package)
    assert package.VERSION == '0.9.0'
    assert not (ROOT / 'delivery/phase9').exists(), 'Record evidence before packaging'
    tests = {}
    skips = {}
    lint = {}
    for variant in ('debug', 'release'):
        suites = [ET.parse(path).getroot() for path in sorted(
            (ROOT / f'app/build/test-results/test{variant.title()}UnitTest').glob('TEST-*.xml'))]
        totals = {key: sum(int(suite.attrib.get(key, 0)) for suite in suites)
                  for key in ('tests', 'failures', 'errors', 'skipped')}
        totals['passed'] = totals['tests'] - totals['failures'] - totals['errors'] - totals['skipped']
        totals['suites'] = len(suites)
        assert totals['tests'] == 225 and totals['passed'] == 213 and totals['skipped'] == 12
        assert totals['errors'] == totals['failures'] == 0
        tests[variant] = totals
        skips[variant] = sorted(f"{suite.attrib['name']}#{case.attrib['name']}" for suite in suites
                                for case in suite.findall('testcase') if case.find('skipped') is not None)
        issues = ET.parse(ROOT / f'app/build/reports/lint-results-{variant}.xml').getroot().findall('issue')
        lint[variant] = {
            'warnings': sum(issue.attrib['severity'] == 'Warning' for issue in issues),
            'fatalOrError': sum(issue.attrib['severity'] in ('Fatal', 'Error') for issue in issues),
        }
        assert lint[variant]['fatalOrError'] == 0
    run = ROOT / '.test-runtime/phase7-phase9-sealed-acceptance'
    device = json.loads((run / 'summary.json').read_text())
    assert device['passed'] and device['tests'] == 45 and device['failures'] == device['skipped'] == 0
    assert 'OK (45 tests)' in (run / 'instrumentation.log').read_text()
    assert device['allHistoricalDeliveriesUnchanged'] and device['historicalDeliveryFileCount'] == 58
    for path, digest in device['apkSha256'].items():
        assert sha(ROOT / path) == digest
    apks = {variant: inspect_apk(f'app/build/outputs/apk/{variant}/app-{variant}.apk')
            for variant in ('debug', 'release')}
    test_apk = inspect_apk('app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')
    for variant in ('debug', 'release'):
        package.assert_current_build(ROOT / apks[variant]['path'], variant)
        assert apks[variant]['versionCode'] == 9
    assert apks['release']['versionName'] == '0.9.0' and not apks['release']['debuggable']
    prior_install = json.loads((ROOT / 'delivery/phase8/lattice-0.8.0-installation.json').read_text())
    assert apks['release']['certificateSha256'] == prior_install['signing']['certificateSha256']
    historical = {str(path.relative_to(ROOT)): sha(path) for path in sorted((ROOT / 'delivery').rglob('*')) if path.is_file()}
    assert len(historical) == 58
    prior = json.loads((ROOT / '.test-runtime/phase8-before.json').read_text())['historicalDeliverySha256']
    assert all(historical.get(path) == digest for path, digest in prior.items())
    dump = output(ADB + ['shell', 'dumpsys', 'package', 'app.lattice'])
    before = {key: re.search(pattern, dump)[1] for key, pattern in {
        'versionCode': r'versionCode=(\d+)', 'versionName': r'versionName=([^\s]+)',
        'firstInstallTime': r'firstInstallTime=([^\r\n]+)',
        'lastUpdateTime': r'lastUpdateTime=([^\r\n]+)',
    }.items()}
    listing = output(ADB + ['shell', 'cmd', 'package', 'list', 'packages', '-U', 'app.lattice'])
    before['uid'] = re.search(r'^package:app\.lattice uid:(\d+)$', listing, re.M)[1]
    apk_path = output(ADB + ['shell', 'pm', 'path', 'app.lattice']).removeprefix('package:')
    before['apkSha256'] = output(ADB + ['shell', 'sha256sum', apk_path]).split()[0]
    assert before == prior_install['after'], 'Unexpected installed package state'
    baseline_path = ROOT / '.test-runtime/phase9-before.json'
    baseline = {'recordedAtUtc': datetime.now(timezone.utc).isoformat(), 'package': 'app.lattice',
                'target': 'emulator-5554', 'before': before, 'historicalDeliverySha256': historical,
                'scope': 'Pre-packaging and pre-install baseline; synthetic debug tests already completed.'}
    if baseline_path.exists():
        existing = json.loads(baseline_path.read_text())
        assert existing['before'] == before and existing['historicalDeliverySha256'] == historical
    else:
        write(baseline_path, baseline)
    inputs = {ROOT / name for name in package.ROOT_FILES if name not in ('README.md', 'TASKS.md')}
    for folder in ('app/src', 'app/schemas', 'benchmark/src', 'gradle', 'tools'):
        inputs.update(path for path in (ROOT / folder).rglob('*') if path.is_file() and package.admitted(path))
    entries = [{'path': str(path.relative_to(ROOT)), 'bytes': path.stat().st_size, 'sha256': sha(path)}
               for path in sorted(inputs)]
    aggregate = hashlib.sha256(json.dumps(entries, sort_keys=True, separators=(',', ':')).encode()).hexdigest()
    packaging_test = subprocess.run(['python3', 'tools/test-package-delivery.py'], cwd=ROOT,
                                    capture_output=True, text=True, timeout=120)
    assert packaging_test.returncode == 0 and 'Ran 9 tests' in packaging_test.stderr
    validation = {
        'version': '0.9.0', 'versionCode': 9, 'result': 'passed-with-stated-limitations',
        'unitTests': tests, 'lint': lint, 'deviceTests': {'full': device},
        'apks': apks, 'androidTestApk': test_apk,
        'packagingTests': {'tests': 9, 'passed': 9, 'failures': 0},
        'buildInputsSha256': aggregate,
        'safety': {'sourceCommittedOrPushed': False, 'uninstallOrDataClear': False,
                   'productionCredentialsOrPrivateDataRead': False, 'mainAppLaunched': False,
                   'historicalDeliveryFiles': 58},
        'installation': {'status': 'held-until-independent-archive-verification',
                         'method': 'adb -s emulator-5554 install -r', 'before': before,
                         'receipt': 'delivery/phase9/lattice-0.9.0-installation.json'},
        'limitations': [
            'Local development signing, not a store build.',
            'Synthetic debug composables and release JVM/lint, not optimized-DEX feature acceptance.',
            'No real-server, physical/OEM or lower-API acceptance.',
            'Earlier stale APK pairing and transient PPTX retry timeout retained in local runtime logs.',
            'UID/first-install continuity is not a byte-for-byte private-data audit.',
        ],
    }
    write(SCOPE / 'tests/jvm-lint.json', {'unitTests': tests, 'lint': lint})
    write(SCOPE / 'tests/jvm-skips.json', skips)
    write(SCOPE / 'tests/full-device.json', device)
    write(SCOPE / 'tests/test-apk.json', test_apk)
    write(SCOPE / 'tests/device.json', {
        'target': 'emulator-5554', 'android': output(ADB + ['shell', 'getprop', 'ro.build.version.release']),
        'api': int(output(ADB + ['shell', 'getprop', 'ro.build.version.sdk'])),
        'abi': output(ADB + ['shell', 'getprop', 'ro.product.cpu.abi']),
        'pageBytes': int(output(ADB + ['shell', 'getconf', 'PAGE_SIZE'])),
        'display': output(ADB + ['shell', 'wm', 'size']), 'density': output(ADB + ['shell', 'wm', 'density']),
    })
    write(SCOPE / 'release/apk-inspection.json', {'version': '0.9.0', 'apks': apks})
    write(SCOPE / 'packaging/historical-delivery-sha256.json', historical)
    write(SCOPE / 'packaging/build-inputs.json', {
        'version': '0.9.0', 'scope': 'Allowlisted build/source/test/tool inputs; documentation excluded to avoid self-hashing.',
        'aggregateEncoding': 'SHA-256 of UTF-8 JSON files array, sorted keys, separators comma/colon',
        'aggregateSha256': aggregate, 'files': entries,
    })
    write(SCOPE / 'validation.json', validation)
    print(json.dumps({'result': validation['result'], 'buildInputFiles': len(entries),
                      'historicalFiles': len(historical), 'unitTests': tests, 'deviceTests': device['tests']}, indent=2))


if __name__ == '__main__':
    main()
