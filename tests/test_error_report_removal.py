"""Offline settings wiring checks; the device acceptance verifies actual rendering."""
from pathlib import Path
import unittest

ROOT=Path(__file__).resolve().parents[1]
MAIN=ROOT/"app/src/main/java/ru/home/video/MainActivity.java"

class ErrorReportRemovalTest(unittest.TestCase):
    def test_obsolete_public_report_removed(self):
        activity=MAIN.read_text(encoding="utf-8")
        for obsolete in ("Сообщить об ошибке","reportIssue(","GitHub Issues — публичный раздел","/issues/new"):
            self.assertNotIn(obsolete,activity)

    def test_local_diagnostics_remain_connected(self):
        activity=MAIN.read_text(encoding="utf-8")
        self.assertIn('Button queueLog=styled("Сохранить журнал очереди"',activity)
        self.assertIn('queueLog.setOnClickListener(v->exportQueueJournal())',activity)
        self.assertIn('Button log=styled("Сохранить журнал"',activity)
        self.assertIn('log.setOnClickListener(v->exportQueueJournal())',activity)
        self.assertIn('i.putExtra(Intent.EXTRA_TITLE,"queue_diagnostics.txt")',activity)
