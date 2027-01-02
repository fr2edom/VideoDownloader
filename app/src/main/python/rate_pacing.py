"""Shared per-block live byte pacing for queue workers."""
import time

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
