#!/usr/bin/env python3
"""Package existing verified builds and allowlisted source, never local secrets.

This does not build or sign. Run the documented verification before packaging.
"""
from pathlib import Path
import hashlib
import json
import re
import shutil
import zipfile


ROOT = Path(__file__).resolve().parent.parent
VERSION = re.search(r'versionName = "([^"]+)"',
                    (ROOT / 'app/build.gradle.kts').read_text()).group(1)
def delivery_directory(version):
    # Versioned deliveries are append-only; never reuse a historical destination.
    phase = {'0.6.0': 'phase5', '0.7.0': 'phase7', '0.8.0': 'phase8', '0.9.0': 'phase9', '1.0': '1.0'}.get(version)
    return ROOT / 'delivery' / phase if phase else ROOT / 'delivery'


OUT = delivery_directory(VERSION)
PREFIX = f'lattice-{VERSION}'
ROOT_FILES = (
    '.gitignore', 'README.md', 'TASKS.md', 'build.gradle.kts',
    'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat',
    'app/build.gradle.kts', 'app/proguard-rules.pro',
    'benchmark/build.gradle.kts',
)
SOURCE_DIRS = ('app/src', 'app/schemas', 'benchmark/src', 'gradle', 'docs', 'tools')
EXCLUDED_PARTS = {'__pycache__', '.DS_Store', 'build', '.gradle', '.signing',
                  '.test-runtime', '.research', '.tools', 'delivery'}
EXCLUDED_SUFFIXES = {'.apk', '.aab', '.jks', '.keystore', '.pyc', '.pem', '.key',
                      '.p12', '.pfx', '.log', '.hprof', '.heapdump', '.db', '.sqlite'}


def evidence_root(version):
    # Never silently ship a previous revision's acceptance as the current one.
    scope = ('revision' if version == '0.2.0' else
             f'phase4-{version}' if version == '0.5.0' else
             f'phase5-{version}' if version == '0.6.0' else
             f'phase8-{version}' if version == '0.8.0' else
              f'phase9-{version}' if version == '0.9.0' else
              f'release-{version}' if version == '1.0' else f'redesign-{version}')
    return ROOT / 'docs/verification' / scope


def product_inputs(variant=None):
    files = {ROOT / name for name in (
        'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties',
        'app/build.gradle.kts', 'app/proguard-rules.pro',
    )}
    for folder in ('app/src/main', 'app/src/debug', 'app/src/release', 'gradle'):
        files.update(p for p in (ROOT / folder).rglob('*') if p.is_file() and admitted(p))
    # AGP does not consume this release ART profile when packaging debug.
    # Keep every source/config input, and keep the profile check for release.
    if variant == 'debug':
        files.discard(ROOT / 'app/src/main/baseline-prof.txt')
    return files


def assert_current_build(apk, variant=None):
    newest = max(product_inputs(variant), key=lambda p: p.stat().st_mtime_ns)
    assert apk.stat().st_mtime_ns >= newest.stat().st_mtime_ns, f'Rebuild {apk.name}; newer input: {newest.relative_to(ROOT)}'


def admitted(path):
    relative = path.relative_to(ROOT)
    return (not path.is_symlink() and not any(p.is_symlink() for p in path.parents if p != ROOT.parent)
            and not (set(relative.parts) & EXCLUDED_PARTS)
            and path.suffix.lower() not in EXCLUDED_SUFFIXES
            and not path.name.startswith('.env')
            and path.name not in {'local.properties', 'signing.properties'})


