"""Check embedded Python distribution metadata against the reviewed wheel lock.

Wheel content hashes are enforced by pip before packaging. APK metadata and
signature are independent checks; this does not hash reconstructed wheels.
"""
from email.parser import BytesParser
from io import BytesIO
from pathlib import Path
import re
import sys
import zipfile

NAMES = {"yt-dlp", "yt-dlp-ejs"}
PIN = re.compile(r"(yt-dlp|yt-dlp-ejs)==([0-9]+\.[0-9]+\.[0-9]+) --hash=sha256:[a-f0-9]{64}")


def read_lock(text):
    pins = {}
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        match = PIN.fullmatch(line)
        if not match or match[1] in pins:
            raise ValueError("Invalid or duplicate engine lock entry")
        pins[match[1]] = match[2]
    if set(pins) != NAMES:
        raise ValueError("Expected both approved engine packages")
    return pins


def verify(apk, pins):
    found = {name: [] for name in NAMES}
    with zipfile.ZipFile(apk) as outer:
        for entry in outer.infolist():
            if not re.fullmatch(r"assets/chaquopy/requirements-[^/]+\.imy", entry.filename):
                continue
            with zipfile.ZipFile(BytesIO(outer.read(entry))) as archive:
                for member in archive.infolist():
                    if not member.filename.endswith(".dist-info/METADATA"):
                        continue
                    data = BytesParser().parsebytes(archive.read(member))
                    name = re.sub(r"[-_.]+", "-", data.get("Name", "")).lower()
                    if name in found:
                        found[name].append(data.get("Version"))
    for name in sorted(pins):
        if found[name] != [pins[name]]:
            raise ValueError(f"Unexpected embedded distribution metadata for {name}: {found[name]}")
        print(f"Verified embedded {name}=={pins[name]}")
    return pins


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: verify-apk-engine.py APK ENGINE_LOCK")
    verify(sys.argv[1], read_lock(Path(sys.argv[2]).read_text(encoding="utf-8")))
