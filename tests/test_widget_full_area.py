"""Static full-area and host-driven autosizing contracts; real launcher still needs acceptance."""
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

MAIN=Path(__file__).resolve().parents[1]/"app/src/main"
RES=MAIN/"res"
A="{http://schemas.android.com/apk/res/android}"
KINDS=("queue","queue_mini","queue_speed","queue_progress","queue_controls","home_add","home_library")

class WidgetFullAreaTests(unittest.TestCase):
    def setUp(self):
        self.layouts={kind:ET.parse(RES/"layout"/f"widget_{kind}.xml").getroot() for kind in KINDS}
        self.source=(MAIN/"java/ru/home/video/QueueWidget.java").read_text()
    def view(self,kind,id):
        return next(v for v in self.layouts[kind].iter() if v.get(A+"id")=="@+id/"+id)
    def test_fill_both_axes_of_host(self):
        for kind,layout in self.layouts.items():
            for node in (layout,self.view(kind,"widget_root")):
                with self.subTest(kind=kind,tag=node.tag):
                    self.assertEqual(node.get(A+"layout_height"),"match_parent")
                    self.assertEqual(node.get(A+"layout_width"),"match_parent")
                    self.assertNotEqual(node.get(A+"layout_gravity"),"top")
    def test_every_visible_text_has_autosize_bounds(self):
        for kind,layout in self.layouts.items():
            for v in layout.iter("TextView"):
                with self.subTest(kind=kind,id=v.get(A+"id")):
                    self.assertEqual(v.get(A+"autoSizeTextType"),"uniform")
                    lower=int(v.get(A+"autoSizeMinTextSize")[:-2])
                    upper=int(v.get(A+"autoSizeMaxTextSize")[:-2])
                    self.assertGreaterEqual(lower,9)
                    self.assertGreaterEqual(upper,28)
                    self.assertGreater(upper,lower)
                    self.assertEqual(v.get(A+"autoSizeStepGranularity"),"1sp")
                    self.assertNotEqual(v.get(A+"layout_height"),"wrap_content")
    def test_vertical_weights_allocate_space_to_content_not_empty_spacers(self):
        for kind,layout in self.layouts.items():
            for v in layout.iter("LinearLayout"):
                if v.get(A+"orientation")=="vertical":
                    for child in v:
                        h=child.get(A+"layout_height")
                        self.assertIn(h,("match_parent","0dp"),kind)
                        if h=="0dp":
                            self.assertGreater(float(child.get(A+"layout_weight")),0)
                            self.assertTrue(child.get(A+"id") or len(child)>0)
    def test_speed_is_prominent_and_not_manually_reset(self):
        for kind in ("queue","queue_mini","queue_speed"):
            v=self.view(kind,"widget_speed")
            self.assertGreaterEqual(int(v.get(A+"autoSizeMaxTextSize")[:-2]),48)
            self.assertEqual(v.get(A+"maxLines"),"1")
        self.assertNotIn("setTextViewTextSize(R.id.widget_speed",self.source)
    def test_buttons_expand_with_parent_and_keep_target(self):
        for kind,id in (("queue","widget_action"),("queue_controls","widget_action"),("home_add","widget_manual"),("home_add","widget_paste")):
            v=self.view(kind,id)
            self.assertEqual(v.get(A+"layout_height"),"match_parent")
            self.assertGreaterEqual(int(v.get(A+"minHeight")[:-2]),48)
            self.assertEqual(v.get(A+"gravity"),"center")
    def test_hidden_header_and_progress_details_reallocate_space(self):
        for kind in ("queue","queue_mini","queue_speed"):
            self.assertEqual(self.view(kind,"widget_header").get(A+"layout_height"),"0dp")
        self.assertIn("if(kind!=Kind.PROGRESS)v.setViewVisibility(R.id.widget_header,layout.title?View.VISIBLE:View.GONE)",self.source)
        self.assertIn("if(kind==Kind.PROGRESS)v.setViewVisibility(R.id.widget_details,showVolume||showEta?View.VISIBLE:View.GONE)",self.source)
        self.assertEqual(self.view("queue_progress","widget_details").get(A+"layout_height"),"0dp")
    def test_no_repeated_status_or_fabricated_progress(self):
        self.assertIn("boolean showProgressText=!kind.status||!progressText.equals(status)",self.source)
        self.assertIn("setViewVisibility(R.id.widget_progress_text,showProgressText?View.VISIBLE:View.GONE)",self.source)
        self.assertIn("percent<0?View.GONE:View.VISIBLE",self.source)
        self.assertIn("!kind.status",self.source)
    def test_graph_and_progress_fill_weighted_lanes(self):
        for kind in ("queue","queue_mini","queue_progress"):
            bar=self.view(kind,"widget_progress")
            self.assertEqual(bar.get(A+"layout_height"),"0dp")
            self.assertGreater(float(bar.get(A+"layout_weight")),0)
        graph=self.view("queue_speed","widget_graph")
        self.assertEqual(graph.get(A+"layout_height"),"0dp")
        self.assertGreater(float(graph.get(A+"layout_weight")),0)
    def test_no_new_polling_or_provider_size_changes(self):
        for kind in KINDS:
            p=ET.parse(RES/"xml"/f"widget_{kind}_info.xml").getroot()
            self.assertEqual(p.get(A+"updatePeriodMillis"),"0")
            self.assertEqual(p.get(A+"resizeMode"),"horizontal|vertical")
        self.assertNotIn("postDelayed",self.source)
        self.assertIn("if(power==null||!power.isInteractive())return;",self.source)

if __name__=="__main__":unittest.main()
