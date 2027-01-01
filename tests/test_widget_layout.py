"""Offline regression: compact queue widget XML and RemoteViews contract."""
import pathlib
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
A = "{http://schemas.android.com/apk/res/android}"


class WidgetLayoutTests(unittest.TestCase):
    def setUp(self):
        self.provider = ET.parse(RES / "xml/widget_queue_info.xml").getroot()
        self.layout = ET.parse(RES / "layout/widget_queue.xml").getroot()
        self.card = next(node for node in self.layout.iter()
                         if node.get(A + "id") == "@+id/widget_root")

    def test_compact_default(self):
        self.assertEqual(self.provider.get(A + "targetCellWidth"), "4")
        self.assertEqual(self.provider.get(A + "targetCellHeight"), "2")
        self.assertLessEqual(int(self.provider.get(A + "minHeight")[:-2]), 140)

    def test_weighted_rows_are_actual_content(self):
        for parent in self.layout.iter("LinearLayout"):
            if parent.get(A+"orientation")=="vertical":
                for child in parent:
                    if child.get(A+"layout_height")=="0dp":
                        self.assertGreater(float(child.get(A+"layout_weight")),0)
                        self.assertTrue(child.get(A+"id") or len(child)>0)

    def test_card_fills_existing_large_host(self):
        self.assertEqual(self.card.get(A+"layout_height"),"match_parent")
        self.assertEqual(self.card.get(A+"layout_width"),"match_parent")

    def test_all_remoteviews_references_exist(self):
        source = (ROOT / "app/src/main/java/ru/home/video/QueueWidget.java").read_text(encoding="utf-8")
        ids = {x.get(A + "id", "").removeprefix("@+id/") for x in self.layout.iter()}
        self.assertTrue((set(re.findall(r"R\.id\.(widget_\w+)", source.split("private static void render(Context",1)[1])) - {"widget_graph","widget_details"}).issubset(ids))
        self.assertNotIn("widget_held", ids)

    def test_action_and_metrics_share_one_row(self):
        action = next(x for x in self.layout.iter() if x.get(A + "id") == "@+id/widget_action")
        parent = next(x for x in self.layout.iter() if action in list(x))
        self.assertEqual(parent.get(A + "orientation"), "horizontal")
        self.assertEqual(action.get(A+"layout_height"),"match_parent")
        self.assertGreaterEqual(int(action.get(A+"minHeight")[:-2]),48)
        self.assertTrue(any(x.get(A + "id") == "@+id/widget_speed" for x in parent.iter()))

    def test_event_updates_unchanged(self):
        self.assertEqual(self.provider.get(A + "updatePeriodMillis"), "0")


if __name__ == "__main__":
    unittest.main()



