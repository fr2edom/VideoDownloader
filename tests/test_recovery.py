import errno
import pathlib
import socket
import ssl
import sys
import unittest
from urllib.error import HTTPError, URLError

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from recovery import classify

class RecoveryTest(unittest.TestCase):
    def test_timeout(self):
        self.assertEqual('transient', classify(TimeoutError('read timed out')))
    def test_dns_chain(self):
        self.assertEqual('transient', classify(URLError(socket.gaierror(-3, 'Temporary failure'))))
    def test_connection_reset(self):
        self.assertEqual('transient', classify(OSError(errno.ECONNRESET, 'reset')))
    def test_text_wrapped(self):
        self.assertEqual('transient', classify(RuntimeError('CDN: network is unreachable')))
    def test_http_retryable(self):
        for status in (408, 429, 500, 502, 503, 504):
            with self.subTest(status=status):
                self.assertEqual('transient', classify(HTTPError('https://example.invalid',status,'error',None,None)))
    def test_http_permanent(self):
        for status in (400,401,403,404,410,451):
            with self.subTest(status=status):
                self.assertEqual('permanent', classify(HTTPError('https://example.invalid',status,'error',None,None)))
    def test_cert_not_retried(self):
        self.assertEqual('permanent',classify(ssl.SSLCertVerificationError('certificate verify failed')))
    def test_permanent_takes_priority(self):
        self.assertEqual('permanent',classify(RuntimeError('HTTP Error 403 after timeout')))
    def test_no_format(self):
        self.assertEqual('permanent',classify(ValueError('Формат недоступен')))
    def test_storage(self):
        self.assertEqual('permanent',classify(OSError(errno.ENOSPC,'No space left on device')))
    def test_cancelled(self):
        self.assertEqual('permanent',classify(RuntimeError('Загрузка отменена')))
    def test_unknown(self):
        self.assertEqual('unknown',classify(ValueError('unexpected format')))
    def test_chained(self):
        try:
            try: raise TimeoutError('request')
            except Exception as e: raise RuntimeError('wrapped') from e
        except RuntimeError as e:
            self.assertEqual('transient',classify(e))
    def test_cycle(self):
        e=RuntimeError('unexpected')
        e.__cause__=e
        self.assertEqual('unknown',classify(e))
