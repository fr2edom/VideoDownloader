"""One-request, user-provided YouTube cookie validation. No file persistence."""
import re
import time
from search_policy import SearchRejected

MAX_BYTES = 65536
MAX_ROWS = 256


def youtube_cookie_text(text, now=None):
    """Return a strictly scoped Netscape cookie stream, or a finite safe error.

    Never echo the original input, names, values or domains in errors. Do not
    import the browser's full session, other sites or insecure credentials.
    """
    if not isinstance(text, str) or not text or len(text.encode('utf-8')) > MAX_BYTES or '\x00' in text or '\ufffd' in text:
        raise SearchRejected('session_invalid')
    now = time.time() if now is None else now
    lines = text.lstrip('\ufeff').splitlines()
    if not lines or lines[0].strip() not in ('# Netscape HTTP Cookie File', '# HTTP Cookie File'):
        raise SearchRejected('session_invalid')
    output = ['# Netscape HTTP Cookie File']
    rows = 0
    for line in lines[1:]:
        if not line.strip() or (line.startswith('#') and not line.startswith('#HttpOnly_')):
            continue
        rows += 1
        if rows > MAX_ROWS:
            raise SearchRejected('session_invalid')
        parts = line.split('\t')
        if len(parts) != 7:
            raise SearchRejected('session_invalid')
        domain, include_subdomains, path, secure, expires, name, value = parts
        d = domain.removeprefix('#HttpOnly_').lower()
        bare = d.removeprefix('.')
        if not re.fullmatch(r'(?:[a-z0-9-]+\.)*youtube\.com', bare):
            raise SearchRejected('session_scope')
        if ((include_subdomains not in ('TRUE','FALSE')) or
                (d.startswith('.') != (include_subdomains == 'TRUE')) or
                not path.startswith('/') or secure not in ('TRUE','FALSE') or
                not re.fullmatch(r'[0-9]{0,12}', expires) or not name or not value or
                any(ord(c) < 32 or ord(c) == 127 for field in parts for c in field)):
            raise SearchRejected('session_invalid')
        # Never forward insecure or expired cookies; zero/empty = session.
        if secure != 'TRUE' or (expires and int(expires) != 0 and int(expires) <= now):
            continue
        output.append('\t'.join(parts))
    if len(output) == 1:
        raise SearchRejected('session_empty')
    return '\n'.join(output) + '\n'
