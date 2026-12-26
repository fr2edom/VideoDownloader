"""Regression for VL-001: transient transport failure during HLS download."""
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch, Mock, MagicMock

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "python"))
import downloader


class DownloadRetryTests(unittest.TestCase):
    def run_case(self, effects, cancelled=False):
        info = {"id": "test", "formats": [{
            "format_id": "hls-720", "ext": "mp4", "url": "https://cdn.example/playlist.m3u8",
            "vcodec": "avc1", "acodec": "mp4a.40.2", "height": 720,
            "protocol": "m3u8_native"
        }]}
        callback = Mock()
        callback.cancelled.return_value = False
        attempts = []
        def process(value, download):
            attempts.append(value)
            if cancelled:
                callback.cancelled.return_value = True
            effect = effects[min(len(attempts)-1, len(effects)-1)]
            if isinstance(effect, Exception):
                raise effect
            return effect
        ydl = MagicMock()
        ydl.__enter__.return_value = ydl
        ydl.process_ie_result.side_effect = process
        ydl.prepare_filename.return_value = "video.mp4"
        with tempfile.TemporaryDirectory() as directory, \
             patch.object(downloader, "extract", return_value=info), \
             patch.object(downloader.yt_dlp, "YoutubeDL", return_value=ydl) as factory, \
             patch.object(downloader.time, "sleep"):
            error = None
            result = None
            try:
                result = downloader._download("https://rutube.ru/video/test/", json.dumps(["hls-720", None]), directory, callback)
            except RuntimeError as exc:
                error = exc
            opts = [call.args[0] for call in factory.call_args_list]
            return result, error, attempts, opts

    def test_tls_timeout_then_success(self):
        result, error, attempts, opts = self.run_case([RuntimeError("ERROR: _ssl.c:993: The handshake operation timed out"), {}])
        self.assertIsNone(error)
        self.assertEqual(result, "video.mp4")
        self.assertEqual(len(attempts), 2)
        self.assertEqual(opts[0]["outtmpl"], opts[1]["outtmpl"])
        self.assertEqual(opts[0]["format"], opts[1]["format"])
        self.assertTrue(all(o["continuedl"] and not o["nopart"] for o in opts))

    def test_permanent_error_is_not_retried(self):
        _, error, attempts, _ = self.run_case([RuntimeError("HTTP Error 403: Forbidden")])
        self.assertIsNotNone(error)
        self.assertEqual(len(attempts), 1)

    def test_certificate_failure_is_not_retried(self):
        _, error, attempts, _ = self.run_case([RuntimeError("certificate verify failed: timed out")])
        self.assertIsNotNone(error)
        self.assertEqual(len(attempts), 1)

    def test_timeout_retry_is_bounded(self):
        _, error, attempts, _ = self.run_case([RuntimeError("The handshake operation timed out")])
        self.assertIsNotNone(error)
        self.assertEqual(len(attempts), 3)

    def test_cancel_during_failure_stops_retry(self):
        _, error, attempts, _ = self.run_case([RuntimeError("The handshake operation timed out")], cancelled=True)
        self.assertIsNotNone(error)
        self.assertEqual(len(attempts), 1)
