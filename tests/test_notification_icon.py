"""Offline regression: every VidLode download notification uses the same bird."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class NotificationIconTest(unittest.TestCase):
    def setUp(self):
        self.service = (MAIN / "java/ru/home/video/DownloadService.java").read_text(encoding="utf-8")

    def test_only_shared_bird_small_icon(self):
        self.assertEqual(re.findall(r"\.setSmallIcon\(([^)]+)\)", self.service),
                         ["R.drawable.ic_vidlode_notification"])
        self.assertRegex(self.service, r"new Notification\.Builder\(this,CHANNEL\)\.setSmallIcon")

    def test_ongoing_and_result_inherit_shared_builder(self):
        self.assertIn("return builder(message).setOngoing(true)", self.service)
        self.assertIn("notify(102,builder(message).setAutoCancel(true).build())", self.service)
        self.assertIn('startForeground(101,ongoing("Подготовка загрузок"))', self.service)
        self.assertIn("notify(101,ongoing(s))", self.service)

    def test_notification_icon_is_white_silhouette_without_background(self):
        root = ET.parse(MAIN / "res/drawable/ic_vidlode_notification.xml").getroot()
        self.assertEqual(root.tag, "vector")
        self.assertEqual(root.attrib[ANDROID + "width"], "24dp")
        self.assertEqual(root.attrib[ANDROID + "height"], "24dp")
        paths = root.findall(".//path")
        self.assertEqual(len(paths), 2)
        for path in paths:
            self.assertEqual(path.attrib[ANDROID + "fillColor"], "#FFFFFFFF")
            self.assertTrue(path.attrib[ANDROID + "pathData"].startswith("M"))
        self.assertNotIn(ANDROID + "tint", root.attrib)

    def test_launcher_icon_unchanged(self):
        manifest = ET.parse(MAIN / "AndroidManifest.xml").getroot()
        app = manifest.find("application")
        launcher = next(activity for activity in app.findall("activity")
                        if activity.attrib[ANDROID + "name"] == "ru.home.video.MainActivity")
        self.assertEqual(launcher.attrib[ANDROID + "icon"], "@mipmap/ic_launcher")


if __name__ == "__main__":
    unittest.main()
