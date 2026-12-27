import sys
import unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"app"/"src"/"main"/"python"))
import downloader

class TransferLimitsTests(unittest.TestCase):
    def test_default_preserves_retries(self):
        opts=downloader.options()
        self.assertEqual(opts["retries"],10)
        self.assertEqual(opts["fragment_retries"],10)
        self.assertNotIn("ratelimit",opts)

    def test_custom_rate_and_retries(self):
        opts=downloader.options(None,512*1024,3)
        self.assertEqual(opts["ratelimit"],512*1024)
        self.assertEqual(opts["retries"],3)
        self.assertEqual(opts["fragment_retries"],3)

    def test_zero_disables_inner_retries(self):
        opts=downloader.options(None,0,0)
        self.assertEqual(opts["retries"],0)
        self.assertNotIn("ratelimit",opts)
