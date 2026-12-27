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


@contextmanager
def native_rate_scope(limiter):
    """Temporarily override the native pacing hook, restoring it in finally."""
    with _SCOPE_LOCK:
        original = FileDownloader.slow_down
        owner = threading.get_ident()

        def slow_down(fd, start_time, now, byte_counter):
            if threading.get_ident() != owner:
                return original(fd, start_time, now, byte_counter)
            return limiter.block(fd, start_time, byte_counter,
                                 max(0.0, time.time() - start_time))

        FileDownloader.slow_down = slow_down
        try:
            yield
        finally:
            FileDownloader.slow_down = original
