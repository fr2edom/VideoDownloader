import json
import pathlib
import tempfile
import unittest
from unittest.mock import patch, Mock, MagicMock

from test_native_formats import fmt
import downloader
from subtitle_policy import choices, parse_key, filename, valid_text, fetch_sidecar, MAX_BYTES

VTT = 'WEBVTT\n\n00:00:00.000 --> 00:00:01.000\nTest\n'
SRT = '1\n00:00:00,000 --> 00:00:01,000\nTest\n'
ASS = '[Script Info]\nTitle: Test\n[Events]\nDialogue: Test\n'
TTML = '<tt xmlns="http://www.w3.org/ns/ttml"><body><p>Test</p></body></tt>'
KEY = 'manual:ru:vtt'


class SubtitlePolicyTests(unittest.TestCase):
    def info(self, **kw):
        base=dict(formats=[fmt('mp4')], duration=10, subtitles={'ru':[dict(ext='vtt',data=VTT)]})
        base.update(kw)
        return base

    def test_metadata_no_urls_and_manual_auto_distinguished(self):
        info=self.info(automatic_captions={'ru':[dict(ext='vtt',url='https://cdn.example/a.vtt')]})
        self.assertEqual(list(choices(info)),[KEY,'auto:ru:vtt'])
        with patch.object(downloader,'extract',return_value=info):
            result=json.loads(downloader._inspect('https://vkvideo.ru/video-1_2',None,0))
        self.assertEqual(result['subtitles'],[KEY,'auto:ru:vtt'])
        self.assertNotIn('cdn.example/a.vtt',json.dumps(result))
        self.assertEqual(result['formats'][0]['id'],json.dumps(['mp4',None]))

    def test_only_text_public_https_and_safe_language(self):
        tracks=[dict(ext='vtt',url='http://cdn.example/a'),dict(ext='exe',url='https://cdn.example/a'),
                dict(ext='vtt',url='https://user:pass@cdn.example/a'),dict(ext='vtt',url='https://127.0.0.1/a'),
                dict(ext='vtt',url='https://host.local/a'),dict(ext='vtt',url='https://cdn.example/a',protocol='m3u8'),
                dict(ext='vtt',data=VTT,has_drm=True),dict(ext='vtt',url='https://cdn.example/a:1',protocol='https')]
        self.assertEqual(list(choices(self.info(subtitles={'ru':tracks,'../bad':[dict(ext='vtt',data=VTT)]}))),[KEY])
        self.assertFalse(choices(self.info(is_live=True)))
        self.assertFalse(choices(self.info(subtitles=None)))

    def test_key_and_names(self):
        self.assertEqual(parse_key(KEY),('manual','ru','vtt'))
        self.assertEqual(filename(KEY),'subtitle-manual-ru.vtt')
        for bad in ('../ru','manual:../ru:vtt','manual:ru:exe','auto:ru:vtt:bad','manual::srt'):
            with self.assertRaises(ValueError): parse_key(bad)

    def test_text_sanity_all_supported_formats(self):
        for ext, text in [('vtt',VTT),('srt',SRT),('ass',ASS),('ttml',TTML)]:
            self.assertTrue(valid_text(text.encode(),ext))
            self.assertFalse(valid_text(b'<html>Access denied</html>',ext))
        self.assertFalse(valid_text(b'\xff','vtt'))
        self.assertFalse(valid_text(b'<!DOCTYPE tt><tt/>','ttml'))
        self.assertFalse(valid_text(b'WEBVTT\n\0','vtt'))

    def test_inline_staged_and_reusable(self):
        with tempfile.TemporaryDirectory() as root:
            path=fetch_sidecar(self.info(),KEY,root,lambda:False,lambda:None)
            self.assertEqual(pathlib.Path(path).read_text(),VTT)
            self.assertEqual(fetch_sidecar(self.info(subtitles={}),KEY,root,lambda:False,lambda:None),path)
            self.assertFalse(pathlib.Path(path+'.part').exists())

    def response(self, data, expected=None):
        response=MagicMock()
        response.__enter__.return_value=response
        response.read.side_effect=[data,b'']
        response.getcode.return_value=200
        response.geturl.return_value='https://cdn.example/a.vtt'
        response.headers={'Content-Length':str(len(data) if expected is None else expected)}
        opener=Mock()
        opener.open.return_value=response
        return opener

    def test_direct_response_and_rate(self):
        info=self.info(subtitles={'ru':[dict(ext='vtt',url='https://cdn.example/a.vtt')]})
        with tempfile.TemporaryDirectory() as root:
            pace=Mock()
            path=fetch_sidecar(info,KEY,root,lambda:False,lambda:None,pace,self.response(VTT.encode()))
            self.assertEqual(pathlib.Path(path).read_text(),VTT)
            self.assertEqual(pace.call_args.args[0],len(VTT.encode()))

    def test_reject_incomplete_oversize_and_cancel(self):
        info=self.info(subtitles={'ru':[dict(ext='vtt',url='https://cdn.example/a.vtt')]})
        with tempfile.TemporaryDirectory() as root:
            for expected in (len(VTT)+20,MAX_BYTES+1):
                with self.assertRaises((ValueError,IOError)):
                    fetch_sidecar(info,KEY,root,lambda:False,lambda:None,opener=self.response(VTT.encode(),expected))
            with self.assertRaises(RuntimeError):
                fetch_sidecar(info,KEY,root,lambda:True,lambda:None)
            self.assertEqual(list(pathlib.Path(root).iterdir()),[])

    def test_media_download_with_sidecar_and_without(self):
        cb=Mock();cb.cancelled.return_value=False
        info=self.info()
        with tempfile.TemporaryDirectory() as root:
            media=pathlib.Path(root)/'video.mp4'
            media.write_bytes(b'fixture')
            def context(opts):
                y=MagicMock()
                y.__enter__.return_value=y
                y.prepare_filename.return_value=str(media)
                return y
            with patch.object(downloader,'extract',return_value=info),patch.object(downloader.yt_dlp,'YoutubeDL',side_effect=context):
                self.assertEqual(downloader._download('https://vkvideo.ru/video-1_2',json.dumps(['mp4',None]),root,cb),str(media))
                cb.subtitlePhase.assert_not_called()
                self.assertEqual(downloader._download('https://vkvideo.ru/video-1_2',json.dumps(['mp4',None]),root,cb,subtitle=KEY),str(media))
            cb.subtitlePhase.assert_called_once()
            self.assertEqual((pathlib.Path(root)/filename(KEY)).read_text(),VTT)

    def test_unavailable_sidecar_fails_without_deleting_media(self):
        cb=Mock();cb.cancelled.return_value=False
        with tempfile.TemporaryDirectory() as root:
            media=pathlib.Path(root)/'video.mp4'
            media.write_bytes(b'fixture')
            y=MagicMock();y.__enter__.return_value=y;y.prepare_filename.return_value=str(media)
            with patch.object(downloader,'extract',return_value=self.info(subtitles={})),patch.object(downloader.yt_dlp,'YoutubeDL',return_value=y):
                with self.assertRaisesRegex(ValueError,'субтитры недоступны'):
                    downloader._download('https://vkvideo.ru/video-1_2',json.dumps(['mp4',None]),root,cb,subtitle=KEY)
            cb.subtitleFailure.assert_called_once()
            self.assertTrue(media.is_file())
