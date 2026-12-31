"""Offline selection and native HLS remux orchestration (no media retrieval)."""
import json
import pathlib
import tempfile
import unittest
from unittest.mock import patch, Mock, MagicMock

from test_native_formats import fmt
from media_policy import hls_selection, hls_vod, parse_selection
import downloader


def hls(fid='h', **kw):
    d=dict(protocol='m3u8_native',vcodec='avc1.640028',acodec='mp4a.40.2',
           url='https://cdn.example/playlist.m3u8',filesize=1000)
    d.update(kw)
    return fmt(fid,**d)


def info(*formats, **kw):
    data=dict(formats=list(formats),duration=80)
    data.update(kw)
    return data


class HlsRemuxTests(unittest.TestCase):
    def test_explicit_hls_tracks_and_stable_identity(self):
        for f, ext, kind in ((hls(), 'mp4','av'), (hls(acodec='none'),'mp4','video'),
                             (hls(ext='m4a',vcodec='none'),'m4a','audio'),
                             (hls(ext='ts'),'mp4','av')):
            key=hls_selection(f)
            self.assertEqual(json.loads(key),['h',None,ext,kind,'hls-remux'])
            self.assertEqual(parse_selection(key),('h',None,ext,kind))
        self.assertNotEqual(hls_selection(hls()),json.dumps(['h',None]))
        self.assertNotEqual(hls_selection(hls(acodec='none')),json.dumps(['h',None,'mp4','video']))

    def test_reject_unsupported_hls(self):
        for changes in (dict(protocol='m3u8'),dict(protocol='http'),dict(has_drm=True),
                        dict(vcodec='vp9'),dict(acodec='opus'),dict(vcodec=None),dict(acodec='unknown'),
                        dict(acodec='mp4a.400'),dict(url='file:///tmp/x'),dict(url='https://user:pass@cdn.example/x'),
                        dict(ext='webm'),dict(vcodec='none',acodec='none')):
            self.assertIsNone(hls_selection(hls(**changes)),changes)
        self.assertIsNone(hls_selection(hls('bad+id')))

    def test_finite_vod_only(self):
        for kw in (dict(is_live=True),dict(live_status='is_live'),dict(live_status='is_upcoming'),
                   dict(live_status='post_live'),dict(duration=0),dict(duration=None),
                   dict(duration=float('inf')),dict(duration=True)):
            data=info(hls(),**kw)
            self.assertFalse(hls_vod(data),kw)
            self.assertNotIn(hls_selection(hls()),[x[0] for x in downloader.formats(data)])
        self.assertTrue(hls_vod(info(hls(),live_status='was_live')))

    def test_catalog_preserves_legacy_and_reports_estimate(self):
        f=hls()
        key=hls_selection(f)
        data=info(f,fmt('direct'))
        choices=downloader.formats(data)
        self.assertIn(json.dumps(['h',None]),[x[0] for x in choices])
        self.assertIn(json.dumps(['direct',None]),[x[0] for x in choices])
        self.assertIn('HLS',next(x[1] for x in choices if x[0]==key))
        self.assertEqual(downloader.selected_size_info(data,key),(1000,'estimate'))
        with patch.object(downloader,'extract',return_value=data):
            result=json.loads(downloader._inspect('https://vkvideo.ru/video-1_2',None,0))
        item=next(x for x in result['formats'] if x['id']==key)
        self.assertEqual((item['kind'],item['extension'],item['native'],item['sizeKind']),('av','mp4',True,'estimate'))

    def test_duplicate_id_excludes_new_choice(self):
        f=hls()
        self.assertNotIn(hls_selection(f),[x[0] for x in downloader.formats(info(f,f))])

    def test_invalid_key(self):
        for key in (['h',None,'mp4','av','other'],['h','a','mp4','av','hls-remux'],
                    ['h',None,'m4a','av','hls-remux'],['h',None,'mp4','audio','hls-remux'],
                    ['h',None,'../mp4','av','hls-remux'],['x+y',None,'mp4','av','hls-remux']):
            with self.assertRaises(ValueError):
                parse_selection(json.dumps(key))

    def callback(self):
        cb=Mock()
        cb.cancelled.return_value=False
        return cb

    def fake_download(self, root, f, cb, *, data=None):
        data=data or info(f)
        key=hls_selection(f)
        source=pathlib.Path(root)/('hls-source.'+f['ext'])
        source.write_bytes(b'encoded fixture')
        def context(opts):
            self.assertEqual(opts['format'],f['format_id'])
            self.assertTrue(opts['hls_prefer_native'])
            self.assertFalse(opts['skip_unavailable_fragments'])
            self.assertTrue(opts['continuedl'])
            self.assertEqual(opts['fixup'],'never')
            self.assertEqual(opts['concurrent_fragment_downloads'],1)
            self.assertIn('hls-source.',opts['outtmpl'])
            y=MagicMock()
            y.__enter__.return_value=y
            y.prepare_filename.return_value=str(source)
            def process(data,download):
                self.assertEqual([x['format_id'] for x in data['formats']],[f['format_id']])
                return {}
            y.process_ie_result.side_effect=process
            return y
        with patch.object(downloader,'extract',return_value=data),patch.object(downloader.yt_dlp,'YoutubeDL',side_effect=context):
            out=downloader._download('https://vkvideo.ru/video-1_2',key,root,cb)
        return out

    def test_hls_remux_each_track_layout(self):
        for f, ext, kind in ((hls(),'mp4','av'),(hls(acodec='none'),'mp4','video'),
                             (hls(ext='m4a',vcodec='none'),'m4a','audio')):
            cb=self.callback()
            cb.remuxHls.side_effect=lambda source,out,kind:pathlib.Path(out).write_bytes(b'mux fixture')
            with tempfile.TemporaryDirectory() as root:
                out=self.fake_download(root,f,cb,data=info(f,fmt('other')))
                self.assertEqual(pathlib.Path(out).name,'hls-remuxed.'+ext)
                cb.configure.assert_called_once_with(False,1000,0)
                cb.remuxHls.assert_called_once_with(str(pathlib.Path(root)/('hls-source.'+f['ext'])),out,kind)
                cb.merge.assert_not_called()
                cb.mergeWebm.assert_not_called()

    def test_failed_or_cancelled_remux_preserves_input(self):
        for cancelled in (False,True):
            cb=self.callback()
            def fail(source,out,kind):
                pathlib.Path(out).write_bytes(b'partial')
                if cancelled:
                    cb.cancelled.return_value=True
                else:
                    raise RuntimeError('mux failed')
            cb.remuxHls.side_effect=fail
            with tempfile.TemporaryDirectory() as root:
                with self.assertRaises(RuntimeError):
                    self.fake_download(root,hls(),cb)
                self.assertTrue((pathlib.Path(root)/'hls-source.mp4').is_file())
                self.assertFalse((pathlib.Path(root)/'hls-remuxed.mp4').exists())

    def test_no_output_rejected(self):
        cb=self.callback()
        with tempfile.TemporaryDirectory() as root:
            with self.assertRaises(ValueError):
                self.fake_download(root,hls(),cb)
            self.assertTrue((pathlib.Path(root)/'hls-source.mp4').exists())

    def test_stale_selection_never_fetches(self):
        key=hls_selection(hls())
        for data in (info(hls(has_drm=True)),info(hls(protocol='https')),
                     info(hls(acodec='none')),info(hls(),is_live=True),info(hls(),hls())):
            with patch.object(downloader,'extract',return_value=data),patch.object(downloader.yt_dlp,'YoutubeDL') as y:
                with self.assertRaises(ValueError):
                    downloader._download('https://vkvideo.ru/video-1_2',key,'unused',self.callback())
                y.assert_not_called()
