"""Offline regression checks for the unchanged VideoDownloader v1.0.0 engine."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "python"))
import downloader


def fmt(fid, **changes):
    result = dict(format_id=fid, ext="mp4", url="https://cdn.example/video",
                  vcodec="avc1.640028", acodec="mp4a.40.2", height=720,
                  width=1280, protocol="https", filesize=1048576)
    result.update(changes)
    return result


class BaselineTests(unittest.TestCase):
    def test_allowed_sites(self):
        for host in ("vk.com", "vk.ru", "vkvideo.ru", "ok.ru", "rutube.ru", "m.ok.ru"):
            with self.subTest(host=host):
                downloader.validate("https://" + host + "/video")

    def test_rejects_non_https(self):
        with self.assertRaises(ValueError):
            downloader.validate("http://vk.com/video")

    def test_rejects_lookalike_hosts(self):
        for url in ("https://vk.com.example.org/video", "https://fakevk.com/video"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                downloader.validate(url)

    def test_rejects_embedded_credentials(self):
        with self.assertRaises(ValueError):
            downloader.validate("https://name:secret@vk.com/video")

    def test_vk_domain_normalization(self):
        self.assertEqual(downloader.normalize("https://vk.ru/video-1_2"), "https://vk.com/video-1_2")

    def test_ok_embed_normalization(self):
        self.assertEqual(downloader.normalize("https://m.ok.ru/videoembed/123/"), "https://ok.ru/video/123")

    def test_ok_clip_requires_unambiguous_movie(self):
        self.assertEqual(downloader.clip_movie_id('{"id":"12","movieId":"345"}', "12"), "345")
        with self.assertRaises(ValueError):
            downloader.clip_movie_id('{"id":"12","movieId":"345"},{"id":"12","movieId":"456"}', "12")

    def test_resume_options(self):
        opts = downloader.options()
        self.assertTrue(opts["continuedl"])
        self.assertFalse(opts["nopart"])
        self.assertGreater(opts["retries"], 0)
        self.assertGreater(opts["fragment_retries"], 0)

    def test_filters_drm_formats(self):
        results = downloader.formats({"formats": [fmt("ok"), fmt("protected", has_drm=True)]})
        self.assertEqual([json.loads(r[0])[0] for r in results], ["ok"])

    def test_audio_video_pairing(self):
        video = fmt("v", acodec="none")
        audio = fmt("a", ext="m4a", vcodec="none", abr=128)
        results = downloader.legacy_formats({"formats": [video, audio]})
        self.assertEqual([json.loads(r[0]) for r in results], [["v", "a"]])
        expanded = downloader.formats({"formats": [video, audio]})
        self.assertEqual([json.loads(r[0]) for r in expanded], [["v", "a"], ["v", None, "mp4", "video"], ["a", None, "m4a", "audio"]])

    def test_formats_sorted_by_resolution(self):
        low = fmt("low", height=360, width=640)
        high = fmt("high", height=1080, width=1920)
        results = downloader.formats({"formats": [low, high]})
        self.assertEqual([json.loads(r[0])[0] for r in results], ["high", "low"])


if __name__ == "__main__":
    unittest.main()
