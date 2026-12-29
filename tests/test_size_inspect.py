import json
import pathlib
import sys
import unittest
from unittest.mock import Mock, patch
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
import downloader


def fmt(fid, **kw):
    f=dict(format_id=fid, ext='mp4', protocol='https', url='https://cdn.example/video',
           vcodec='avc1', acodec='mp4a', height=720, width=1280)
    f.update(kw)
    return f


class SizeInspectTests(unittest.TestCase):
    def inspect(self, info, probe=0):
        with patch.object(downloader,'extract',return_value=info):
            return json.loads(downloader._inspect('https://vkvideo.ru/video-1_2',None,probe))['formats']
    def test_consistent_exact_label(self):
        f=self.inspect({'formats':[fmt('v',filesize=1048576)]})[0]
        self.assertEqual((f['size'],f['sizeKind']),(1048576,'exact'))
        self.assertTrue(f['label'].endswith(' · 1.00 МБ'))
    def test_consistent_estimate_label(self):
        f=self.inspect({'duration':80,'formats':[fmt('v',tbr=1000)]})[0]
        self.assertEqual((f['size'],f['sizeKind']),(10_000_000,'estimate'))
        self.assertTrue(f['label'].endswith('≈ 9.54 МБ'))
    def test_consistent_unknown_label(self):
        f=self.inspect({'formats':[fmt('v')]})[0]
        self.assertEqual((f['size'],f['sizeKind']),(0,'unknown'))
        self.assertTrue(f['label'].endswith('Размер неизвестен'))
    def test_local_head_metadata_used(self):
        info={'formats':[fmt('v')]}
        def enrich(i,ids,cancelled,limit):
            i['formats'][0]['filesize']=2097152
        with patch.object(downloader,'enrich_direct_sizes',side_effect=enrich):
            f=self.inspect(info,6)[0]
        self.assertEqual((f['size'],f['sizeKind']),(2097152,'exact'))
        self.assertTrue(f['label'].endswith('2.00 МБ'))
    def test_batch_probe_only_top_format(self):
        info={'formats':[fmt('low',height=360),fmt('high',height=1080)]}
        with patch.object(downloader,'enrich_direct_sizes') as p:self.inspect(info,1)
        self.assertEqual(p.call_args.args[1],['high',None])
        self.assertEqual(p.call_args.kwargs['limit'],1)
    def test_unsupported_callback_safe(self):
        cb=Mock()
        with patch.object(downloader,'_inspect',side_effect=RuntimeError('Unsupported URL: https://secret.example/token')):
            with self.assertRaises(RuntimeError):downloader.inspect('https://vkvideo.ru/video-1_2',cb)
        cb.searchFailure.assert_called_once_with('unsupported')
