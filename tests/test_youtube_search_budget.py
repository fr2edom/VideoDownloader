"""Offline tests for provider-scoped search budgets; no network or download."""
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock
sys.path.insert(0,str(Path(__file__).resolve().parents[1] / "app/src/main/python"))
from search_policy import SearchBudget, SearchRejected


class YouTubeSearchBudgetTest(unittest.TestCase):
    def setUp(self):
        self.now=0
        self.cb=Mock()
        self.cb.cancelled.return_value=False

    def budget(self, youtube=True):
        return SearchBudget(self.cb,clock=lambda:self.now,youtube=youtube)

    def test_youtube_time_and_attempt_limits(self):
        b=self.budget()
        self.assertEqual(b.timeout(),7)
        b.begin()
        self.assertTrue(b.retry("dns"))
        b.begin()
        self.assertFalse(b.retry("dns"))
        with self.assertRaisesRegex(SearchRejected,"timeout"):
            b.begin()
        self.assertEqual([x.args[0] for x in self.cb.attempt.call_args_list],[1,2])

    def test_terminal_access_failure_not_retried(self):
        b=self.budget()
        b.begin()
        for reason in ("bot_verification","auth_required","members_only","age_restricted","protected","geo_restricted"):
            self.assertFalse(b.retry(reason))

    def test_deadline_and_cancellation(self):
        b=self.budget()
        self.now=24
        self.assertEqual(b.timeout(),1)
        self.now=25
        with self.assertRaisesRegex(SearchRejected,"timeout"):
            b.check()
        self.cb.cancelled.return_value=True
        with self.assertRaisesRegex(SearchRejected,"cancelled"):
            b.check()

    def test_non_youtube_unchanged(self):
        b=self.budget(False)
        self.assertEqual(b.timeout(),10)
        for _ in range(3):b.begin()
        self.assertFalse(b.can_attempt())
        self.now=54
        self.assertEqual(b.timeout(),1)
