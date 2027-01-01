"""Offline contracts for the five registered queue widget types."""
import pathlib
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main"
RES = MAIN / "res"
A = "{http://schemas.android.com/apk/res/android}"
VARIANTS = {
    "DETAIL": ("QueueWidget", "widget_queue", 4, 2, (True, True, True, True, False, True)),
    "MINI": ("Mini", "widget_queue_mini", 2, 2, (True, True, True, True, False, False)),
    "SPEED": ("Speed", "widget_queue_speed", 2, 1, (False, False, True, False, False, False)),
    "PROGRESS": ("Progress", "widget_queue_progress", 4, 1, (False, False, False, True, False, False)),
    "CONTROLS": ("Controls", "widget_queue_controls", 2, 1, (False, False, False, False, False, True)),
}
FIELDS = [
    ("widget_status",), ("widget_counts",), ("widget_speed",),
    ("widget_progress", "widget_progress_text"), ("widget_updated",), ("widget_action",),
]


class WidgetVariantsTests(unittest.TestCase):
    def setUp(self):
        self.source = (MAIN / "java/ru/home/video/QueueWidget.java").read_text(encoding="utf-8")
        self.manifest = ET.parse(MAIN / "AndroidManifest.xml").getroot()

    def test_seven_distinct_nonexported_receivers(self):
        receivers = [r for r in self.manifest.findall("application/receiver")
                     if any(m.get(A + "name") == "android.appwidget.provider" for m in r.findall("meta-data"))]
        self.assertEqual(len(receivers), 7)
        names = {r.get(A + "name") for r in receivers}
        self.assertEqual(names, {"ru.home.video.QueueWidget" if cls == "QueueWidget"
                                 else "ru.home.video.QueueWidget$" + cls
                                 for cls, _, _, _, _ in VARIANTS.values()} | {"ru.home.video.QueueWidget$Add", "ru.home.video.QueueWidget$Library"})
        self.assertEqual(len({r.get(A + "label") for r in receivers}), 7)
        for r in receivers:
            self.assertEqual(r.get(A + "exported"), "false")
            self.assertTrue(any(x.get(A + "name") == "android.appwidget.action.APPWIDGET_UPDATE"
                                for x in r.findall("intent-filter/action")))

    def test_types_registered_with_matching_resources(self):
        entries = re.findall(r"^\s*(DETAIL|MINI|SPEED|PROGRESS|CONTROLS)\(\s*(\w+)\.class,\s*R\.layout\.(\w+),([^\)]+)\)", self.source, re.M)
        self.assertEqual(len(entries), 5)
        for key, cls, layout, flags in entries:
            expected_cls, expected_layout, _, _, expected_flags = VARIANTS[key]
            self.assertEqual((cls, layout), (expected_cls, expected_layout))
            self.assertEqual(tuple(x.strip() == "true" for x in flags.split(",")), expected_flags)

    def test_sizes_and_zero_periodic_updates(self):
        for _, name, width, height, _ in VARIANTS.values():
            with self.subTest(layout=name):
                provider = ET.parse(RES / "xml" / (name + "_info.xml")).getroot()
                self.assertEqual(provider.get(A + "targetCellWidth"), str(width))
                self.assertEqual(provider.get(A + "targetCellHeight"), str(height))
                self.assertEqual(provider.get(A + "initialLayout"), "@layout/" + name)
                self.assertEqual(provider.get(A + "previewLayout"), "@layout/" + name)
                self.assertEqual(provider.get(A + "updatePeriodMillis"), "0")

    def test_layout_ids_match_render_flags(self):
        for _, name, _, _, flags in VARIANTS.values():
            with self.subTest(layout=name):
                layout = ET.parse(RES / "layout" / (name + ".xml")).getroot()
                ids = {x.get(A + "id", "").removeprefix("@+id/") for x in layout.iter()}
                self.assertIn("widget_root", ids)
                for flag, fields in zip(flags, FIELDS):
                    for field in fields:
                        self.assertEqual(field in ids, flag, field)
                card = next(x for x in layout.iter() if x.get(A + "id") == "@+id/widget_root")
                self.assertEqual(card.get(A + "layout_height"), "match_parent")

    def test_only_action_widgets_have_control(self):
        self.assertEqual({name for name, (_, _, _, _, flags) in VARIANTS.items() if flags[-1]},
                         {"DETAIL", "CONTROLS"})
        self.assertIn("target.id==id&&target.kind.action", self.source)
        self.assertIn("!canCommand(c,id)", self.source)
        for name in ("widget_queue", "widget_queue_controls"):
            layout = ET.parse(RES / "layout" / (name + ".xml")).getroot()
            action = next(x for x in layout.iter() if x.get(A + "id") == "@+id/widget_action")
            self.assertEqual(action.get(A+"layout_height"),"52dp" if name=="widget_queue" else "match_parent")
            self.assertGreaterEqual(int(action.get(A+"minHeight")[:-2]),48)

    def test_all_types_discovered_and_cache_pruned(self):
        self.assertIn("for(Kind kind:Kind.values())", self.source)
        self.assertIn("getAppWidgetIds(new ComponentName(c,kind.receiver))", self.source)
        self.assertIn("lastKeys.keySet().retainAll(live)", self.source)
        self.assertIn("if(target.kind.speed||target.kind.progress)count++", self.source)
        self.assertIn("if(!force&&key.equals(lastKeys.get(id))){unchanged.incrementAndGet();continue;}", self.source)

    def test_disabling_one_component_rechecks_other_types(self):
        disabled = self.source.split("public void onDisabled(Context c)", 1)[1].split("@Override", 1)[0]
        self.assertIn("targets=null;renderSafely(c,false)", disabled)
        self.assertNotIn("new Target[0]", disabled)

    def test_only_existing_services(self):
        self.assertEqual({x.get(A + "name") for x in self.manifest.findall("application/service")},
                         {"ru.home.video.DownloadService", "ru.home.video.SearchService"})


if __name__ == "__main__":
    unittest.main()



