"""Cooperative, live rate pacing for the pinned yt-dlp native downloader.

The native HTTP downloader calls slow_down after every written block; native
HLS/DASH use the same HTTP downloader for fragments. Only the current download
thread is overridden. Other threads retain yt-dlp's original behavior.
"""
import time
import threading
from contextlib import contextmanager
from yt_dlp.downloader.common import FileDownloader

_SCOPE_LOCK = threading.RLock()
_SCOPES = {}
_ORIGINAL = None


from rate_pacing import LiveRate


def _dispatch(fd, start_time, now, byte_counter):
    with _SCOPE_LOCK:
        stack = _SCOPES.get(threading.get_ident())
        limiter = stack[-1] if stack else None
        original = _ORIGINAL
    if limiter is None:
        # A caller may have obtained the dispatcher just before the last
        # scope exited. In that case the original method is restored.
        fallback = original or FileDownloader.slow_down
        if fallback is _dispatch:
            return
        return fallback(fd, start_time, now, byte_counter)
    return limiter.block(fd, start_time, byte_counter,
                         max(0.0, time.time() - start_time))


@contextmanager
def native_rate_scope(limiter):
    """Register a per-thread limiter; do not lock during network transfer."""
    global _ORIGINAL
    owner = threading.get_ident()
    with _SCOPE_LOCK:
        if not _SCOPES:
            _ORIGINAL = FileDownloader.slow_down
            FileDownloader.slow_down = _dispatch
        _SCOPES.setdefault(owner, []).append(limiter)
    try:
        yield
    finally:
        with _SCOPE_LOCK:
            stack = _SCOPES[owner]
            stack.pop()
            if not stack:
                del _SCOPES[owner]
            if not _SCOPES:
                FileDownloader.slow_down = _ORIGINAL
                _ORIGINAL = None
