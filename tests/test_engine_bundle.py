"""Offline delivery locks and APK metadata verifier tests."""
import importlib.util
from io import BytesIO
from pathlib import Path
import unittest
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts/verify-apk-engine.py"
SPEC = importlib.util.spec_from_file_location("verify_apk_engine", SCRIPT)
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)
sys.path.insert(0, str(ROOT / "app/src/main/python"))
LOCK = (ROOT / "app/engine-requirements.txt").read_text(encoding="utf-8")


def apk_with(*packages):
    outer = BytesIO()
    inner = BytesIO()
    with zipfile.ZipFile(inner, "w") as archive:
        for index, (name, version) in enumerate(packages):
            archive.writestr(f"{name}-{index}.dist-info/METADATA",
                             f"Name: {name}\nVersion: {version}\n\n")
    with zipfile.ZipFile(outer, "w") as apk:
        apk.writestr("assets/chaquopy/requirements-common.imy", inner.getvalue())
    return outer


class EngineDeliveryTest(unittest.TestCase):
    def setUp(self):
        self.pins = VERIFY.read_lock(LOCK)
        self.packages = list(self.pins.items())

    def test_exact_lock(self):
        self.assertEqual(set(self.pins), {"yt-dlp", "yt-dlp-ejs"})

    def test_missing_hash_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.read_lock(LOCK.replace(" --hash=sha256:", " #"))

    def test_extra_requirement_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.read_lock(LOCK + "other==1.0.0 --hash=sha256:" + "0"*64)

    def test_duplicate_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.read_lock(LOCK + LOCK)

    def test_expected_metadata(self):
        self.assertEqual(VERIFY.verify(apk_with(*self.packages), self.pins), self.pins)

    def test_wrong_version_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.verify(apk_with(("yt-dlp", "9999.1.1"), ("yt-dlp-ejs", self.pins["yt-dlp-ejs"])), self.pins)

    def test_missing_metadata_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.verify(apk_with(self.packages[0]), self.pins)

    def test_duplicate_metadata_rejected(self):
        with self.assertRaises(ValueError):
            VERIFY.verify(apk_with(*self.packages, self.packages[0]), self.pins)

    def test_host_and_apk_use_one_lock(self):
        gradle = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
        ci = (ROOT / ".github/workflows/build.yml").read_text(encoding="utf-8")
        self.assertIn("install '-r', 'engine-requirements.txt'", gradle)
        self.assertIn("'--require-hashes'", gradle)
        self.assertIn("'--no-index', '--find-links', engineWheelhouse", gradle)
        self.assertIn("pip download --require-hashes --only-binary=:all:", ci)
        self.assertIn("pip install --require-hashes --no-index", ci)
        self.assertIn("verify-apk-engine.py release/VidLode.apk app/engine-requirements.txt", ci)
        self.assertIn("Signer #1 certificate SHA-256 digest: 0421a5bef7fa2153240054ef6ca4a540a4650601aa13e5e3324b09e0d94779fa", ci)
        self.assertIn("sha256sum VidLode.apk ENGINE-REQUIREMENTS.txt", ci)

    def test_actual_host_distribution_versions(self):
        from importlib.metadata import version
        import engine_dispatcher
        import json
        for name, pin in self.pins.items():
            self.assertEqual(version(name), pin)
        info = json.loads(engine_dispatcher.runtime_info())
        self.assertEqual(info["engines"][0]["version"], self.pins["yt-dlp"])
        self.assertEqual(info["ejs_version"], self.pins["yt-dlp-ejs"])
