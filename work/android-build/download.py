"""Download the pinned Windows Android SDK and optional test dependency."""
from argparse import ArgumentParser
from concurrent.futures import ThreadPoolExecutor
from hashlib import file_digest
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from zipfile import ZipFile
import os
import shutil

SDK_ROOT = Path(os.environ.get("FT101_SDK_ROOT", Path(__file__).parent))

FILES = [
    (
        "build-tools.zip",
        "https://dl.google.com/android/repository/"
        "91936d4ee3ccc839f0addd53c9ebf087b1e39251.build-tools_r30.0.3-windows.zip",
        "c7d9f4369bbeafa1057a477b75125c8ba5e06181157d492324e8264862e1b2f8",
        "android-11/aapt.exe",
    ),
    (
        "platform.zip",
        "https://dl.google.com/android/repository/platform-31_r01.zip",
        "1d69fe1d7f9788d82ff3a374faf4f6ccc9d1d372aa84a86b5bcfb517523b0b3f",
        "android-12/android.jar",
    ),
]
JSON_TESTS = (
    "android-json.jar",
    "https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/"
    "0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar",
    "dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79",
    None,
)


def check_hash(path, expected):
    with path.open("rb") as file:
        if file_digest(file, "sha256").hexdigest() != expected:
            raise RuntimeError(f"Checksum mismatch for {path.name}")


def fetch(item):
    name, url, expected, extracted = item
    path = SDK_ROOT / name
    if not path.is_file():
        with TemporaryDirectory(dir=SDK_ROOT) as temporary:
            downloaded = Path(temporary) / name
            with urlopen(url, timeout=90) as source, downloaded.open("wb") as target:
                shutil.copyfileobj(source, target)
            check_hash(downloaded, expected)
            downloaded.replace(path)
    else:
        check_hash(path, expected)
    if extracted:
        target = path.with_suffix("")
        if not (target / extracted).is_file():
            with ZipFile(path) as archive:
                archive.extractall(target)
            if not (target / extracted).is_file():
                raise RuntimeError(f"Expected SDK file missing from {name}")
    print(f"Verified {name}", flush=True)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--with-json-tests", action="store_true")
    args = parser.parse_args()
    SDK_ROOT.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor() as pool:
        list(pool.map(fetch, FILES + ([JSON_TESTS] if args.with_json_tests else [])))
