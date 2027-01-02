"""Offline engine boundary contracts; no live provider calls."""
import importlib.util
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch
from importlib import metadata

ROOT = Path(__file__).resolve().parents[1]
PYTHON = ROOT / "app/src/main/python"
sys.path.insert(0, str(PYTHON))
import engine_dispatcher as ed


class EngineDispatcherTest(unittest.TestCase):
    def setUp(self):
        self.backend = Mock()
        self.backend.__version__ = "2026.12.12"
        self.loader = patch.object(ed.importlib, "import_module", return_value=self.backend)
        self.load = self.loader.start()
        self.addCleanup(self.loader.stop)

    def test_import_does_not_load_backend(self):
        spec = importlib.util.spec_from_file_location("dispatcher_lazy_test", PYTHON / "engine_dispatcher.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        self.load.assert_not_called()

    def test_normalize_preserves_result_for_partial_identity(self):
        self.backend.normalize.return_value = "https://vk.com/video-1_2?list=token"
        url = "https://vk.ru/feed?z=video-1_2&list=token"
        self.assertEqual(ed.normalize(url), self.backend.normalize.return_value)
        self.backend.normalize.assert_called_once_with(url)
        self.load.assert_called_once_with("downloader")

    def test_inspection_passes_same_callback_and_probe(self):
        callback = object()
        self.backend.inspect.return_value = '{"formats":[]}'
        self.assertEqual(ed.inspect("url",callback,3), self.backend.inspect.return_value)
        self.backend.inspect.assert_called_once_with("url",callback,3)
        self.load.assert_called_once_with("downloader")

    def test_download_preserves_all_arguments_and_result(self):
        callback = object()
        self.backend.download.return_value = "/partial/result.mp4"
        args = ("url","format","directory",callback,1234,3,True,"subtitle")
        self.assertEqual(ed.download(*args),self.backend.download.return_value)
        self.backend.download.assert_called_once_with(*args)
        self.load.assert_called_once_with("downloader")

    def test_actual_backend_selection_is_reported_before_download(self):
        callback = Mock()
        def execute(*args):
            callback.engineSelected.assert_called_once_with("yt-dlp","2026.12.12")
            return "/partial/result.mp4"
        self.backend.download.side_effect = execute
        self.assertEqual(ed.download("url","format","directory",callback),"/partial/result.mp4")
        self.load.assert_called_once_with("downloader")

    def test_telemetry_failure_does_not_change_download(self):
        callback = Mock()
        callback.engineSelected.side_effect = RuntimeError("error")
        self.backend.download.return_value = "/partial/result.mp4"
        self.assertEqual(ed.download("url","format","directory",callback),"/partial/result.mp4")
        self.backend.download.assert_called_once()

    def test_untrusted_backend_version_is_not_recorded(self):
        callback = Mock()
        self.backend.__version__ = "https://private/token"
        ed.download("url","format","directory",callback)
        callback.engineSelected.assert_called_once_with("yt-dlp","")

    def test_download_defaults_preserved(self):
        callback = object()
        ed.download("url","format","directory",callback)
        self.backend.download.assert_called_once_with("url","format","directory",callback,0,10,False,"")

    def test_failure_is_not_retried_or_replaced(self):
        error = RuntimeError("cancelled")
        self.backend.download.side_effect = error
        with self.assertRaises(RuntimeError) as caught:
            ed.download("url","format","directory",object())
        self.assertIs(caught.exception,error)
        self.backend.download.assert_called_once()
        self.load.assert_called_once_with("downloader")

    def test_registry_reports_real_loaded_version_not_source_success(self):
        with patch.object(metadata,"version",return_value="0.9.0"):
            info = json.loads(ed.runtime_info())
        self.assertEqual(info["selected_engine"],"yt-dlp")
        self.assertEqual(info["engines"],[{"id":"yt-dlp","status":"loaded","version":"2026.12.12"},{"id":"http-direct","status":"loaded","version":"2026.12.12"}])
        self.assertEqual(info["python_version"],sys.version.split()[0])
        self.assertEqual(info["ejs_version"],"0.9.0")
        self.assertFalse(info["ffmpeg_integrated"])
        self.assertFalse(info["ffprobe_integrated"])
        self.assertEqual(info["source_test"],"not_tested")
        self.assertEqual(info["update_mode"],"signed_apk")
        self.backend.inspect.assert_not_called()
        self.backend.download.assert_not_called()

    def test_unavailable_backend_and_missing_metadata_are_truthful(self):
        self.load.side_effect = RuntimeError("secret-token https://host/private")
        with patch.object(metadata,"version",side_effect=metadata.PackageNotFoundError("missing")):
            raw = ed.runtime_info()
        info = json.loads(raw)
        self.assertEqual(info["engines"],[{"id":"yt-dlp","status":"unavailable","version":""},{"id":"http-direct","status":"unavailable","version":""}])
        self.assertEqual(info["ejs_version"],"")
        self.assertNotIn("secret-token",raw)
        self.assertNotIn("https://",raw)

    def test_untrusted_version_is_not_copied(self):
        self.backend.__version__ = "bad\nsecret=abcd"
        with patch.object(metadata,"version",return_value="https://secret"):
            info = json.loads(ed.runtime_info())
        self.assertEqual(info["engines"][0]["version"],"")
        self.assertEqual(info["ejs_version"],"")

 
class RealBackendBoundaryTest(unittest.TestCase):
    # CI installs the pinned yt-dlp dependencies used by downloader.py.
    # No provider is contacted by these contract tests.
    def test_real_runtime_and_partial_normalization_match(self):
        import downloader
        info = json.loads(ed.runtime_info())
        self.assertEqual(info["engines"][0]["status"],"loaded")
        self.assertEqual(info["engines"][0]["version"],downloader.__version__)
        for url in ("https://vk.ru/feed?z=video-1_2&list=token",
                    "https://ok.ru/videoembed/123", "https://vimeo.com/123"):
            self.assertEqual(ed.normalize(url),downloader.normalize(url))

    def test_deferred_provider_guard_is_preserved(self):
        import downloader
        callback = Mock()
        with patch.object(downloader,"_inspect") as inspect:
            with self.assertRaises(RuntimeError):
                ed.inspect("https://www.youtube.com/watch?v=abcdefghijk",callback,0)
            inspect.assert_not_called()
        callback.searchFailure.assert_called_once_with("source_deferred")

    def test_removed_provider_guard_is_preserved(self):
        import downloader
        callback = Mock()
        with patch.object(downloader,"_download") as download:
            with self.assertRaises(RuntimeError):
                ed.download("https://www.dailymotion.com/video/x123","f","directory",callback)
            download.assert_not_called()
        callback.failureKind.assert_called_once_with("source_removed")


class EngineIntegrationTest(unittest.TestCase):
    def setUp(self):
        base = ROOT / "app/src/main/java/ru/home/video"
        self.activity = (base / "MainActivity.java").read_text(encoding="utf-8")
        self.service = (base / "DownloadService.java").read_text(encoding="utf-8")
        self.search = (base / "SearchService.java").read_text(encoding="utf-8")
        self.center = (base / "EngineCenter.java").read_text(encoding="utf-8")

    def test_transfer_and_partial_key_use_same_adapter(self):
        self.assertIn('getModule("engine_dispatcher").callAttr("normalize",u)', self.service)
        self.assertIn('getModule("engine_dispatcher").callAttr("download",j.url,j.format,w.dir.getAbsolutePath(),new Callback(w),w.rateBytes(),w.retries,true,j.subtitle)', self.service)
        self.assertNotIn('getModule("downloader")',self.service)
        self.assertIn("UUID.nameUUIDFromBytes", self.service)

    def test_search_keeps_private_worker_and_same_callback(self):
        self.assertIn('getModule("engine_dispatcher").callAttr("inspect",url,cb,probe)',self.search)
        self.assertIn('if(!rejected.isEmpty()){send(reply,ERROR,id,null,rejected);return true;}', self.search)
        self.assertIn("android.os.Process.killProcess",self.search)

    def test_center_is_on_demand_not_eager_at_activity_creation(self):
        self.assertNotIn("Python.getInstance()",self.activity)
        self.assertIn('engines.setOnClickListener(v->EngineCenter.show(this))',self.activity)
        self.assertIn('getModule("engine_dispatcher").callAttr("runtime_info")',self.center)
        self.assertNotIn("postDelayed",self.center)
        self.assertNotIn("startService",self.center)

    def test_report_contains_no_raw_url_or_exception_text(self):
        self.assertIn('MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode"',self.center)
        self.assertIn("Доступность источников: не проверено",self.center)
        self.assertNotIn("getMessage()",self.center)
        self.assertNotIn("getStackTrace",self.center)
        self.assertNotIn("getString(\"url\")",self.center)

    def test_explicit_engine_probe_reuses_search_gate_and_skips_size_probes(self):
        self.assertIn("final int generation=beginSearch(false,1)",self.activity)
        self.assertIn("SearchClient.inspect(this,link,0,deadline,cancelled",self.activity)
        self.assertIn("finishSearch(generation,outcome)",self.activity)
        self.assertIn("SearchDiagnostics.operationPreflight(url)",self.center)
        self.assertIn("a.startEngineProbe(url,()->cancelled||closed",self.center)
        self.assertIn("EngineCheckPolicy.probeStatus(r.reason,r.formats)",self.center)
        payload=self.center.split("final String payload=",1)[1].split("exporting=true",1)[0]
        self.assertNotIn("link.getText()",payload)
        self.assertNotIn("url",payload)

    def test_history_and_diagnostics_are_separate_and_allowlisted(self):
        base = ROOT / "app/src/main/java/ru/home/video"
        store = (base / "EngineDiagnosticsStore.java").read_text(encoding="utf-8")
        metrics = (base / "MetricsStore.java").read_text(encoding="utf-8")
        history = (base / "HistoryStore.java").read_text(encoding="utf-8")
        stats = (base / "StatsScreen.java").read_text(encoding="utf-8")
        self.assertIn("EngineDiagnosticsStore.load(a)", self.center)
        self.assertIn("EngineDiagnosticsStore.clear(a)", self.center)
        self.assertIn("EngineProbeResult.create(",store)
        self.assertNotIn('.put("url"',store)
        self.assertNotIn('.put("title"',store)
        self.assertIn('public void engineSelected(String id,String version)',self.service)
        self.assertIn('w.stats.engineTrace().encode()',self.service)
        self.assertIn('putString("engine:"+taskId',metrics)
        self.assertIn('remove("engine:"+taskId)',metrics)
        self.assertIn('.put("engineTrace",EngineTrace.decode(engineTrace).encode())',history)
        self.assertIn('EngineTrace.decode(record.optString("engineTrace"))',stats)
        self.assertIn('record.optBoolean("localConversion")',stats)

    def test_release_checks_are_metadata_only_and_independent(self):
        base = ROOT / "app/src/main/java/ru/home/video"
        channel = (base / "EngineReleaseChannel.java").read_text(encoding="utf-8")
        check = (base / "EngineUpdateCheck.java").read_text(encoding="utf-8")
        store = (base / "EngineUpdateStore.java").read_text(encoding="utf-8")
        self.assertIn('"yt-dlp-nightly-builds"',channel)
        self.assertIn('connection.setInstanceFollowRedirects(false)',check)
        self.assertIn('new URL(channel.api())',check)
        self.assertIn('metadata.optString("published_at","")',check)
        self.assertNotIn("download_url",check)
        self.assertNotIn("FileOutputStream",check)
        self.assertIn('putString("attempt:"+result.channel.key',store)
        self.assertIn('if(result.success())edit.putString("success:"+result.channel.key',store)
        self.assertIn('if(result==null||!result.persistable())return false',store)
        self.assertIn("EngineUpdateStore.channel(a)",self.center)
        self.assertIn("EngineUpdateStore.select(a,channel)",self.center)
        self.assertIn("updateText(EngineReleaseChannel.STABLE)",self.center)
        self.assertIn("updateText(EngineReleaseChannel.NIGHTLY)",self.center)
        self.assertIn("EngineUpdateCheck.check(selected,engineVersion)",self.center)
        self.assertNotIn("getModule(\"downloader\")",self.center)
        self.assertIn("static void clear(Context c)",(base / "EngineDiagnosticsStore.java").read_text(encoding="utf-8"))
        self.assertNotIn("engine_updates",(base / "EngineDiagnosticsStore.java").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
