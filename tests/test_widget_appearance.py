"""Static resource/renderer contract. Runtime host layout is a device check."""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT=pathlib.Path(__file__).resolve().parents[1]
MAIN=ROOT/'app/src/main'
RES=MAIN/'res'
JAVA=MAIN/'java/ru/home/video'
A='{http://schemas.android.com/apk/res/android}'
NAMES=('widget_queue','widget_queue_mini','widget_queue_progress','widget_queue_speed','widget_queue_controls')

class WidgetAppearanceTests(unittest.TestCase):
    def setUp(self):
        self.source=(JAVA/'QueueWidget.java').read_text()
        self.appearance=(JAVA/'WidgetAppearance.java').read_text()

    def ids(self,name):
        return {x.get(A+'id','').removeprefix('@+id/') for x in ET.parse(RES/'layout'/f'{name}.xml').getroot().iter()}

    def test_no_clock_and_optional_fields(self):
        for name in NAMES:
            ids=self.ids(name)
            self.assertNotIn('widget_updated',ids)
            self.assertEqual('widget_title' in ids,name!='widget_queue_controls')
            for field in ('widget_volume','widget_eta'):
                self.assertEqual(field in ids,name in NAMES[:3])
            self.assertEqual('widget_graph' in ids,name=='widget_queue_speed')

    def test_theme_and_opacity_resources(self):
        for theme in ('dark','light','black'):
            for opacity,alpha in ((100,'FF'),(85,'D9'),(65,'A6')):
                name='widget_queue_background' if (theme,opacity)==('dark',100) else f'widget_{theme}_{opacity}'
                color=ET.parse(RES/'drawable'/f'{name}.xml').getroot().find('solid').get(A+'color')
                self.assertIn('R.drawable.'+name,self.appearance)
                if len(color)==9:self.assertEqual(color[1:3],alpha)
                else:self.assertEqual(opacity,100)

    def test_resize_keeps_minimum_and_event_updates(self):
        for name in NAMES:
            p=ET.parse(RES/'xml'/f'{name}_info.xml').getroot()
            self.assertEqual(p.get(A+'resizeMode'),'horizontal|vertical')
            self.assertEqual(p.get(A+'minWidth'),p.get(A+'minResizeWidth'))
            self.assertEqual(p.get(A+'minHeight'),p.get(A+'minResizeHeight'))
            self.assertEqual(p.get(A+'updatePeriodMillis'),'0')
        self.assertIn('onAppWidgetOptionsChanged',self.source)

    def test_preferences_and_update(self):
        self.assertIn('getSharedPreferences("widget_appearance"',self.appearance)
        self.assertIn('WidgetAppearance.show(this)',(JAVA/'MainActivity.java').read_text())
        self.assertIn('putString(instanceKey(id),style.key())',self.appearance)
        self.assertIn('getString(instanceKey(id),null)',self.appearance)
        self.assertIn('remove(instanceKey(id))',self.appearance)
        self.assertIn('WidgetAppearance.read(c,t.id)',self.source)
        self.assertIn('WidgetAppearance.remove(c,id)',self.source)
        self.assertNotIn('.clear()',self.appearance)
        self.assertIn('legacy(p)',self.appearance)

    def test_graph_is_bounded_and_interactive(self):
        self.assertIn('speedHistory.size()>=12',self.source)
        self.assertIn('now-graphSample<QueueWidgetPolicy.SAMPLE_MS',self.source)
        self.assertIn('!enabled||!transferring||!interactive',self.source)
        self.assertIn('speedHistory.size()>=2',self.source)
        self.assertIn('kind==Kind.SPEED',self.source)
        self.assertNotIn('postDelayed',self.source)

    def test_completion_requires_actual_queue_complete(self):
        store=(JAVA/'QueueStore.java').read_text()
        complete=store.split('static synchronized void complete(',1)[1].split('\n',1)[0]
        remove=store.split('static synchronized void remove(',1)[1].split('\n',1)[0]
        self.assertIn('if(a.isEmpty()){QueueWidget.queueCompleted()',complete)
        self.assertNotIn('queueCompleted',remove)
        self.assertIn('queueChanged(){queueFinished=false;}',self.source)

if __name__=='__main__':unittest.main()

