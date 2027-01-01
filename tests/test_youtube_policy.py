"""Offline behavior: no network requests and no actual media downloads."""
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0,str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from youtube_policy import canonical_url, is_youtube, runtime_options, YouTubeDiagnostics, runtime_selftest


class YouTubePolicyTests(unittest.TestCase):
    def test_normalization(self):
        target = 'https://www.youtube.com/watch?v=AbCdEf123_-'
        for url in ('https://youtube.com/shorts/AbCdEf123_-?si=example',
                    'https://youtu.be/AbCdEf123_-?si=example',
                    'https://m.youtube.com/watch?list=PLabc&v=AbCdEf123_-',
                    'https://youtube.com/embed/AbCdEf123_-'):
            self.assertEqual(canonical_url(url), target)

    def test_no_rewrite_other_or_invalid(self):
        for url in ('https://rutube.ru/video/example', 'https://youtube.com/playlist?list=PLabc',
                    'https://youtube.com.evil.example/watch?v=AbCdEf123_-',
                    'https://youtube.com/watch?v=short'):
            self.assertEqual(canonical_url(url), url)
        self.assertFalse(is_youtube(None))

    def test_runtime_none_does_not_use_path(self):
        self.assertEqual(runtime_options(None), {'js_runtimes': {}, 'remote_components': []})

    def test_runtime_explicit_executable(self):
        with tempfile.TemporaryDirectory() as d:
            executable = Path(d) / 'libvidlode_qjs.so'
            executable.touch()
            executable.chmod(0o700)
            class Callback:
                def javascriptRuntime(self): return str(executable)
            self.assertEqual(runtime_options(Callback()), {'js_runtimes': {'quickjs': {'path': str(executable)}}, 'remote_components': []})
            executable.chmod(0o600)
            self.assertEqual(runtime_options(Callback())['js_runtimes'], {})

    def test_distinct_failure_reasons(self):
        for message, expected in (
                ('ERROR: Sign in to confirm your age', 'age_restricted'),
                ("ERROR: Sign in to confirm you’re not a bot", 'bot_verification'),
                ("ERROR: Sign in to confirm you're not a bot", 'bot_verification'),
                ('ERROR: members-only video', 'members_only'),
                ('ERROR: login required', 'auth_required'),
                ('ERROR: This video is private', 'video_unavailable'),
                ('ERROR: not available in your country', 'geo_restricted'),
                ('ERROR: DRM-protected', 'protected'),
                ('Error running QuickJS process (returncode: 6)', 'js_runtime_error'),
                ('No usable challenge solver script available', 'js_ejs_missing')):
            with self.subTest(message=message):
                d = YouTubeDiagnostics()
                d.warning(message + ' https://private.test/token')
                self.assertEqual(d.resolve(RuntimeError('unknown'), 'extractor_error'),expected)
                self.assertNotIn('private.test',repr(d.signals))

    def test_runtime_warning_only_if_no_formats(self):
        d = YouTubeDiagnostics()
        for base in ('timeout','dns','cancelled','invalid','collection','transient','permanent'):
            self.assertEqual(d.resolve(RuntimeError('generic'),base),base)
        self.assertEqual(d.resolve(RuntimeError('generic'),'extractor_error'),'js_runtime_missing')

    def test_chained_runtime_failure(self):
        d=YouTubeDiagnostics()
        try:
            try: raise RuntimeError('Error running QuickJS process')
            except RuntimeError as err: raise RuntimeError('wrapped') from err
        except RuntimeError as err:
            self.assertEqual(d.resolve(err,'extractor_error'),'js_runtime_error')

    def test_runtime_selftest_missing_path(self):
        runtime_selftest.cache_clear()
        self.assertEqual(runtime_selftest('/does-not-exist/vidlode_qjs'), 'runtime_missing')

    def test_runtime_selftest_wrong_version(self):
        runtime_selftest.cache_clear()
        with tempfile.TemporaryDirectory() as d:
            executable=Path(d)/'libvidlode_qjs.so'
            executable.touch()
            executable.chmod(0o700)
            with patch('youtube_policy.subprocess.run') as run:
                run.return_value.returncode=0
                run.return_value.stdout='other version'
                self.assertEqual(runtime_selftest(str(executable)), 'runtime_error')
                self.assertEqual(run.call_count,1)

    def test_runtime_selftest_execution_timeout(self):
        import subprocess
        runtime_selftest.cache_clear()
        with tempfile.TemporaryDirectory() as d:
            executable=Path(d)/'libvidlode_qjs.so'
            executable.touch()
            executable.chmod(0o700)
            with patch('youtube_policy.subprocess.run',side_effect=subprocess.TimeoutExpired('qjs',3)):
                self.assertEqual(runtime_selftest(str(executable)), 'runtime_error')

    def test_bot_is_distinct_from_single_video_login(self):
        d=YouTubeDiagnostics()
        d.error("Sign in to confirm you're not a bot")
        self.assertEqual(d.resolve(RuntimeError('unknown'),'extractor_error'),'bot_verification')
        self.assertEqual(d.resolve(RuntimeError('unknown'),'cancelled'),'cancelled')

    def test_options_scoped_to_youtube(self):
        import downloader
        opts=downloader.options(url='https://youtube.com/watch?v=AbCdEf123_-')
        self.assertEqual(opts['remote_components'],[])
        self.assertEqual(opts['js_runtimes'],{})
        self.assertNotIn('js_runtimes',downloader.options(url='https://rutube.ru/video/test'))
