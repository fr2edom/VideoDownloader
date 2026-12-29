import json
import pathlib
import sys
import unittest
from unittest.mock import patch, Mock
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
from media_policy import native_selection, parse_selection
import downloader
from size_policy import enrich_direct_sizes


def fmt(fid,**kw):
    d=dict(format_id=fid,ext='mp4',url='https://cdn.example/media',protocol='https',vcodec='avc1',acodec='mp4a',width=1280,height=720,tbr=1000)
    d.update(kw)
    return d


class NativeFormatsTests(unittest.TestCase):
    def inspect(self,formats,**kwargs):
        with patch.object(downloader,'extract',return_value=dict(formats=formats,duration=80,**kwargs)):
            return json.loads(downloader._inspect('https://vkvideo.ru/video-1_2',None,0))['formats']

    def test_mp4_legacy_priority_and_unchanged_id(self):
        actual=self.inspect([fmt('webm',ext='webm',vcodec='vp9',acodec='opus',height=1080),fmt('mp4')])
        self.assertEqual(actual[0]['id'],json.dumps(['mp4',None]))
        self.assertEqual([x['extension'] for x in actual],['mp4','webm'])
        self.assertEqual([x['kind'] for x in actual],['av','av'])

    def test_split_pair_unchanged(self):
        items=self.inspect([fmt('v',acodec='none'),fmt('a',ext='m4a',vcodec='none',abr=128,height=None,width=None)])
        self.assertEqual(items[0]['id'],json.dumps(['v','a']))
        self.assertEqual([x['kind'] for x in items],['av','video','audio'])
        self.assertIn('Без звука',items[1]['label'])
        self.assertIn('Только звук',items[2]['label'])

    def test_native_size_and_id(self):
        item=self.inspect([fmt('x',ext='mkv',filesize=1048576)])[0]
        self.assertEqual(item['id'],json.dumps(['x',None,'mkv','av']))
        self.assertEqual((item['size'],item['sizeKind']),(1048576,'exact'))
        self.assertIn('MKV',item['label'])

    def test_audio_only(self):
        item=self.inspect([fmt('a',ext='mp3',vcodec='none',acodec='mp3',height=None,width=None,tbr=128)])[0]
        self.assertEqual(item['kind'],'audio')
        self.assertEqual(item['size'],1280000)
        self.assertEqual(item['sizeKind'],'estimate')
        self.assertEqual(parse_selection(item['id']),('a',None,'mp3','audio'))

    def test_native_head_probe_metadata(self):
        item=fmt('mkv',ext='mkv',tbr=0)
        probe=Mock(return_value=12345)
        enrich_direct_sizes({'formats':[item]},['mkv'],lambda:False,probe=probe,clock=lambda:0)
        self.assertEqual(item['filesize'],12345)
        probe.assert_called_once()

    def test_native_video_only(self):
        item=self.inspect([fmt('v',ext='webm',vcodec='vp9',acodec='none')])[0]
        self.assertEqual(item['kind'],'video')
        self.assertIn('Без звука',item['label'])

    def test_exclude_protected_invalid_unknown_and_external(self):
        for changes in (dict(has_drm=True),dict(ext='exe'),dict(ext='../mp3'),dict(vcodec=None),dict(acodec='unknown'),dict(protocol='rtmp'),dict(protocol='m3u8'),dict(format_id='a+b'),dict(vcodec='none',acodec='none')):
            d=fmt('x',ext='mkv')
            d.update(changes)
            self.assertIsNone(native_selection(d),changes)
        self.assertIsNone(native_selection(fmt('webm',ext='webm')))

    def test_live_does_not_add_native(self):
        items=self.inspect([fmt('mkv',ext='mkv'),fmt('mp4')],is_live=True)
        self.assertEqual(len(items),1)
        self.assertEqual(items[0]['extension'],'mp4')

    def test_invalid_key_shapes(self):
        for value in (['a',None,'../mp4','av'],['a','b','mkv','av'],['a',None,'mp3','video'],['a+b',None,'mkv','av'],['a',None,'mp4','av'],['a',None,'mkv','bad'],['a'],{},[None,None]):
            with self.assertRaises(ValueError,msg=str(value)):
                parse_selection(json.dumps(value))

    def test_native_output_no_merge_and_progress_audio(self):
        import tempfile
        item=fmt('a',ext='mp3',vcodec='none',acodec='mp3',height=None,width=None)
        info=dict(formats=[item,fmt('other')],duration=80)
        cb=Mock()
        cb.cancelled.return_value=False
        with tempfile.TemporaryDirectory() as root:
            output=str(pathlib.Path(root)/'audio.mp3')
            pathlib.Path(output).write_bytes(b'fixture')
            # MagicMock supplies the context-manager methods.
            from unittest.mock import MagicMock
            with patch.object(downloader,'extract',return_value=info),patch.object(downloader.yt_dlp,'YoutubeDL',side_effect=lambda opts: context(opts)):
                def context(opts):
                    y=MagicMock()
                    y.__enter__.return_value=y
                    y.prepare_filename.return_value=output
                    def process(data,download):
                        self.assertEqual([f['format_id'] for f in data['formats']],['a'])
                        self.assertEqual(opts['format'],'a')
                        opts['progress_hooks'][0](dict(status='downloading',total_bytes=10,downloaded_bytes=5))
                        return {}
                    y.process_ie_result.side_effect=process
                    return y
                self.assertEqual(downloader._download('https://vkvideo.ru/video-1_2',native_selection(item),root,cb),output)
            cb.merge.assert_not_called()
            self.assertEqual(cb.configure.call_args.args[0],False)
            self.assertEqual(cb.report.call_args.args[-1],'Звук')
