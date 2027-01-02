"""Single-engine dispatcher: all queue ownership stays in Android.

The adapter deliberately delegates normalization, inspection and downloading
without changing arguments, results, errors, source guards or retries.
No backend is imported before an explicit operation.
"""
import importlib
import json
import re
import sys


class YtDlpEngine:
    engine_id = "yt-dlp"

    @staticmethod
    def _backend():
        return importlib.import_module("downloader")

    def normalize(self, url):
        return self._backend().normalize(url)

    def inspect(self, url, callback=None, size_probe_limit=6):
        return self._backend().inspect(url, callback, size_probe_limit)

    def download(self, url, fmt, directory, callback, rate_limit=0,
                 retry_limit=10, live_rate=False, subtitle=""):
        backend = self._backend()
        # Provenance is recorded only at actual backend dispatch, never at
        # queue admission or by consulting a later installed APK.
        try:
            selected = getattr(callback, "engineSelected", None)
            if selected is not None:
                selected(self.engine_id, _version(getattr(backend, "__version__", None)))
        except Exception:
            # Telemetry must not obstruct the existing download path.
            pass
        return backend.download(url, fmt, directory, callback, rate_limit,
                                retry_limit, live_rate, subtitle)

    def describe(self):
        try:
            backend = self._backend()
        except Exception:
            # Do not expose exception messages or paths in the diagnostic report.
            return {"id": self.engine_id, "status": "unavailable", "version": ""}
        return {"id": self.engine_id, "status": "loaded",
                "version": _version(getattr(backend, "__version__", None))}


def _version(value):
    """Only allow bounded version tokens into the diagnostic export."""
    return value if isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._+-]{0,79}", value) else ""


# The sole registered engine uses the existing pinned backend. No fallback,
# dynamic plugins, untrusted imports, background workers or separate queues.
_ENGINE = YtDlpEngine()
_REGISTRY = {_ENGINE.engine_id: _ENGINE}


def _selected():
    return _REGISTRY["yt-dlp"]


def normalize(url):
    return _selected().normalize(url)


def inspect(url, callback=None, size_probe_limit=6):
    return _selected().inspect(url, callback, size_probe_limit)


def download(url, fmt, directory, callback, rate_limit=0,
             retry_limit=10, live_rate=False, subtitle=""):
    return _selected().download(url, fmt, directory, callback, rate_limit,
                                retry_limit, live_rate, subtitle)


def runtime_info():
    """Local component inventory only: no network or extractor availability test."""
    try:
        from importlib import metadata
        ejs = _version(metadata.version("yt-dlp-ejs"))
    except Exception:
        ejs = ""
    return json.dumps({
        "selected_engine": _selected().engine_id,
        "engines": [engine.describe() for engine in _REGISTRY.values()],
        "python_version": _version(sys.version.split()[0]),
        "ejs_version": ejs,
        "ffmpeg_integrated": False,
        "ffprobe_integrated": False,
        "update_mode": "signed_apk",
        "source_test": "not_tested",
    }, ensure_ascii=False)
