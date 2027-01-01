"""Offline cross-language URL-policy tests: these are synthetic identifiers."""
import sys
import unittest
from pathlib import Path
from urllib.parse import urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from source_policy import preflight, source


class SourcePolicyTests(unittest.TestCase):
    def test_shared_url_vectors(self):
        for line in Path(__file__).with_name('source_policy_vectors.tsv').read_text(encoding='utf-8').splitlines():
            if line.startswith('#') or not line:
                continue
            url, site, reason = line.split('\t')
            with self.subTest(url=url):
                self.assertEqual(source(urlsplit(url).hostname), site)
                self.assertEqual(preflight(url), '' if reason == '-' else reason)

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

    def test_pinned_extractors_recognize_representative_urls(self):
        from yt_dlp.extractor import get_info_extractor
        for key, url in [('Youtube', 'https://www.youtube.com/watch?v=AbCdEf123_-'),
                         ('Vimeo', 'https://vimeo.com/123456'),
                         ('Dailymotion', 'https://www.dailymotion.com/video/x123abc')]:
            with self.subTest(key=key):
                self.assertTrue(get_info_extractor(key).suitable(url))


if __name__ == '__main__':
    unittest.main()

