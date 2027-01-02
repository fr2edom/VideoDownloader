"""Test the compiled icon verifier against renamed/deduplicated APK paths."""
import importlib.util
from pathlib import Path
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "scripts/verify-apk-icons.py"
SPEC = importlib.util.spec_from_file_location("verify_apk_icons", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)

RESOURCES = """
Package name=ru.home.vidlode id=7f
  type mipmap id=0d entryCount=2
    resource 0x7f0d0001 mipmap/ic_vidlode_app
      (mdpi) (file) res/ax.png
    resource 0x7f0d0002 mipmap/ic_launcher
      (anydpi-v26) (file) res/ay.xml
"""
MANIFEST = """
  E: manifest (line=1)
    E: application (line=7)
      A: android:icon(0x01010002)=@0x7f0d0001
      A: android:roundIcon(0x0101052c)=@0x7f0d0001
      E: activity (line=8)
        A: android:name(0x01010003)="ru.home.video.MainActivity" (Raw: "ru.home.video.MainActivity")
        A: android:icon(0x01010002)=@0x7f0d0002
        E: intent-filter (line=8)
      E: activity (line=9)
        A: android:name(0x01010003)="ru.home.video.WidgetConfigActivity"
"""


class CompiledIconValidationTest(unittest.TestCase):
    def test_valid_ids_ignore_zip_entry_name(self):
        self.assertEqual(MODULE.verify_icons(RESOURCES, MANIFEST), (0x7f0d0001, 0x7f0d0002))

    def test_incorrect_system_icon_rejected(self):
        with self.assertRaises(ValueError):
            MODULE.verify_icons(RESOURCES, MANIFEST.replace(
                "android:roundIcon(0x0101052c)=@0x7f0d0001",
                "android:roundIcon(0x0101052c)=@0x7f0d0002"))

    def test_missing_launcher_icon_rejected(self):
        with self.assertRaises(ValueError):
            MODULE.verify_icons(RESOURCES, MANIFEST.replace(
                "        A: android:icon(0x01010002)=@0x7f0d0002\n", ""))


if __name__ == "__main__":
    unittest.main()
