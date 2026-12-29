"""Offline-only checks using synthetic metadata; no media requests."""
import pathlib
import sys
import unittest
from unittest.mock import Mock
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from size_policy import (stream_size_info, combined_size, enrich_direct_sizes,
                         head_size, byte_count, NoRedirect, MAX_BYTES)
from recovery import search_failure


def fmt(**kw):
    d=dict(format_id='v', ext='mp4', protocol='https',
           url='https://cdn.example/video', vcodec='avc1', acodec='mp4a')
    d.update(kw)
    return d


class SizePolicyTests(unittest.TestCase):
    def test_exact_beats_approx(self):
        self.assertEqual(stream_size_info(fmt(filesize=900, filesize_approx=800, tbr=500)), (900,'exact'))
    def test_approx_beats_rate(self):
        self.assertEqual(stream_size_info(fmt(filesize_approx=777,tbr=500),60),(777,'estimate'))
    def test_total_bitrate_duration(self):
        self.assertEqual(stream_size_info(fmt(tbr=1000),80),(10_000_000,'estimate'))
    def test_track_duration_priority(self):
        self.assertEqual(stream_size_info(fmt(tbr=8,duration=2),80),(2000,'estimate'))
    def test_muxed_both_track_rates(self):
        self.assertEqual(stream_size_info(fmt(vbr=700,abr=100),10),(1_000_000,'estimate'))
    def test_muxed_requires_both_rates(self):
        self.assertEqual(stream_size_info(fmt(vbr=700),10),(0,'unknown'))
    def test_video_only(self):
        self.assertEqual(stream_size_info(fmt(acodec='none',vbr=800),10),(1_000_000,'estimate'))
    def test_audio_only(self):
        self.assertEqual(stream_size_info(fmt(vcodec='none',abr=128),10),(160_000,'estimate'))
    def test_unknown_direct_no_invention(self):
        self.assertEqual(stream_size_info(fmt(vcodec=None,acodec=None,vbr=100),20),(0,'unknown'))
    def test_distinct_formats(self):
        self.assertEqual(stream_size_info(fmt(tbr=1000),10)[0],2*stream_size_info(fmt(tbr=500),10)[0])
    def test_pair_exact_input_is_estimated_output(self):
        self.assertEqual(combined_size(fmt(filesize=100),fmt(filesize=50)),(150,'estimate'))
    def test_pair_with_unknown_audio(self):
        self.assertEqual(combined_size(fmt(filesize=100),fmt(vcodec='none',abr=None)),(0,'unknown'))
    def test_bad_values_and_overflow(self):
        for v in (None, float('nan'),float('inf'),-5,True,'bad',MAX_BYTES+1):
            self.assertEqual(byte_count(v),0)
        self.assertEqual(byte_count(MAX_BYTES),MAX_BYTES)
        self.assertEqual(combined_size(fmt(filesize=MAX_BYTES),fmt(filesize=1)),(0,'unknown'))
        self.assertEqual(stream_size_info(fmt(tbr=1e300),1e300),(0,'unknown'))
    def test_no_duration(self):
        self.assertEqual(stream_size_info(fmt(tbr=1000)),(0,'unknown'))
    def test_probe_only_unknown_direct(self):
        a,b,c=fmt(format_id='a'),fmt(format_id='b',filesize=100),fmt(format_id='c',protocol='m3u8_native')
        p=Mock(return_value=200)
        info={'formats':[a,b,c]}
        enrich_direct_sizes(info,['a','a','b','c'],lambda:False,probe=p,clock=lambda:0)
        p.assert_called_once()
        self.assertEqual(a['filesize'],200)
        self.assertEqual(b['filesize'],100)
        self.assertNotIn('filesize',c)
    def test_drm_never_probed(self):
        p=Mock(return_value=100);enrich_direct_sizes({'formats':[fmt(has_drm=True)]},['v'],lambda:False,probe=p,clock=lambda:0)
        p.assert_not_called()
    def test_cancelled_never_probed(self):
        p=Mock(return_value=100);enrich_direct_sizes({'formats':[fmt()]},['v'],lambda:True,probe=p,clock=lambda:0)
        p.assert_not_called()
    def test_probe_count_budget(self):
        fs=[fmt(format_id=str(i)) for i in range(10)]
        p=Mock(return_value=100)
        enrich_direct_sizes({'formats':fs},[str(i) for i in range(10)],lambda:False,limit=3,probe=p,clock=lambda:0)
        self.assertEqual(p.call_count,3)
    def test_failed_probe_is_unknown(self):
        f=fmt();p=Mock(side_effect=RuntimeError('unexpected'))
        enrich_direct_sizes({'formats':[f]},['v'],lambda:False,probe=p,clock=lambda:0)
        self.assertEqual(stream_size_info(f),(0,'unknown'))
    def response(self, typ='video/mp4', code=200, encoding='identity', length='250'):
        response=Mock()
        response.getcode.return_value=code
        response.headers={'Content-Type':typ,'Content-Length':length,'Content-Encoding':encoding}
        response.read.side_effect=AssertionError('media bytes must not be read')
        context=Mock()
        context.__enter__=Mock(return_value=response)
        context.__exit__=Mock(return_value=False)
        opener=Mock();opener.open.return_value=context
        return opener,response
    def test_head_only_and_no_cookies(self):
        o,r=self.response()
        self.assertEqual(head_size(fmt(http_headers={'Cookie':'secret','Authorization':'secret','User-Agent':'test'}),1,opener=o),250)
        request=o.open.call_args.args[0]
        self.assertEqual(request.get_method(),'HEAD')
        self.assertIsNone(request.get_header('Cookie'))
        self.assertIsNone(request.get_header('Authorization'))
        r.read.assert_not_called()
    def test_head_invalid_body_headers(self):
        for kwargs in (dict(typ='text/html'),dict(code=302),dict(encoding='gzip'),dict(length='not-number')):
            o,r=self.response(**kwargs);self.assertEqual(head_size(fmt(),1,opener=o),0);r.read.assert_not_called()
    def test_no_head_on_invalid_url(self):
        o,_=self.response()
        for u in ('http://cdn.example/video','https://user:pw@cdn.example/video','https://127.0.0.1/video','https://localhost/video'):
            self.assertEqual(head_size(fmt(url=u),1,opener=o),0)
        o.open.assert_not_called()
    def test_no_redirect_follow(self):
        self.assertIsNone(NoRedirect().redirect_request(None,None,302,'',{},'https://cdn.example/other'))
    def test_search_unsupported(self):
        self.assertEqual(search_failure(RuntimeError('ERROR: Unsupported URL: https://secret.example/abc')),'unsupported')
    def test_search_other_codes(self):
        for error,reason in [(TimeoutError(),'transient'),(ValueError('Нет совместимых форматов'),'no_formats'),(RuntimeError('Загрузка отменена'),'cancelled'),(RuntimeError('error'),'unknown')]:
            self.assertEqual(search_failure(error),reason)
