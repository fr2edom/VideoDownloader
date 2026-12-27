"""Offline regression checks for metadata and metric callbacks."""
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import MagicMock, Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "python"))
import downloader


def fmt(fid, **changes):
    result = dict(format_id=fid, ext="mp4", url="https://cdn.example/video",
                  vcodec="avc1", acodec="mp4a.40.2", height=720, protocol="https")
    result.update(changes)
    return result


class MetricsTests(unittest.TestCase):
    def test_paired_size_sums_both_streams(self):
        info = {"formats": [fmt("v", filesize=1000), fmt("a", filesize_approx=200)]}
        self.assertEqual(downloader.selected_size(info, json.dumps(["v", "a"])), 1200)

    def test_unknown_audio_size_is_not_zero_total(self):
        info = {"formats": [fmt("v", filesize=1000), fmt("a")]}
        self.assertEqual(downloader.selected_size(info, json.dumps(["v", "a"])), 0)

    def test_inspect_returns_estimated_size(self):
        info = {"id": "test", "formats": [fmt("v", filesize_approx=1234)]}
        with patch.object(downloader, "extract", return_value=info):
            result = json.loads(downloader._inspect("https://rutube.ru/video/test/"))
        self.assertEqual(result["formats"][0]["size"], 1234)

    def test_retry_hook_reports_attempt(self):
        cb = Mock()
        cb.cancelled.return_value = False
        with patch.object(downloader.time, "sleep"):
            self.assertEqual(downloader.options(cb)["retry_sleep_functions"]["http"](1), 0)
        cb.retry.assert_called_once_with()

    def test_download_reports_stream_size_and_completion(self):
        cb = Mock()
        cb.cancelled.return_value = False
        info = {"id": "test", "formats": [fmt("v", filesize=10)]}
        ydl = MagicMock()
        ydl.__enter__.return_value = ydl
        with tempfile.TemporaryDirectory() as directory:
            dest = Path(directory) / "video.mp4"
            dest.write_bytes(b"0123456789")
            ydl.prepare_filename.return_value = str(dest)
            ydl.process_ie_result.return_value = {}
            with patch.object(downloader, "extract", return_value=info), patch.object(downloader.yt_dlp, "YoutubeDL", return_value=ydl):
                result = downloader._download("https://rutube.ru/video/test/", json.dumps(["v", None]), directory, cb)
            self.assertEqual(result, str(dest))
            cb.configure.assert_called_once_with(False, 10, 0)
            cb.beginStream.assert_called_once_with(0)
            cb.streamFinished.assert_called_once_with(0, 10)
