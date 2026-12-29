import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from downloader import options


class CachePolicyTest(unittest.TestCase):
    def test_downloader_cache_is_disabled_without_disabling_partial_resume(self):
        opts = options(retry_limit=7, rate_limit=2048)
        self.assertIs(opts['cachedir'], False)
        self.assertIs(opts['continuedl'], True)
        self.assertIs(opts['nopart'], False)
        self.assertEqual(opts['retries'], 7)
        self.assertEqual(opts['ratelimit'], 2048)
