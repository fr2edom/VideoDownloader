"""Metadata-only search limits. Android owns the outer wall-clock deadline."""
import time

MAX_ATTEMPTS = 3
SOCKET_TIMEOUT = 10.0
YOUTUBE_MAX_ATTEMPTS = 2
YOUTUBE_SOCKET_TIMEOUT = 7.0
YOUTUBE_BUDGET_SECONDS = 25.0
RETRY_REASONS = frozenset(('dns', 'timeout', 'transient'))


class SearchRejected(RuntimeError):
    def __init__(self, reason):
        super().__init__('VidLode search: ' + reason)
        self.reason = reason


class SearchBudget:
    def __init__(self, callback=None, clock=time.monotonic, *, youtube=False):
        self.callback = callback
        self.clock = clock
        self.deadline = clock() + (YOUTUBE_BUDGET_SECONDS if youtube else 55.0)
        self.max_attempts = YOUTUBE_MAX_ATTEMPTS if youtube else MAX_ATTEMPTS
        self.socket_timeout = YOUTUBE_SOCKET_TIMEOUT if youtube else SOCKET_TIMEOUT
        self.attempts = 0

    def check(self):
        if self.callback is not None and self.callback.cancelled():
            raise SearchRejected('cancelled')
        if self.clock() >= self.deadline:
            raise SearchRejected('timeout')

    def can_attempt(self):
        return self.attempts < self.max_attempts and self.clock() < self.deadline

    def begin(self):
        self.check()
        if not self.can_attempt():
            raise SearchRejected('timeout')
        self.attempts += 1
        if self.callback is not None:
            self.callback.attempt(self.attempts)

    def timeout(self):
        self.check()
        return min(self.socket_timeout, max(0.1, self.deadline - self.clock()))

    def retry(self, reason):
        self.check()
        return reason in RETRY_REASONS and self.can_attempt()


def reject_collection(info):
    # Do not iterate entries, even if they are lazy paginated generators.
    if isinstance(info, dict) and (info.get('_type') in ('playlist', 'multi_video') or 'entries' in info):
        raise SearchRejected('collection')
