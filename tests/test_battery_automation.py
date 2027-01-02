"""Offline integration contracts for the event-driven minimum-battery rule."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main/java/ru/home/video"


class BatteryAutomationTest(unittest.TestCase):
    def setUp(self):
        self.service = (MAIN / "DownloadService.java").read_text(encoding="utf-8")
        self.activity = (MAIN / "MainActivity.java").read_text(encoding="utf-8")

    def test_existing_receiver_reads_sticky_battery_level_and_scale(self):
        self.assertEqual(self.service.count("new IntentFilter(Intent.ACTION_BATTERY_CHANGED)"), 1)
        self.assertIn("batteryRegistered=true;readBattery(battery)", self.service)
        self.assertIn("BatteryManager.EXTRA_LEVEL,-1", self.service)
        self.assertIn("BatteryManager.EXTRA_SCALE,-1", self.service)
        self.assertIn("AutomationPolicy.UNKNOWN_BATTERY", self.service)

    def test_battery_events_only_pump_on_power_or_threshold_gate_change(self):
        self.assertIn("AutomationPolicy.batteryGateChanged", self.service)
        self.assertIn("(beforePower!=powered||gateChanged)&&foregroundReady&&!stopping", self.service)
        self.assertIn("if(batteryRegistered){try{unregisterReceiver(batteryReceiver)", self.service)

    def test_scheduler_uses_existing_automation_admission_and_cancel(self):
        self.assertIn("if(!schedule.allowed)return SchedulePolicy.WAIT", self.service)
        self.assertIn("prefs.getBoolean(BATTERY_MIN_ENABLED,false)", self.service)
        self.assertIn("prefs.getInt(BATTERY_MIN,AutomationPolicy.DEFAULT_MIN_BATTERY)", self.service)
        self.assertIn("AutomationPolicy.canAdmit(allow,networkReady,automation)", self.service)
        self.assertIn("w.cancel(AutomationPolicy.STOP)", self.service)
        self.assertIn("AutomationPolicy.isWait(reason)", self.service)

    def test_settings_default_disabled_persist_and_recheck(self):
        self.assertIn("getBoolean(DownloadService.BATTERY_MIN_ENABLED,false)", self.activity)
        self.assertIn("minimum.setMin(1);minimum.setMax(100)", self.activity)
        self.assertIn("putBoolean(DownloadService.BATTERY_MIN_ENABLED,battery.isChecked())", self.activity)
        self.assertIn("putInt(DownloadService.BATTERY_MIN,threshold).commit()", self.activity)
        self.assertIn("DownloadService.settingsChanged(this);QueueWidget.request(this)", self.activity)


if __name__ == "__main__":
    unittest.main()