def write_archive(archive, files):
    with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for path in sorted(files):
            name = str(path.relative_to(ROOT))
            info = zipfile.ZipInfo(f'{PREFIX}/{name}', (2026, 11, 27, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            mode = 0o755 if name == 'gradlew' or name.endswith('.sh') else 0o644
            info.external_attr = (0o100000 | mode) << 16
            z.writestr(info, path.read_bytes())
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
        names = set(z.namelist())
        assert all(admitted(ROOT / Path(n).relative_to(PREFIX)) for n in names)
    return names


def main():
    # Publishing is append-only. A rerun must use a new version/destination, not
    # silently replace an earlier evidence archive or checksum manifest.
    OUT.mkdir(parents=True, exist_ok=True)
    assert not list(OUT.glob(f'{PREFIX}-*')), f'Delivery already exists: {OUT / PREFIX}; refusing overwrite'
    scope = evidence_root(VERSION)
    assert (scope / 'README.md').is_file(), f'Missing current verification report: {scope}'
    assert any(scope.rglob('*.png')), 'Current evidence has no screenshots.'
    extras = ([(ROOT / f'docs/RELEASE_{VERSION}.md', f'{PREFIX}-release-notes.md'),
               (scope / 'validation.json', f'{PREFIX}-validation.json')]
               if VERSION in ('0.8.0', '0.9.0', '1.0') else [])
    assert all(path.is_file() and admitted(path) for path, _ in extras), 'Missing release notes or validation'
    # Refuse stale APKs instead of labelling a previous build with this version.
    for variant in ('debug', 'release'):
        metadata = json.loads((ROOT / f'app/build/outputs/apk/{variant}/output-metadata.json').read_text())
        expected = VERSION + ('-debug' if variant == 'debug' else '')
        assert all(item['versionName'] == expected for item in metadata['elements']), f'Rebuild {variant} for {expected}'
    artifacts = []
    for variant in ('debug', 'release'):
        source = ROOT / f'app/build/outputs/apk/{variant}/app-{variant}.apk'
        destination = OUT / f'{PREFIX}-{variant}.apk'
        if not source.is_file():
            raise SystemExit(f'Build the missing artifact first: {source}')
        assert_current_build(source, variant)
        shutil.copy2(source, destination)
        artifacts.append(destination)
    mapping = ROOT / 'app/build/outputs/mapping/release/mapping.txt'
    assert mapping.is_file(), 'Build the minified release mapping first.'
    destination = OUT / f'{PREFIX}-release-mapping.txt'
    shutil.copy2(mapping, destination)
    artifacts.append(destination)

    for source, name in extras:
        destination = OUT / name
        shutil.copy2(source, destination)
        artifacts.append(destination)

    files = {ROOT / name for name in ROOT_FILES}
    for name in SOURCE_DIRS:
        files.update(p for p in (ROOT / name).rglob('*') if p.is_file() and admitted(p))
    assert all(p.is_file() and admitted(p) for p in files)
    archive = OUT / f'{PREFIX}-source.zip'
    names = write_archive(archive, files)
    for required in ('gradlew', 'gradle/wrapper/gradle-wrapper.jar',
                     'app/src/main/AndroidManifest.xml', 'app/build.gradle.kts',
                     'benchmark/build.gradle.kts', 'README.md'):
        assert f'{PREFIX}/{required}' in names, required
    artifacts.append(archive)
    evidence = OUT / f'{PREFIX}-evidence.zip'
    evidence_files = {p for p in files if p.is_relative_to(scope)}
    assert scope / 'README.md' in evidence_files, f'Missing current verification report: {scope}'
    assert any(p.suffix == '.png' for p in evidence_files), 'Current evidence has no screenshots.'
    write_archive(evidence, evidence_files)
    artifacts.append(evidence)
    manifest = []
    for path in artifacts:
        manifest.append({'file': path.name, 'bytes': path.stat().st_size,
                         'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
    # Versioned metadata preserves the historical preview and its checksums.
    (OUT / f'{PREFIX}-SHA256SUMS.txt').write_text(''.join(f'{x["sha256"]}  {x["file"]}\n' for x in manifest))
    (OUT / f'{PREFIX}-manifest.json').write_text(json.dumps({
        'version': VERSION, 'sourceFileCount': len(files), 'artifacts': manifest,
        'evidenceScope': str(scope.relative_to(ROOT)),
        'sourceExcludes': ['signing keys', 'local.properties', 'engine data/logs',
                           'research dumps', 'build caches', 'APKs'],
        'signing': 'local-development identity; not production distribution',
        'status': 'engineering preview; see docs/COMPATIBILITY.md',
    }, indent=2) + '\n')
    print(json.dumps({'output': str(OUT), 'sourceFiles': len(files),
                      'artifacts': manifest}, indent=2))


if __name__ == '__main__':
    main()
