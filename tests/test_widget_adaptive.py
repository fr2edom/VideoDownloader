"""Offline checks for adaptive rendering and event-only, selective widget work."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

MAIN=Path(__file__).resolve().parents[1]/'app/src/main'
JAVA=MAIN/'java/ru/home/video'
RES=MAIN/'res'
A='{http://schemas.android.com/apk/res/android}'
KINDS=('queue','queue_mini','queue_speed','queue_progress','queue_controls','home_add','home_library')

class WidgetAdaptiveTests(unittest.TestCase):
    def setUp(self):
        self.queue=(JAVA/'QueueWidget.java').read_text()
        self.config=(JAVA/'WidgetConfigActivity.java').read_text()

    def test_selective_event_dispatch(self):
        self.assertIn('enqueue(c,HOME)',self.queue)
        self.assertIn('enqueue(context,QUEUE)',self.queue)
        self.assertIn('DIRTY.getAndUpdate(value->value|mask)',self.queue)
        self.assertIn('if((mask&HOME)!=0)renderHome',self.queue)
        self.assertIn('if((mask&QUEUE)==0)return;',self.queue)
        self.assertIn('if(discover)mask|=ALL;',self.queue)

    def test_resize_only_invalidates_affected_instance(self):
        options=self.queue.split('public void onAppWidgetOptionsChanged',1)[1].split('@Override',1)[0]
        self.assertIn('lastKeys.remove(id);renderSafely(c,false)',options)
        self.assertNotIn('renderSafely(c,true)',options)
        update=self.queue.split('public void onUpdate',1)[1].split('@Override',1)[0]
        self.assertIn('for(int id:added)lastKeys.remove(id)',update)
        self.assertIn('layout.key()',self.queue)
        self.assertIn('unchanged.incrementAndGet();continue;',self.queue)

    def test_no_metrics_for_controls_only(self):
        self.assertIn('metrics|=t.kind.speed||t.kind.progress',self.queue)
        self.assertIn('new State(c,false)',self.queue)
        self.assertIn('speed=metrics?DownloadService.aggregateSpeed():0',self.queue)
        self.assertIn('if(metrics){\n                    DownloadMetrics.Snapshot',self.queue)

    def test_no_new_timer_and_interactive_sampling(self):
        self.assertNotIn('postDelayed',self.queue)
        self.assertIn('if(power==null||!power.isInteractive())return;',self.queue)
        self.assertIn('if(count==0)return;',self.queue)
        self.assertIn('sampleDue(lastSample,now,true,count,speed)',self.queue)
        for k in KINDS:
            self.assertEqual(ET.parse(RES/'xml'/('widget_'+k+'_info.xml')).getroot().get(A+'updatePeriodMillis'),'0')

    def test_adaptive_extras_are_not_saved_over_preferences(self):
        for phrase in ('appearance.volume&&kind.progress&&layout.volume',
                       'appearance.eta&&kind.progress&&layout.eta',
                       'kind.counts&&appearance.counts&&layout.counts',
                       'style.counts&&layout.libraryCount',
                       'appearance.graph&&layout.graph'):
            self.assertIn(phrase,self.queue)
        self.assertNotIn('WidgetAppearance.save',self.queue)
        self.assertIn('При уменьшении виджета дополнительные показатели скрываются',self.config)

    def test_adaptive_title_mark_and_short_actions(self):
        self.assertIn('layout.title?View.VISIBLE:View.GONE',self.queue)
        self.assertIn('layout.compact?"Вставить":"Вставить ссылку"',self.queue)
        self.assertIn('layout.twoLineControl',self.queue)
        for k in KINDS[:4]:
            layout=ET.parse(RES/'layout'/('widget_'+k+'.xml')).getroot()
            self.assertIn('@+id/widget_mark',{x.get(A+'id') for x in layout.iter()})
        self.assertIn('@drawable/ic_vidlode_notification',(RES/'layout/widget_home_library.xml').read_text())

    def test_unknown_progress_not_misrepresented(self):
        self.assertIn('percent<0?View.GONE:View.VISIBLE',self.queue)
        self.assertIn('percent>=0?"≈ "+percent+"%"',self.queue)
        self.assertIn('percent<0?shownProgress:',self.queue)

    def test_on_demand_diagnostics_no_persistent_sampling(self):
        diag=(JAVA/'QueueDiagnostics.java').read_text()
        self.assertIn('QueueWidget.diagnostics()',diag)
        self.assertIn('hostUpdates=',self.queue)
        self.assertIn('unchangedSkipped=',self.queue)
        self.assertIn('since process start',self.queue)
        self.assertNotIn('QueueDiagnostics.log',self.queue)

if __name__=='__main__':unittest.main()
