import json
import pathlib
import tempfile
import unittest
from unittest.mock import patch, Mock, MagicMock

from test_native_formats import fmt
from media_policy import webm_pair_compatible, parse_selection
import downloader


def video(fid='v', **kw):
    d=dict(ext='webm', vcodec='vp09.00.10.08', acodec='none', filesize=2000)
    d.update(kw)
    return fmt(fid, **d)


def audio(fid='a', **kw):
    d=dict(ext='webm', vcodec='none', acodec='opus', filesize=500, abr=128, height=None, width=None)
    d.update(kw)
    return fmt(fid, **d)


KEY=json.dumps(['v','a','webm','av'])


class WebmPairTests(unittest.TestCase):
    def info(self, *items, **kw):
        return dict(formats=list(items), duration=80, **kw)

    def test_allowed_and_rejected_codec_pairs(self):
        for v in ('vp8','vp9','vp08.00','vp09.00.10.08'):
            for a in ('opus','vorbis'):
                self.assertTrue(webm_pair_compatible(video(vcodec=v),audio(acodec=a)))
        for v,a in [(video(vcodec='av01'),audio()), (video(vcodec='avc1'),audio()),
                    (video(acodec='opus'),audio()),(video(),audio(acodec='aac')),
                    (video(),audio(ext='ogg')), (video(has_drm=True),audio()),
                    (video(),audio(has_drm=True)),(video(protocol='m3u8'),audio()),
                    (video(),audio('v')), (video(),audio(url=None)),(video('a+b'),audio())]:
            self.assertFalse(webm_pair_compatible(v,a))

    def test_mp4_first_and_pair_size_and_stable_key(self):
        info=self.info(video(),audio(),fmt('m'))
        choices=downloader.formats(info)
        self.assertEqual(choices[0][0],json.dumps(['m',None]))
        self.assertEqual(choices[1][0],KEY)
        self.assertEqual(parse_selection(KEY),('v','a','webm','av'))
        self.assertIn('WEBM · Видео + звук',choices[1][1])
        self.assertIn('opus',choices[1][1])
        self.assertEqual(downloader.selected_size_info(info,KEY),(2500,'estimate'))
        with patch.object(downloader,'extract',return_value=info):
            choices=json.loads(downloader._inspect('https://vkvideo.ru/video-1_2',None,0))['formats']
        pair=next(f for f in choices if f['id']==KEY)
        self.assertEqual((pair['extension'],pair['kind'],pair['native']),('webm','av',True))
        self.assertEqual((pair['size'],pair['sizeKind']),(2500,'estimate'))

    def test_duplicate_and_live_sources_not_paired(self):
        for info in (self.info(video(),audio(),audio()),self.info(video(),video(),audio()),
                     self.info(video(),audio(),is_live=True),self.info(video(),audio(),live_status='is_live')):
            self.assertNotIn(KEY,[f[0] for f in downloader.formats(info)])

    def test_invalid_key(self):
        for k in (['v','v','webm','av'],['v','a+b','webm','av'],['v','a','mkv','av'],
                  ['v','a','webm','video'],['v',42,'webm','av']):
            with self.assertRaises(ValueError): parse_selection(json.dumps(k))

    def run_pair(self, root, callback, info, *, audio_ext='webm'):
        paths={'v':pathlib.Path(root)/'video.webm','a':pathlib.Path(root)/('audio.'+audio_ext)}
        for path in paths.values(): path.write_bytes(b'encoded fixture')
        calls=[]
        def context(opts):
            fid=opts['format']
            y=MagicMock()
            y.__enter__.return_value=y
            y.prepare_filename.return_value=str(paths[fid])
            def process(data,download):
                self.assertEqual([f['format_id'] for f in data['formats']],[fid])
                calls.append(fid)
                return {}
            y.process_ie_result.side_effect=process
            return y
        with patch.object(downloader,'extract',return_value=info),patch.object(downloader.yt_dlp,'YoutubeDL',side_effect=context):
            out=downloader._download('https://vkvideo.ru/video-1_2',KEY,root,callback)
        self.assertEqual(calls,['v','a'])
        return out

    def callback(self):
        cb=Mock()
        cb.cancelled.return_value=False
        return cb

    def test_exact_queued_audio_even_if_preference_changes(self):
        cb=self.callback()
        info=self.info(video(),audio(),audio('better',abr=192))
        self.assertNotIn(KEY,[f[0] for f in downloader.formats(info)])
        cb.mergeWebm.side_effect=lambda v,a,out:pathlib.Path(out).write_bytes(b'merged fixture')
        with tempfile.TemporaryDirectory() as root:
            out=self.run_pair(root,cb,info)
            self.assertEqual(pathlib.Path(out).name,'video-merged.webm')
            self.assertTrue(pathlib.Path(out).is_file())
            cb.merge.assert_not_called()
            cb.mergeWebm.assert_called_once_with(str(pathlib.Path(root)/'video.webm'),str(pathlib.Path(root)/'audio.webm'),out)
            cb.configure.assert_called_once_with(True,2000,500)

    def test_merge_failure_retains_source_files(self):
        cb=self.callback()
        def fail(v,a,out):
            pathlib.Path(out).write_bytes(b'partial')
            raise RuntimeError('mux failed')
        cb.mergeWebm.side_effect=fail
        with tempfile.TemporaryDirectory() as root:
            with self.assertRaisesRegex(RuntimeError,'mux failed'):
                self.run_pair(root,cb,self.info(video(),audio()))
            self.assertTrue((pathlib.Path(root)/'video.webm').is_file())
            self.assertTrue((pathlib.Path(root)/'audio.webm').is_file())
            self.assertFalse((pathlib.Path(root)/'video-merged.webm').exists())

    def test_wrong_audio_output_never_muxed(self):
        cb=self.callback()
        with tempfile.TemporaryDirectory() as root:
            with self.assertRaisesRegex(ValueError,'Звуковой файл'):
                self.run_pair(root,cb,self.info(video(),audio()),audio_ext='mp4')
        cb.mergeWebm.assert_not_called()

    def test_invalid_queued_pair_never_fetches(self):
        for info in (self.info(video(),audio(has_drm=True)), self.info(video()),
                     self.info(video(),audio(),audio()), self.info(video(),audio(),is_live=True)):
            with patch.object(downloader,'extract',return_value=info),patch.object(downloader.yt_dlp,'YoutubeDL') as y:
                with self.assertRaises(ValueError):
                    downloader._download('https://vkvideo.ru/video-1_2',KEY,'unused',self.callback())
                y.assert_not_called()
