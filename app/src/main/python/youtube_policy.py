"""Public YouTube video normalization and bounded, non-identifying diagnostics."""
import importlib.util
import os
import subprocess
import tempfile
from functools import lru_cache
from urllib.parse import urlsplit
from source_policy import source, preflight


def is_youtube(url):
    try:
        return source(urlsplit(url).hostname) == 'youtube'
    except (ValueError, TypeError):
        return False


def canonical_url(url):
    # Caller validates the URL; independently refuse invalid or collection forms.
    if not is_youtube(url) or preflight(url):
        return url
    p = urlsplit(url)
    if p.path in ('/watch', '/watch/'):
        video_id = next(part[2:] for part in p.query.split('&') if part.startswith('v='))
    else:
        video_id = p.path.rstrip('/').rsplit('/', 1)[-1]
    return 'https://www.youtube.com/watch?v=' + video_id


def runtime_options(callback):
    """Only enable an executable supplied by our Android package, never PATH/remote scripts."""
    method = getattr(callback, 'javascriptRuntime', None)
    path = str(method() or '') if method is not None else ''
    enabled = bool(path and os.path.isabs(path) and os.path.isfile(path) and os.access(path, os.X_OK))
    return {'js_runtimes': {'quickjs': {'path': path}} if enabled else {},
            'remote_components': []}


@lru_cache(maxsize=1)
def runtime_selftest(path):
    """Offline smoke test: execute the installed runner and initialize bundled EJS."""
    if not path or not os.path.isabs(path) or not os.path.isfile(path) or not os.access(path, os.X_OK):
        return 'runtime_missing'
    def run_script(code, expected):
        with tempfile.NamedTemporaryFile(mode='w', suffix='.js', encoding='utf-8') as script:
            script.write(code)
            script.flush()
            run = subprocess.run([path, '--script', script.name], capture_output=True,
                                 text=True, timeout=6)
        return run.returncode == 0 and run.stdout.strip() == expected and not run.stderr
    try:
        version = subprocess.run([path, '--help'], capture_output=True, text=True, timeout=3)
        if (version.returncode != 0 or 'QuickJS-ng version 0.12.0' not in version.stdout
                or not run_script('console.log(JSON.stringify({ok:true,n:2+3}));', '{"ok":true,"n":5}')):
            return 'runtime_error'
    except Exception:
        return 'runtime_error'
    try:
        import yt_dlp_ejs
        import yt_dlp_ejs.yt.solver as solver
    except ImportError:
        return 'ejs_missing'
    try:
        if str(yt_dlp_ejs.version) != '0.9.0':
            return 'ejs_error'
        code = solver.lib() + '''
function require(name) {
    const result = (lib?.lib ?? lib)[name];
    if (!result) throw new Error('Missing library');
    return result;
}
if (typeof structuredClone !== 'function') {
    function structuredClone(x) { return JSON.parse(JSON.stringify(x)); }
}
''' + solver.core() + '\nconsole.log(typeof jsc.default);\n'
        return 'pass' if run_script(code, 'function') else 'ejs_error'
    except Exception:
        return 'ejs_error'


_SIGNALS = (
    ('bot_verification', ("sign in to confirm you’re not a bot", "sign in to confirm you're not a bot", "sign in to confirm you are not a bot", 'confirm that you are not a bot', 'confirm that you’re not a bot', "confirm that you're not a bot")),
    ('age_restricted', ('sign in to confirm your age', 'confirm your age', 'age-restricted', 'age restricted')),
    ('members_only', ('members-only', 'members only', 'join this channel to get access')),
    ('auth_required', ('sign in to confirm', 'login required', 'sign in to view', 'authentication required', 'sign in to access')),
    ('geo_restricted', ('not available in your country', 'not available in your region', 'geo-restricted')),
    ('video_unavailable', ('private video', 'video is private', 'video unavailable', 'video has been removed', 'video is unavailable')),
    ('protected', ('drm protected', 'drm-protected', 'drm protection')),
    ('js_runtime_missing', ('no supported javascript runtime', 'no javascript runtime', 'javascript runtime could not be found')),
    ('js_ejs_missing', ('no usable challenge solver', 'no usable ejs', 'solver script unavailable', 'failed to load challenge solver', 'script version is not supported')),
    ('js_runtime_error', ('error running quickjs', 'challenge solving failed', 'challenge solver failed', 'nsig extraction failed', 'signature extraction failed')),
)


class YouTubeDiagnostics:
    """Capture only recognized signals. Never retain URL, title, tokens or exception text."""
    def __init__(self, callback=None):
        self.signals = set()
        if not runtime_options(callback)['js_runtimes']:
            self.signals.add('js_runtime_missing')
        elif importlib.util.find_spec('yt_dlp_ejs') is None:
            self.signals.add('js_ejs_missing')

    def observe(self, text):
        text = str(text).lower()
        for kind, phrases in _SIGNALS:
            if any(phrase in text for phrase in phrases):
                self.signals.add(kind)

    def debug(self, text):
        # yt-dlp debug/info messages may contain URL or arbitrary source text.
        pass

    def warning(self, text):
        self.observe(text)

    def error(self, text):
        self.observe(text)

    def resolve(self, error, base):
        seen = set()
        pending = [error]
        while pending and len(seen) < 16:
            item = pending.pop()
            if not isinstance(item, BaseException) or id(item) in seen:
                continue
            seen.add(id(item))
            self.observe(item)
            pending.extend([item.__cause__ or item.__context__, getattr(item, 'cause', None),
                            getattr(item, 'reason', None)])
            info = getattr(item, 'exc_info', None)
            if isinstance(info, tuple) and len(info) > 1:
                pending.append(info[1])
        # Do not mask network, timeout, invalid-link or cancellation reasons.
        if base not in ('extractor_error', 'extractor_metadata', 'permanent', 'no_formats', 'incompatible_formats', 'unknown'):
            return base
        for reason, _ in _SIGNALS[:-3]:
            if reason in self.signals:
                return reason
        if base == 'permanent':
            return base
        for reason in ('js_runtime_error', 'js_ejs_missing', 'js_runtime_missing'):
            if reason in self.signals:
                return reason
        return base
