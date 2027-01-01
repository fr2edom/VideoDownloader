"""Launcher, privacy and rendering contracts for the alpha02 home shortcuts."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

MAIN=Path(__file__).resolve().parents[1]/'app/src/main'
JAVA=MAIN/'java/ru/home/video'
RES=MAIN/'res'
A='{http://schemas.android.com/apk/res/android}'

class HomeWidgetTests(unittest.TestCase):
    def setUp(self):
        self.queue=(JAVA/'QueueWidget.java').read_text()
        self.main=(JAVA/'MainActivity.java').read_text()
        self.config=(JAVA/'WidgetConfigActivity.java').read_text()
        self.history=(JAVA/'HistoryStore.java').read_text()
        self.home=self.queue.split('private static void renderHome(',1)[1].split('private static void render(Context',1)[0]
        self.paste=self.main.split('private void pasteFromWidget()',1)[1].split('@Override public void onWindowFocusChanged',1)[0]

    def test_two_providers_and_layouts(self):
        manifest=ET.parse(MAIN/'AndroidManifest.xml').getroot()
        for cls,kind,cols,ids in (
                ('Add','add',4,{'widget_root','widget_manual','widget_paste'}),
                ('Library','library',2,{'widget_root','widget_title','widget_library_count','widget_library_mark'})):
            r=next(r for r in manifest.findall('application/receiver') if r.get(A+'name')=='ru.home.video.QueueWidget$'+cls)
            self.assertEqual(r.get(A+'exported'),'false')
            self.assertEqual(r.find('meta-data').get(A+'resource'),'@xml/widget_home_'+kind+'_info')
            p=ET.parse(RES/'xml'/('widget_home_'+kind+'_info.xml')).getroot()
            self.assertEqual(p.get(A+'targetCellWidth'),str(cols))
            self.assertEqual(p.get(A+'targetCellHeight'),'1')
            self.assertEqual(p.get(A+'updatePeriodMillis'),'0')
            self.assertEqual(p.get(A+'initialLayout'),'@layout/widget_home_'+kind)
            self.assertEqual(p.get(A+'configure'),'ru.home.video.WidgetConfigActivity')
            ui=ET.parse(RES/'layout'/('widget_home_'+kind+'.xml')).getroot()
            self.assertEqual({x.get(A+'id').removeprefix('@+id/') for x in ui.iter() if x.get(A+'id')},ids)

    def test_manual_paste_and_media_have_separate_immutable_intents(self):
        for action,code in [('OPEN_ADD',92),('OPEN_PASTE',93),('OPEN_LIBRARY',94)]:
            self.assertIn(f'open(c,{action},{code})',self.home)
        self.assertIn('PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT',self.queue)
        self.assertIn('setOnClickPendingIntent(R.id.widget_manual,manual)',self.home)

    def test_foreground_clipboard_only(self):
        self.assertNotIn('ClipboardManager',self.queue)
        self.assertIn('!widgetPastePending||!hasWindowFocus()',self.paste)
        self.assertLess(self.paste.index('widgetPastePending=false'),self.paste.index('getPrimaryClip()'))
        self.assertLess(self.paste.index('if(busy)'),self.paste.index('getPrimaryClip()'))
        self.assertIn('if(focused)pasteFromWidget()',self.main)
        self.assertIn('widgetPastePending=true;url.post(()->pasteFromWidget())',self.main)

    def test_paste_validation_and_no_automatic_transfer(self):
        self.assertIn('candidate=supportedLink(clip.getItemAt(0).getText())',self.paste)
        self.assertIn('if(candidate!=null)url.setText(candidate)',self.paste)
        self.assertIn('"https".equalsIgnoreCase(parsed.getScheme())',self.main)
        self.assertIn('host.equals(domain)||host.endsWith("."+domain)',self.main)
        for forbidden in ('lookup()', 'startQueue()', 'save()', 'QueueStore.add', 'requestStart','coerceToText'):
            self.assertNotIn(forbidden,self.paste)

    def test_no_paste_after_navigation_or_background(self):
        self.assertIn('setIntent(intent);widgetPastePending=false',self.main)
        self.assertIn('void selectManager(boolean media){\n  widgetPastePending=false;',self.main)
        self.assertIn('void onStop(){widgetPastePending=false;',self.main)
        self.assertIn('QueueWidget.OPEN_LIBRARY.equals(a)){selectManager(true);}',self.main)

    def test_no_queue_snapshot_for_home_only(self):
        render=self.queue.split('private static void render(Context',1)[1]
        self.assertIn('if(!t.kind.home())queueTargets.add(t)',render)
        self.assertLess(render.index('if(installed.length==0)'),render.index('new State(c,metrics)'))
        self.assertNotIn('DownloadService',self.home)

    def test_media_count_event_and_no_file_scan(self):
        self.assertIn('force||libraryDirty',self.home)
        self.assertIn('HistoryStore.widgetCount(c)',self.home)
        self.assertIn('if(needCount&&',self.home)
        self.assertIn('QueueWidget.historyChanged(c)',self.history)
        self.assertIn('libraryCount<0?"Нет данных":"Записей: "+libraryCount',self.home)
        self.assertIn('raw.equals(validatedRaw)?validatedCount:-1',self.history)
        for forbidden in ('MediaMetadataRetriever','getContentResolver','FileInputStream','postDelayed'):
            self.assertNotIn(forbidden,self.home)

    def test_independent_appearance_and_no_queue_controls(self):
        self.assertIn('WidgetAppearance.read(c,t.id)',self.home)
        self.assertIn('style.actionBackground()',self.home)
        self.assertIn('showCount?View.VISIBLE:View.GONE',self.home)
        self.assertIn('if(!kind.home()&&kind!=QueueWidget.Kind.CONTROLS)',self.config)
        self.assertIn('if(kind==QueueWidget.Kind.LIBRARY)',self.config)
        self.assertIn('if(kind.action||kind==QueueWidget.Kind.ADD)',self.config)
        self.assertIn('target.id==id&&target.kind.action',self.queue)

if __name__=='__main__':unittest.main()

