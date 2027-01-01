"""Synthetic cookie checks. Never use real accounts, URLs, media or internet."""
import io
import json
import sys
import time
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0,str(Path(__file__).resolve().parents[1] / "app/src/main/python"))
from session_policy import youtube_cookie_text
from search_policy import SearchRejected, SearchBudget

HEADER = "# Netscape HTTP Cookie File\n"
ROW = "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tSYNTHETIC\tfixture-not-a-secret\n"
URL = "https://www.youtube.com/watch?v=AbCdEf123_-"


class CookiePolicyTests(unittest.TestCase):
    def test_scoped_valid(self):
        self.assertEqual(youtube_cookie_text(HEADER+ROW, now=10),HEADER+ROW)

    def test_bom_and_crlf(self):
        self.assertEqual(youtube_cookie_text("\ufeff"+(HEADER+ROW).replace("\n","\r\n")),HEADER+ROW)

    def test_reject_other_domains_and_suffix_attack(self):
        for domain in (".google.com",".example.test",".youtube.com.example.test",".notyoutube.com"):
            with self.subTest(domain=domain), self.assertRaisesRegex(SearchRejected,"session_scope"):
                youtube_cookie_text(HEADER+ROW+ROW.replace(".youtube.com",domain))

    def test_invalid_file(self):
        for text in ("", "random text", HEADER+"not a cookie", HEADER+ROW*257, HEADER+"#"+"x"*65536,
                     HEADER+ROW.replace("TRUE\t/","FALSE\t/"),HEADER+ROW.replace("fixture-not-a-secret","bad\x00value")):
            with self.subTest(length=len(text)),self.assertRaisesRegex(SearchRejected,"session_invalid"):
                youtube_cookie_text(text)

    def test_no_usable_cookie(self):
        for text in (HEADER, HEADER+ROW.replace("/\tTRUE","/\tFALSE"),HEADER+ROW.replace("\t0\t","\t1\t")):
            with self.assertRaisesRegex(SearchRejected,"session_empty"):
                youtube_cookie_text(text,now=10)

    def test_ignore_expired_and_insecure(self):
        old=ROW.replace("\t0\t","\t1\t")
        insecure=ROW.replace("/\tTRUE","/\tFALSE")
        self.assertEqual(youtube_cookie_text(HEADER+old+insecure+ROW,now=10),HEADER+ROW)

    def test_yt_dlp_text_stream_is_accepted_offline(self):
        import yt_dlp
        with io.StringIO(youtube_cookie_text(HEADER+ROW)) as stream:
            with yt_dlp.YoutubeDL({"quiet":True,"cookiefile":stream,"cachedir":False}) as y:
                self.assertTrue(any(c.name=="SYNTHETIC" for c in y.cookiejar))
                self.assertFalse(any(c.domain.endswith("example.test") for c in y.cookiejar))

    def test_metadata_only_result_and_scope(self):
        import downloader
        callback=Mock()
        callback.javascriptRuntime.return_value=""
        with patch.object(downloader,"_inspect",return_value=json.dumps({"formats":[{"secret":"not returned"}],"title":"not returned"})) as inspect:
            self.assertEqual(json.loads(downloader.inspect_session(URL,callback,HEADER+ROW)),{"formatsCount":1})
            self.assertEqual(inspect.call_args.args[2],0)
            self.assertEqual(inspect.call_args.args[4],HEADER+ROW)
        with patch.object(downloader,"_inspect") as inspect:
            with self.assertRaisesRegex(RuntimeError,"VidLode session check failed"):
                downloader.inspect_session(URL,callback,HEADER+ROW.replace(".youtube.com",".example.test"))
            inspect.assert_not_called()
            callback.searchFailure.assert_called_with("session_scope")
        with patch.object(downloader,"_inspect") as inspect:
            with self.assertRaisesRegex(RuntimeError,"VidLode session check failed"):
                downloader.inspect_session("https://rutube.ru/video/example",callback,HEADER+ROW)
            inspect.assert_not_called()

    def test_no_secret_in_error(self):
        import downloader
        callback=Mock()
        callback.javascriptRuntime.return_value=""
        with patch.object(downloader,"_inspect",side_effect=RuntimeError("fixture-not-a-secret")):
            try: downloader.inspect_session(URL,callback,HEADER+ROW)
            except RuntimeError as err:
                self.assertNotIn("fixture-not-a-secret", str(err))
                self.assertTrue(err.__suppress_context__)
            else: self.fail("expected failure")

    def test_single_attempt_no_fallback_and_memory_cookiefile(self):
        import downloader
        callback=Mock()
        callback.cancelled.return_value=False
        callback.javascriptRuntime.return_value=""
        budget=SearchBudget(callback,youtube=True)
        budget.session_text=HEADER+ROW
        budget.max_attempts=1
        client=Mock()
        client.__enter__=Mock(return_value=client)
        client.__exit__=Mock(return_value=False)
        client.extract_info.side_effect=TimeoutError()
        with patch.object(downloader,"SearchYoutubeDL",return_value=client) as factory:
            with self.assertRaises(TimeoutError):downloader.extract_one(URL,callback,budget)
            self.assertEqual(factory.call_count,1)
            self.assertIsInstance(factory.call_args.args[0]["cookiefile"],io.StringIO)
            self.assertTrue(factory.call_args.args[0]["cookiefile"].closed)
            self.assertEqual(client.extract_info.call_args.kwargs,{"download":False})
