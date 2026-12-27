"""Cancellation regression tests for VL-002/VL-003."""
import sys
import unittest
from pathlib import Path
from unittest.mock import MagicMock, Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "python"))
import downloader


class CancellationTests(unittest.TestCase):
    def test_wait_stops_on_cancel(self):
        cb = Mock()
        cb.cancelled.side_effect = [False, True]
        with patch.object(downloader.time, "sleep") as sleep:
            with self.assertRaisesRegex(RuntimeError, "отменена"):
                downloader.cancel_sleep(30, cb)
            self.assertEqual(sleep.call_count, 1)
            self.assertLessEqual(sleep.call_args.args[0], 0.25)

    def test_retry_delay_checks_cancel(self):
        cb = Mock()
        cb.cancelled.return_value = True
        with patch.object(downloader.time, "sleep") as sleep:
            for key in ("http", "fragment"):
                with self.assertRaisesRegex(RuntimeError, "отменена"):
                    downloader.options(cb)["retry_sleep_functions"][key](1)
            sleep.assert_not_called()

    def test_cancel_after_extraction(self):
        cb = Mock()
        cb.cancelled.side_effect = [False, True]
        ydl = MagicMock()
        ydl.__enter__.return_value = ydl
        ydl.extract_info.return_value = {"id": "test"}
        with patch.object(downloader.yt_dlp, "YoutubeDL", return_value=ydl):
            with self.assertRaisesRegex(RuntimeError, "отменена"):
                downloader.extract_one("https://rutube.ru/video/test/", cb)

    def test_cancel_during_failed_extraction_skips_backoff(self):
        cb = Mock()
        cb.cancelled.side_effect = [False, True]
        ydl = MagicMock()
        ydl.__enter__.return_value = ydl
        ydl.extract_info.side_effect = RuntimeError("timed out")
        with patch.object(downloader.yt_dlp, "YoutubeDL", return_value=ydl), patch.object(downloader.time, "sleep") as sleep:
            with self.assertRaisesRegex(RuntimeError, "отменена"):
                downloader.extract_one("https://rutube.ru/video/test/", cb)
            sleep.assert_not_called()

    def test_retry_delay_preserves_backoff(self):
        cb = Mock()
        cb.cancelled.return_value = False
        with patch.object(downloader.time, "sleep") as sleep:
            self.assertEqual(downloader.options(cb)["retry_sleep_functions"]["http"](1), 0)
            self.assertAlmostEqual(sum(c.args[0] for c in sleep.call_args_list), 2)
