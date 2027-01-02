"""Offline contract for branded package and launcher icons."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main"
RES = MAIN / "res"
ANDROID = "{http://schemas.android.com/apk/res/android}"
DENSITIES = ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")


class AppIconTest(unittest.TestCase):
    def test_application_uses_branded_bitmap_for_system_surfaces(self):
        app = ET.parse(MAIN / "AndroidManifest.xml").getroot().find("application")
        self.assertEqual(app.attrib[ANDROID + "icon"], "@mipmap/ic_vidlode_app")
        self.assertEqual(app.attrib[ANDROID + "roundIcon"], "@mipmap/ic_vidlode_app")

    def test_system_bitmap_is_exactly_existing_brand_at_each_density(self):
        for density in DENSITIES:
            with self.subTest(density=density):
                directory = RES / ("mipmap-" + density)
                original = (directory / "ic_launcher.png").read_bytes()
                system = (directory / "ic_vidlode_app.png").read_bytes()
                self.assertTrue(system.startswith(b"\x89PNG\r\n\x1a\n"))
                self.assertEqual(system, original)

    def test_system_bitmap_is_not_overridden_by_adaptive_resource(self):
        for directory in RES.glob("mipmap*"):
            if directory.is_dir():
                self.assertFalse((directory / "ic_vidlode_app.xml").exists())

    def test_adaptive_launcher_retains_original_layers(self):
        for api in (26, 33):
            with self.subTest(api=api):
                root = ET.parse(RES / f"mipmap-anydpi-v{api}/ic_launcher.xml").getroot()
                self.assertEqual(root.tag, "adaptive-icon")
                self.assertEqual(root.find("foreground").attrib[ANDROID + "drawable"],
                                 "@drawable/ic_launcher_foreground")
                self.assertEqual(root.find("background").attrib[ANDROID + "drawable"],
                                 "@android:color/white")
                if api == 33:
                    self.assertEqual(root.find("monochrome").attrib[ANDROID + "drawable"],
                                     "@drawable/ic_launcher_monochrome")


if __name__ == "__main__":
    unittest.main()
