"""Check that a release APK is signed by the app key and matches the tested build."""
from argparse import ArgumentParser
from pathlib import Path
from zipfile import ZipFile
import os
import re
import subprocess

SIGNER_SHA256 = "6cc0d66971907b2face48827ef326e1686d273d08481971d65aa8fd7ec90c071"
SIGNATURE_FILE = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))")


def payload(path, allow_signature):
    with ZipFile(path) as apk:
        names = apk.namelist()
        if len(names) != len(set(names)):
            raise ValueError(f"Duplicate ZIP entries in {path.name}")
        return {
            name: apk.read(name)
            for name in names
            if not (allow_signature and SIGNATURE_FILE.fullmatch(name))
        }


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    parser.add_argument("unsigned", type=Path)
    parser.add_argument("signed", type=Path)
    args = parser.parse_args()
    tag = re.fullmatch(r"v([0-9]+\.[0-9]+\.[0-9]+)", args.tag)
    if not tag:
        raise SystemExit("Release tag must be vMAJOR.MINOR.PATCH.")

    sdk = Path(os.environ.get("FT101_SDK_ROOT", Path(__file__).parent))
    tools = sdk / "build-tools/android-11"
    home = os.environ.get("JAVA_HOME")
    java = Path(home) / "bin/java.exe" if home else "java"
    certs = subprocess.check_output(
        [java, "-jar", tools / "lib/apksigner.jar", "verify", "--print-certs", args.signed],
        text=True,
    )
    fingerprints = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)$", certs, re.M)
    if fingerprints != [SIGNER_SHA256]:
        raise SystemExit("Release APK does not match the installed app's signing certificate.")
    original = payload(args.unsigned, allow_signature=False)
    signed = payload(args.signed, allow_signature=True)
    if original != signed:
        raise SystemExit("Signed APK payload does not match the successful CI build.")

    badging = subprocess.check_output([tools / "aapt.exe", "dump", "badging", args.signed])
    expected = rb"^package: name='se\.ft101\.walktest' versionCode='[0-9]+' versionName='" + re.escape(tag.group(1).encode("ascii")) + rb"'"
    if not re.search(expected, badging, re.M) or b"application-debuggable" in badging:
        raise SystemExit("Release APK has the wrong package, version, or build type.")
    print(f"Verified {args.signed.name}: version, signing certificate, and CI payload.")


if __name__ == "__main__":
    main()
