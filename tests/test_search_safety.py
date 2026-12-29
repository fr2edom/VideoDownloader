import json
import pathlib
import socket
import sys
import unittest
from unittest.mock import Mock, patch

sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
from search_policy import SearchBudget, SearchRejected, reject_collection
from recovery import search_failure
import downloader


def cb():
    c=Mock()
    c.cancelled.return_value=False
    return c


def fmt(**kwargs):
    f=dict(format_id='a',url='https://cdn.example/video',ext='mp4',vcodec='avc1',acodec='mp4a',protocol='https',height=720)
    f.update(kwargs)
    return f


class SearchTests(unittest.TestCase):
    def test_collection_lazy_entries_never_enumerated(self):
        def poison():
            raise AssertionError("must never iterate entries")
            yield 1
        with self.assertRaisesRegex(SearchRejected,'collection'):
            reject_collection({'_type':'playlist','entries':poison()})
    def test_collection_from_redirect_prevented_before_parent(self):
        with patch.object(downloader.yt_dlp.YoutubeDL,'process_ie_result') as parent:
            with downloader.SearchYoutubeDL({'quiet':True}) as y:
                with self.assertRaisesRegex(SearchRejected,'collection'):
                    y.process_ie_result({'_type':'multi_video','entries':[]},download=False)
            parent.assert_not_called()
    def test_direct_delegates_to_parent(self):
        with patch.object(downloader.yt_dlp.YoutubeDL,'process_ie_result',return_value={'id':'a'}) as parent:
            with downloader.SearchYoutubeDL({'quiet':True}) as y:
                self.assertEqual(y.process_ie_result({'id':'a'},download=False),{'id':'a'})
            parent.assert_called_once()
    def test_shared_attempt_budget(self):
        now=[0.0];c=cb();b=SearchBudget(c,clock=lambda:now[0])
        for i in range(3):b.begin()
        self.assertFalse(b.can_attempt())
        with self.assertRaisesRegex(SearchRejected,'timeout'):b.begin()
        self.assertEqual([x.args[0] for x in c.attempt.call_args_list],[1,2,3])
    def test_deadline_and_cancel(self):
        now=[0.0];c=cb();b=SearchBudget(c,clock=lambda:now[0])
        self.assertEqual(b.timeout(),10)
        now[0]=53.5;self.assertEqual(b.timeout(),1.5)
        now[0]=55
        with self.assertRaisesRegex(SearchRejected,'timeout'):b.check()
        c.cancelled.return_value=True
        with self.assertRaisesRegex(SearchRejected,'cancelled'):b.check()
    def test_retries_bounded_dns(self):
        c=cb();b=SearchBudget(c);client=Mock()
        client.__enter__=Mock(return_value=client);client.__exit__=Mock(return_value=False)
        client.extract_info.side_effect=socket.gaierror(7,'No address associated with hostname')
        with patch.object(downloader,'SearchYoutubeDL',return_value=client) as factory,patch.object(downloader,'cancel_sleep') as sleep:
            with self.assertRaises(socket.gaierror):
                downloader.extract_one('https://rutube.ru/video/example/',c,b)
            self.assertEqual(factory.call_count,3);self.assertEqual(sleep.call_count,2)
            for call in factory.call_args_list:
                self.assertEqual(call.args[0]['retries'],0)
                self.assertLessEqual(call.args[0]['socket_timeout'],10)
    def test_no_retry_unsupported_or_collection(self):
        for exc in (RuntimeError('Unsupported URL'),SearchRejected('collection'),KeyError('video_balancer')):
            with self.subTest(exc=type(exc)):
                c=cb();b=SearchBudget(c);client=Mock()
                client.__enter__=Mock(return_value=client);client.__exit__=Mock(return_value=False);client.extract_info.side_effect=exc
                with patch.object(downloader,'SearchYoutubeDL',return_value=client) as f,patch.object(downloader,'cancel_sleep') as sl:
                    with self.assertRaises(Exception):downloader.extract_one('https://rutube.ru/video/example/',c,b)
                    self.assertEqual(f.call_count,1);sl.assert_not_called()
    def test_budget_shared_with_ok_fallback(self):
        c=cb();b=SearchBudget(c);b.begin();b.begin();b.begin()
        with patch.object(downloader,'extract_one',side_effect=RuntimeError('Unsupported URL')) as f:
            with self.assertRaises(RuntimeError):downloader.extract('https://ok.ru/video/123',c,b)
            self.assertEqual(f.call_count,1)
    def test_diagnostics(self):
        cases=[(socket.gaierror(7,'No address associated with hostname'),'dns'),(TimeoutError(),'timeout'),
               (RuntimeError("caused by KeyError('video_balancer')"),'extractor_metadata'),(KeyError('video_balancer'),'extractor_metadata'),
               (RuntimeError('HTTP Error 403 after timeout'),'permanent'),(SearchRejected('collection'),'collection')]
        for error,reason in cases:
            with self.subTest(reason=reason):self.assertEqual(search_failure(error),reason)
    def test_metadata_cases(self):
        cases=[({'_type':'playlist','entries':[]},'collection'),({'formats':[]},'no_formats'),
               ({'formats':[fmt(ext='webm')]},'incompatible_formats'),({'formats':[fmt(has_drm=True)]},'protected'),
               ({'formats':[None]},'extractor_metadata'),(None,'extractor_metadata')]
        for info,reason in cases:
            with self.subTest(reason=reason):
                c=cb()
                with patch.object(downloader,'extract',return_value=info):
                    with self.assertRaises(RuntimeError):downloader.inspect('https://rutube.ru/video/example/',c,0)
                c.searchFailure.assert_called_once_with(reason)
    def test_vk_wrappers_normalized_without_losing_parameters(self):
        self.assertEqual(downloader.normalize('https://vk.com/feed?z=video-1_2&list=token'),'https://vk.com/video-1_2?list=token')
        self.assertEqual(downloader.normalize('https://vk.ru/videos-123?z=video-1_2'),'https://vk.com/video-1_2')
        embed='https://vkvideo.ru/video_ext.php?oid=-1&id=2&hash=test'
        self.assertEqual(downloader.normalize(embed),embed)
        ambiguous='https://vk.com/feed?z=video-1_2%2Ftoken'
        self.assertEqual(downloader.normalize(ambiguous),ambiguous)
    def test_download_policy_unchanged(self):
        opt=downloader.options()
        self.assertEqual(opt['socket_timeout'],30);self.assertEqual(opt['retries'],10)
