"""Static launcher/configuration contract; actual menu is verified on device."""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT=pathlib.Path(__file__).resolve().parents[1]
MAIN=ROOT/'app/src/main'
RES=MAIN/'res'
JAVA=MAIN/'java/ru/home/video'
A='{http://schemas.android.com/apk/res/android}'
NAMES=('widget_queue','widget_queue_mini','widget_queue_progress','widget_queue_speed','widget_queue_controls','widget_home_add','widget_home_library')

class WidgetConfigurationTests(unittest.TestCase):
    def setUp(self):
        self.cfg=(JAVA/'WidgetConfigActivity.java').read_text()
        self.widget=(JAVA/'QueueWidget.java').read_text()
        self.appearance=(JAVA/'WidgetAppearance.java').read_text()

    def test_all_seven_configurable(self):
        for name in NAMES:
            xml=ET.parse(RES/'xml'/f'{name}_info.xml').getroot()
            self.assertEqual(xml.get(A+'configure'),'ru.home.video.WidgetConfigActivity')
            self.assertEqual(set(xml.get(A+'widgetFeatures').split('|')),{'reconfigurable','configuration_optional'})
            self.assertEqual(xml.get(A+'updatePeriodMillis'),'0')

    def test_manifest_config_activity(self):
        manifest=ET.parse(MAIN/'AndroidManifest.xml').getroot()
        activity=next(x for x in manifest.findall('application/activity') if x.get(A+'name')=='ru.home.video.WidgetConfigActivity')
        self.assertEqual(activity.get(A+'exported'),'true')
        self.assertIn('android.appwidget.action.APPWIDGET_CONFIGURE',
            [x.get(A+'name') for x in activity.findall('intent-filter/action')])
        self.assertNotIn('android.intent.category.LAUNCHER',
            [x.get(A+'name') for x in activity.findall('intent-filter/category')])

    def test_validated_widget_lifecycle(self):
        self.assertIn('getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID',self.cfg)
        self.assertIn('setResult(RESULT_CANCELED,result())',self.cfg)
        self.assertIn('kind=QueueWidget.kindForId(this,widgetId)',self.cfg)
        self.assertIn('if(kind==null){finish();return;}',self.cfg)
        self.assertIn('if(QueueWidget.kindForId(this,widgetId)!=kind)',self.cfg)
        self.assertIn('getAppWidgetInfo(id)',self.widget)
        self.assertIn('equals(info.provider)',self.widget)
        self.assertLess(self.cfg.index('QueueWidget.configurationChanged(this,widgetId)'),self.cfg.index('setResult(RESULT_OK,result())'))

    def test_cancel_reset_and_draft(self):
        self.assertIn('cancel.setOnClickListener(v->finish())',self.cfg)
        self.assertIn('reset.setOnClickListener(v->applyToForm(WidgetStyle.defaults()))',self.cfg)
        self.assertEqual(self.cfg.count('WidgetAppearance.save('),1)
        self.assertIn('save.setOnClickListener(v->save())',self.cfg)
        self.assertIn('out.putString("draft",draft().key())',self.cfg)

    def test_type_specific_controls(self):
        self.assertIn('if(kind.progress)',self.cfg)
        self.assertIn('if(kind.counts)counts=check',self.cfg)
        self.assertIn('if(kind==QueueWidget.Kind.SPEED)graph=check',self.cfg)
        self.assertIn('if(kind!=QueueWidget.Kind.CONTROLS)colors=check',self.cfg)
        self.assertIn('if(kind.action||kind==QueueWidget.Kind.ADD)',self.cfg)

    def test_isolated_rendering(self):
        self.assertIn('WidgetAppearance.read(c,t.id)',self.widget)
        self.assertIn('WidgetAppearance appearance=styles.get(id)',self.widget)
        self.assertIn('if(style.graph&&graphFits(t,scale))hasGraph=true',self.widget)
        self.assertIn('graphs.get(accent)',self.widget)
        self.assertIn('appearance.actionBackground()',self.widget)
        self.assertIn('appearance.key()+"|"+(kind==Kind.CONTROLS?"":tone)',self.widget)
        self.assertIn('lastKeys.remove(id);renderSafely(c,false)',self.widget)

    def test_specific_instance_fallback(self):
        self.assertIn('QueueWidget.configurationTargets(c)',self.appearance)
        self.assertIn('targets[index].id',self.appearance)
        self.assertIn('AppWidgetManager.ACTION_APPWIDGET_CONFIGURE',self.appearance)

    def test_action_opacity_resources(self):
        for opacity,alpha in ((85,'D9'),(65,'A6')):
            name=f'widget_action_{opacity}'
            color=ET.parse(RES/'drawable'/f'{name}.xml').getroot().find('solid').get(A+'color')
            self.assertEqual(color[1:3],alpha)
            self.assertIn('R.drawable.'+name,self.appearance)

if __name__=='__main__':unittest.main()

