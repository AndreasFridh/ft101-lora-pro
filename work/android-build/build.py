"""Build FT101 LoRa Pro. Release signing uses a caller-provided keystore and environment."""
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

root = Path(__file__).resolve().parents[2]
app = root / 'work/ft101-app'
sdk = Path(os.environ.get('FT101_SDK_ROOT', str(Path(__file__).parent)))
tools = sdk / 'build-tools/android-11'
jar = sdk / 'platform/android-12/android.jar'
key = os.environ.get('FT101_SIGNING_KEY')
signing = ('FT101_SIGNING_ALIAS', 'FT101_STORE_PASSWORD', 'FT101_KEY_PASSWORD')
if key:
    if not Path(key).is_file():
        raise SystemExit('FT101_SIGNING_KEY must point at an existing keystore.')
    missing = [name for name in signing if not os.environ.get(name)]
    if missing:
        raise SystemExit('Set the signing environment variables: ' + ', '.join(missing))
elif any(os.environ.get(name) for name in signing):
    raise SystemExit('Set FT101_SIGNING_KEY to enable signing.')

def jdk(name):
    home = os.environ.get('JAVA_HOME')
    return Path(home) / 'bin' / (name + '.exe') if home else name

def run(*args):
    subprocess.run(list(map(str, args)), cwd=root, check=True)

filename = 'FT101-LoRa-Pro-0.7.0.apk' if key else 'FT101-LoRa-Pro-0.7.0-unsigned.apk'
target = Path(os.environ.get('FT101_APK_OUTPUT', str(root / 'outputs' / filename))).resolve()
target.parent.mkdir(parents=True, exist_ok=True)

with tempfile.TemporaryDirectory(prefix='ft101-build-') as folder:
    out = Path(folder)
    classes = out / 'classes'
    classes.mkdir()
    run(jdk('javac'), '-encoding', 'UTF-8', '-source', '8', '-target', '8',
        '-classpath', jar, '-d', classes, *sorted(app.glob('src/**/*.java')))
    run(jdk('java'), '-cp', tools / 'lib/d8.jar', 'com.android.tools.r8.D8',
        '--lib', jar, '--min-api', '26', '--output', out, *sorted(classes.glob('**/*.class')))
    unsigned = out / 'unaligned.apk'
    run(tools / 'aapt.exe', 'package', '-f', '-M', app / 'AndroidManifest.xml',
        '-S', app / 'res', '-A', app / 'assets', '-I', jar, '-F', unsigned,
        *(['--debug-mode'] if '--debug' in sys.argv else []))
    with zipfile.ZipFile(unsigned, 'a', zipfile.ZIP_DEFLATED) as archive:
        archive.write(out / 'classes.dex', 'classes.dex')
    aligned = out / 'aligned.apk'
    run(tools / 'zipalign.exe', '-f', '4', unsigned, aligned)
    if key:
        signer = (jdk('java'), '-jar', tools / 'lib/apksigner.jar')
        staged = out / 'signed.apk'
        run(*signer, 'sign', '--ks', Path(key).resolve(), '--ks-key-alias',
            os.environ['FT101_SIGNING_ALIAS'], '--ks-pass', 'env:FT101_STORE_PASSWORD',
            '--key-pass', 'env:FT101_KEY_PASSWORD', '--out', staged, aligned)
        run(*signer, 'verify', '--verbose', staged)
        shutil.copyfile(staged, target)
    else:
        shutil.copyfile(aligned, target)

print('Built', target)
