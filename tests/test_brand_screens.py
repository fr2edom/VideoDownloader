"""Offline screen wiring contracts; rendering is accepted on Android hardware."""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT=pathlib.Path(__file__).resolve().parents[1]
MAIN=ROOT/'app/src/main'
JAVA=MAIN/'java/ru/home/video'

class BrandScreensTests(unittest.TestCase):
    def setUp(self):
        self.brand=(JAVA/'BrandUi.java').read_text()
        self.stats=(JAVA/'StatsScreen.java').read_text()
        self.config=(JAVA/'WidgetConfigActivity.java').read_text()

    def test_shared_brand_components(self):
        for screen in (self.stats,self.config):
            for expected in ('BrandUi.header','BrandUi.card','BrandUi.button','BrandUi.actions','BrandUi.insets','BrandUi.BACKGROUND'):
                self.assertIn(expected,screen)
            self.assertNotIn('new Button(',screen)
        for expected in ('ic_vidlode_notification','0xff80b82d','setCornerRadius','RippleDrawable','setAllCaps(false)'):
            self.assertIn(expected,self.brand)

    def test_statistics_sections_and_data(self):
        for label in ('График скорости','Время и события','Характеристики файла','Параметры загрузки','Хронология и изменения лимитов'):
            self.assertIn('title("'+label+'",b)',self.stats)
        for label in ('Состояние','Источник','Категория','Получено','Получено за все попытки (оценка)','Средняя скорость (оценка)','Пиковая скорость','Повторные попытки','Последний тип соединения','Последний приоритет'):
            self.assertIn('line("'+label+'",',self.stats)
        self.assertIn('b.append(label).append(": ").append(value)',self.stats)
        self.assertIn('OutputStream out=a.getContentResolver().openOutputStream(uri)',self.stats)

    def test_chart_and_toolbar_actions(self):
        for expected in ('v->dialog.dismiss()','v->refresh()','v->export()','graph.zoom(false)','graph.zoom(true)','graph.reset();position.setProgress(1000)','graph.position(p/1000f)','new SpeedGraph(a)','paint.measureText(ByteFormat.rate(max*i/4.0))'):
            self.assertIn(expected,self.stats)
        self.assertIn('panel.addView(graph',self.stats)

    def test_adaptive_scroll_layout(self):
        for screen in (self.config,self.stats):
            self.assertIn('new ScrollView(',screen)
            self.assertIn('new LinearLayout.LayoutParams(-1,0,1)',screen)
            self.assertIn('config.fontScale>=1.35f',screen)
            self.assertIn('boolean stacked=',screen)
        self.assertIn('new LinearLayout.LayoutParams(0,-2,1)',self.brand)
        self.assertIn('Build.VERSION.SDK_INT>=30',self.brand)

    def test_configuration_row_choices_and_switches(self):
        for expected in ('"Оформление"','"Отображение"','"Управление"','BrandUi.choice','RadioGroup.VERTICAL:RadioGroup.HORIZONTAL','new Switch(this)','setChecked(checked)','setThumbTintList','setTrackTintList'):
            self.assertIn(expected,self.config)
        self.assertIn('group.check(group.getChildAt(current).getId())',self.config)
        self.assertIn('android.R.attr.state_checked',self.brand)

    def test_configuration_preserves_transaction(self):
        for expected in ('WidgetAppearance.read(this,widgetId)','WidgetAppearance.save(this,widgetId,draft())','cancel.setOnClickListener(v->finish())','reset.setOnClickListener(v->applyToForm(WidgetStyle.defaults()))','out.putString("draft",draft().key())'):
            self.assertIn(expected,self.config)
        self.assertEqual(self.config.count('WidgetAppearance.save('),1)

    def test_icons_valid(self):
        for icon in ('ui_back','ui_refresh'):
            tree=ET.parse(MAIN/'res/drawable'/f'{icon}.xml')
            self.assertEqual(tree.getroot().tag,'vector')
            self.assertEqual(len(tree.findall('path')),1)

if __name__=='__main__':unittest.main()
