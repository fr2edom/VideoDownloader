"""Classify actual exceptions, not the formatted traceback, for queue recovery."""
import errno
import re
import socket
import ssl
from http.client import IncompleteRead

_PERMANENT = (
    'certificate verify failed', 'certificate_verify_failed', 'certificate verification',
    'hostname mismatch', 'self-signed certificate', 'forbidden', 'unauthorized',
    'unsupported url', 'format недоступен', 'формат недоступен', 'drm protected',
    'drm-protected', 'private video', 'login required', 'not available in your country',
    'загрузка отменена', 'no space left', 'permission denied',
)
_TRANSIENT = (
    'timed out', 'timeout', 'connection reset', 'remote end closed',
    'temporary failure', 'connection aborted', 'connection refused',
    'network is unreachable', 'network unreachable', 'no route to host',
    'broken pipe', 'unexpected eof', 'incomplete read', 'incompleteread',
    'name resolution', 'no address associated', 'getaddrinfo failed',
)
_HTTP = re.compile(r'\b(?:http(?: error)?|status(?: code)?)\s*[:=]?\s*(\d{3})\b', re.I)
_NETWORK_ERRNO = {errno.ECONNRESET, errno.ECONNABORTED, errno.ECONNREFUSED,
                  errno.ENETUNREACH, errno.ENETDOWN, errno.EHOSTUNREACH,
                  errno.EPIPE, errno.ETIMEDOUT}

def classify(error):
    pending, seen, errors = [error], set(), []
    while pending and len(seen) < 16:
        item = pending.pop()
        if not isinstance(item, BaseException) or id(item) in seen:
            continue
        seen.add(id(item))
        errors.append(item)
        pending.extend([item.__cause__ or item.__context__,
                        getattr(item, 'reason', None), getattr(item, 'cause', None)])
        exc_info = getattr(item, 'exc_info', None)
        if isinstance(exc_info, tuple) and len(exc_info) > 1:
            pending.append(exc_info[1])
    messages = [str(e).lower() for e in errors]
    statuses = []
    for e, msg in zip(errors, messages):
        statuses.extend(int(n) for n in _HTTP.findall(msg))
        for key in ('status', 'code'):
            status = getattr(e, key, None)
            if isinstance(status, int) and 400 <= status <= 599:
                statuses.append(status)
    if (any(isinstance(e, (ssl.SSLCertVerificationError, PermissionError)) for e in errors)
            or any(t in msg for msg in messages for t in _PERMANENT)
            or any(400 <= code < 500 and code not in (408, 429) for code in statuses)):
        return 'permanent'
    if (any(isinstance(e, (TimeoutError, ConnectionError, socket.gaierror, IncompleteRead))
            or getattr(e, 'errno', None) in _NETWORK_ERRNO for e in errors)
            or any(t in msg for msg in messages for t in _TRANSIENT)
            or any(code in (408, 429, 500, 502, 503, 504) for code in statuses)):
        return 'transient'
    return 'unknown'


def search_failure(error):
    """Bounded reason for UI/journal, never original URL or error text."""
    from search_policy import SearchRejected
    pending, seen, errors = [error], set(), []
    while pending and len(seen) < 16:
        item = pending.pop()
        if not isinstance(item, BaseException) or id(item) in seen:
            continue
        seen.add(id(item))
        errors.append(item)
        pending.extend([item.__cause__ or item.__context__, getattr(item, 'reason', None),
                        getattr(item, 'cause', None)])
        exc_info = getattr(item, 'exc_info', None)
        if isinstance(exc_info, tuple) and len(exc_info) > 1:
            pending.append(exc_info[1])
    messages = [str(item).lower() for item in errors]
    for item in errors:
        if isinstance(item, SearchRejected):
            return item.reason
    if any('загрузка отменена' in m or 'поиск отменён' in m for m in messages):
        return 'cancelled'
    if any('unsupported url' in m for m in messages):
        return 'unsupported'
    if any('нет совместимых форматов' in m for m in messages):
        return 'no_formats'
    if any('нужна https-ссылка' in m for m in messages):
        return 'invalid'
    if any((isinstance(e, KeyError) and e.args and e.args[0] == 'video_balancer') for e in errors) or any("keyerror('video_balancer')" in m for m in messages):
        return 'extractor_metadata'
    # Permanent reasons (including TLS verification and 401/403/404) win.
    category = classify(error)
    if category == 'permanent':
        return 'permanent'
    if any(isinstance(e, socket.gaierror) for e in errors) or any(t in m for m in messages for t in ('no address associated', 'name resolution', 'getaddrinfo', 'nodename nor servname')):
        return 'dns'
    if any(isinstance(e, TimeoutError) for e in errors) or any(t in m for m in messages for t in ('timed out', 'timeout')):
        return 'timeout'
    if category != 'unknown':
        return category
    if any(type(e).__name__ in ('ExtractorError', 'DownloadError') for e in errors) or any('an extractor error has occurred' in m for m in messages):
        return 'extractor_error'
    return 'unknown'
