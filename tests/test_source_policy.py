"""Offline cross-language URL-policy tests: these are synthetic identifiers."""
import sys
import unittest
from pathlib import Path
from urllib.parse import urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from source_policy import preflight, source, operation_preflight, tiktok_video_url


class SourcePolicyTests(unittest.TestCase):
    def test_shared_url_vectors(self):
        for line in Path(__file__).with_name('source_policy_vectors.tsv').read_text(encoding='utf-8').splitlines():
            if line.startswith('#') or not line:
                continue
            url, site, reason = line.split('\t')
            with self.subTest(url=url):
                self.assertEqual(source(urlsplit(url).hostname), site)
                self.assertEqual(preflight(url), '' if reason == '-' else reason)
                operation = reason if reason == 'invalid' else {'youtube': 'source_deferred', 'dailymotion': 'source_removed'}.get(site, '' if reason == '-' else reason)
                self.assertEqual(operation_preflight(url), operation)

    def test_malformed_urls(self):
        for url in ('', 'not_a_url', 'https://[broken', 'https://youtube.com:bad/watch?v=AbCdEf123_-',
                    'https://you\ntube.com/watch?v=AbCdEf123_-', 'https://vimeo.com/123 456'):
            with self.subTest(url=url):
                self.assertEqual(preflight(url), 'invalid')

    def test_python_entry_point_preflight(self):
        from downloader import normalize, validate
        from search_policy import SearchRejected
        public = 'https://youtu.be/AbCdEf123_-?si=example'
        self.assertEqual(normalize(public), "https://www.youtube.com/watch?v=AbCdEf123_-")
        for url, reason in [('https://youtube.com/playlist?list=PLexample', 'collection'),
                            ('https://vimeo.com/example', 'unsupported')]:
            with self.assertRaises(SearchRejected) as caught:
                validate(url)
            self.assertEqual(caught.exception.reason, reason)

    def test_deferred_public_entry_points_never_extract(self):
        from unittest.mock import Mock, patch
        import downloader
        url = 'https://youtu.be/AbCdEf123_-'
        cb = Mock()
        with patch.object(downloader, '_inspect') as search, patch.object(downloader, '_download') as download, patch.object(downloader, 'YouTubeDiagnostics') as diagnostics:
            with self.assertRaisesRegex(RuntimeError, 'source_deferred'):
                downloader.inspect(url, cb)
            cb.searchFailure.assert_called_once_with('source_deferred')
            with self.assertRaisesRegex(RuntimeError, 'source_deferred'):
                downloader.download(url, 'format', '/tmp', cb)
            cb.failureKind.assert_called_once_with('source_deferred')
            search.assert_not_called()
            download.assert_not_called()
            diagnostics.assert_not_called()

    def test_tiktok_canonical_direct_and_short(self):
        from downloader import normalize
        url = 'https://tiktok.com/@sample/video/123/?lang=ru'
        self.assertEqual(tiktok_video_url(url), 'https://www.tiktok.com/@sample/video/123/?lang=ru')
        self.assertEqual(normalize(url), tiktok_video_url(url))
        self.assertEqual(normalize('https://m.tiktok.com/@sample/video/123'), 'https://www.tiktok.com/@sample/video/123')
        self.assertEqual(normalize('https://tiktok.com/t/ZExample3/'), 'https://www.tiktok.com/t/ZExample3/')
        self.assertEqual(normalize('https://vm.tiktok.com/ZExample1/'), 'https://vm.tiktok.com/ZExample1/')
        for link in ('https://vm.tiktok.com/ZExample1/', 'https://www.tiktok.com/@sample', 'https://example.org/video/123', None):
            self.assertEqual(tiktok_video_url(link), '')

    def test_removed_source_never_extracts(self):
        from unittest.mock import Mock, patch
        import downloader
        for url in ('https://dai.ly/x123abc', 'https://www.dailymotion.com/video/x123abc'):
            cb = Mock()
            with patch.object(downloader, '_inspect') as search, patch.object(downloader, '_download') as download:
                with self.assertRaisesRegex(RuntimeError, 'source_removed'):
                    downloader.inspect(url, cb)
                cb.searchFailure.assert_called_once_with('source_removed')
                with self.assertRaisesRegex(RuntimeError, 'source_removed'):
                    downloader.download(url, 'format', '/tmp', cb)
                cb.failureKind.assert_called_once_with('source_removed')
                search.assert_not_called()
                download.assert_not_called()

    def test_tiktok_redirect_must_remain_one_video(self):
        from unittest.mock import patch
        from downloader import TikTokYoutubeDL, SearchYoutubeDL
        from search_policy import SearchRejected
        with TikTokYoutubeDL({'quiet': True}) as y, patch.object(SearchYoutubeDL, 'process_ie_result', return_value={'id': '123'}) as parent:
            self.assertEqual(y.process_ie_result({'_type': 'url', 'url': 'https://tiktok.com/@sample/video/123'}), {'id': '123'})
            parent.assert_called_once_with({'_type': 'url', 'url': 'https://www.tiktok.com/@sample/video/123', 'ie_key': 'TikTok'})
            parent.reset_mock()
            for link, reason in [('https://www.tiktok.com/@sample', 'collection'), ('https://www.tiktok.com/@sample/photo/123', 'unsupported'),
                                 ('https://vm.tiktok.com/ZExample1/', 'unsupported'), ('https://dai.ly/x123abc', 'unsupported'),
                                 ('https://www.youtube.com/watch?v=AbCdEf123_-', 'unsupported'), ('https://evil.example/video/123', 'unsupported')]:
                with self.subTest(link=link), self.assertRaisesRegex(SearchRejected, reason):
                    y.process_ie_result({'_type': 'url', 'url': link})
            with self.assertRaisesRegex(SearchRejected, 'collection'):
                y.process_ie_result({'_type': 'playlist', 'entries': iter(())})
            with self.assertRaisesRegex(SearchRejected, 'unsupported'):
                y.process_ie_result({'is_live': True})
            parent.assert_not_called()

    def test_tiktok_metadata_uses_scoped_extractor_in_search_and_download(self):
        from unittest.mock import Mock, patch
        from downloader import extract_one
        from search_policy import SearchBudget
        url = 'https://vm.tiktok.com/ZExample1/'
        cb = Mock()
        cb.cancelled.return_value = False
        info = {'id': '123', 'formats': []}
        with patch('downloader.TikTokYoutubeDL') as cls:
            ydl = cls.return_value.__enter__.return_value
            ydl.extract_info.return_value = info
            self.assertEqual(extract_one(url, cb, SearchBudget(cb)), info)
            self.assertEqual(extract_one(url, cb), info)
            self.assertEqual(cls.call_count, 2)
            self.assertEqual(ydl.extract_info.call_count, 2)
            ydl.extract_info.assert_called_with(url, download=False)

    def test_tiktok_inspect_uses_existing_mp4_format_selection(self):
        from unittest.mock import patch
        import json
        import downloader
        url = 'https://www.tiktok.com/@sample/video/123'
        info = {'id': '123', 'extractor_key': 'TikTok', 'title': 'Offline fixture', 'duration': 10, 'formats': [
            {'format_id': 'mp4-test', 'url': 'https://example.invalid/video.mp4', 'ext': 'mp4', 'protocol': 'https',
             'vcodec': 'h264', 'acodec': 'aac', 'width': 720, 'height': 1280, 'filesize': 1000000}]}
        with patch.object(downloader, 'extract', return_value=info):
            result = json.loads(downloader.inspect(url, size_probe_limit=0))
        self.assertEqual(result['videoId'], 'TikTok:123')
        self.assertTrue(any(f['kind'] == 'av' and f['extension'] == 'mp4' and f['size'] == 1000000 for f in result['formats']))

    def test_pinned_extractors_recognize_representative_urls(self):
        from yt_dlp.extractor import get_info_extractor
        for key, url in [('Youtube', 'https://www.youtube.com/watch?v=AbCdEf123_-'),
                         ('Vimeo', 'https://vimeo.com/123456'),
                         ('TikTok', 'https://www.tiktok.com/@vidlode_test/video/7000000000000000001'),
                         ('TikTok', 'https://www.tiktok.com/embed/7000000000000000001'),
                         ('TikTok', 'https://www.tiktok.com/share/video/7000000000000000001'),
                         ('TikTokVM', 'https://vm.tiktok.com/ZExample1/'),
                         ('TikTokVM', 'https://vt.tiktok.com/ZExample2/'),
                         ('TikTokVM', 'https://www.tiktok.com/t/ZExample3/')]:
            with self.subTest(key=key):
                self.assertTrue(get_info_extractor(key).suitable(url))


if __name__ == '__main__':
    unittest.main()

