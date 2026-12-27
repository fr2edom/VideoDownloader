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


class LiveRate:
    def __init__(self, callback, clock=time.monotonic, sleep=time.sleep):
        self.callback = callback
        self.clock = clock
        self.sleep = sleep
        self._fd = None
        self._start = None
        self._count = 0
        self._end = None
        self._heartbeat = clock()

    def pace(self, count, elapsed):
        """Pace only the current block, not all bytes since download start."""
        if self.callback.cancelled():
            raise RuntimeError('Загрузка отменена')
        rate = max(0, int(self.callback.rateBytes()))
        if not rate or count <= 0:
            return
        remaining = max(0.0, count - rate * max(0.0, elapsed))
        while remaining > 1e-6:
            if self.callback.cancelled():
                raise RuntimeError('Загрузка отменена')
            rate = max(0, int(self.callback.rateBytes()))
            if not rate:
                return
            before = self.clock()
            if before - self._heartbeat >= 1.0:
                self.callback.rateHeartbeat()
                self._heartbeat = before
            self.sleep(min(0.1, remaining / rate))
            remaining -= rate * max(0.0, self.clock() - before)
        if self.callback.cancelled():
            raise RuntimeError('Загрузка отменена')

    def block(self, fd, start, counter, first_elapsed):
        """Counter excludes resumed bytes; a new request resets its baseline."""
        counter = max(0, int(counter))
        same = fd is self._fd and start == self._start and counter >= self._count
        delta = counter - self._count if same else counter
        elapsed = max(0.0, self.clock() - self._end) if same and self._end is not None else first_elapsed
        self.pace(delta, elapsed)
        self._fd, self._start, self._count = fd, start, counter
        self._end = self.clock()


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
