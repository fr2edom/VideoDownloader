"""Bounded source-provided text sidecars. No conversion or remote media probes."""
import ipaddress
import os
import re
import time
from urllib.parse import urlparse
from urllib.request import Request, build_opener
from size_policy import NoRedirect

MAX_BYTES = 4 * 1024 * 1024
MAX_CHOICES = 120
EXTS = ('srt', 'vtt', 'ass', 'ttml')
LANG = re.compile(r'[A-Za-z0-9][A-Za-z0-9_-]{0,34}')


def parse_key(key):
    if not isinstance(key, str):
        raise ValueError('Некорректный выбор субтитров')
    parts = key.split(':')
    if len(parts) != 3 or parts[0] not in ('manual', 'auto') or not LANG.fullmatch(parts[1]) or parts[2] not in EXTS:
        raise ValueError('Некорректный выбор субтитров')
    return tuple(parts)


def source_url(value):
    if not isinstance(value, str):
        return False
    try:
        p = urlparse(value)
        host = p.hostname
        if p.scheme != 'https' or not host or p.username or p.password or p.port not in (None, 443) or '.' not in host or host.endswith(('.local', '.localhost')):
            return False
        try:
            ipaddress.ip_address(host)
            return False
        except ValueError:
            return True
    except ValueError:
        return False


def eligible(track):
    return (isinstance(track, dict) and track.get('ext') in EXTS and not track.get('has_drm')
            and (isinstance(track.get('data'), str) and 0 < len(track['data']) <= MAX_BYTES
                 or source_url(track.get('url')) and track.get('protocol') in (None, '', 'https', 'http')))


def choices(info):
    if info.get('is_live') or info.get('live_status') == 'is_live':
        return {}
    result = {}
    for kind, field in (('manual', 'subtitles'), ('auto', 'automatic_captions')):
        table = info.get(field)
        if not isinstance(table, dict):
            continue
        for lang, items in table.items():
            if not isinstance(lang, str) or not LANG.fullmatch(lang) or not isinstance(items, list):
                continue
            for track in items:
                if eligible(track):
                    key = ':'.join((kind, lang, track['ext']))
                    result.setdefault(key, track)
                    if len(result) >= MAX_CHOICES:
                        return result
    return result


def filename(key):
    kind, lang, ext = parse_key(key)
    return 'subtitle-' + kind + '-' + lang + '.' + ext


def valid_text(data, ext):
    if not data or len(data) > MAX_BYTES:
        return False
    try:
        text = data.decode('utf-8-sig')
    except UnicodeError:
        return False
    if '\x00' in text or not text.strip():
        return False
    if ext == 'vtt':
        return bool(re.match(r'WEBVTT(?:[ \t\r\n]|$)', text.lstrip()))
    if ext == 'srt':
        return bool(re.search(r'\d{1,2}:\d{2}:\d{2}[,.]\d{3}\s+-->\s+\d{1,2}:\d{2}:\d{2}[,.]\d{3}', text))
    if ext == 'ass':
        return '[script info]' in text.lower() and '[events]' in text.lower()
    if ext == 'ttml':
        return bool(re.search(r'<(?:[\w.-]+:)?tt(?:\s|>)', text)) and not re.search(r'<!DOCTYPE|<!ENTITY', text, re.I)
    return False


def fetch_sidecar(info, key, directory, cancelled, heartbeat, pace=None, opener=None):
    if not key:
        return None
    _, _, ext = parse_key(key)
    target = os.path.join(directory, filename(key))
    temp = target + '.part'
    if cancelled():
        raise RuntimeError('Загрузка отменена')
    if os.path.isfile(target) and not os.path.islink(target):
        with open(target, 'rb') as current:
            if valid_text(current.read(MAX_BYTES + 1), ext):
                return target
    track = choices(info).get(key)
    if track is None:
        raise ValueError('Выбранные субтитры недоступны')
    def check():
        if cancelled():
            raise RuntimeError('Загрузка отменена')
        heartbeat()
    try:
        check()
        if isinstance(track.get('data'), str) and track['data']:
            data = track['data'].encode('utf-8')
        else:
            headers = {'Accept-Encoding': 'identity'}
            for source in (info.get('http_headers'), track.get('http_headers')):
                if isinstance(source, dict):
                    for k, v in source.items():
                        if isinstance(k,str) and k.lower() in ('user-agent','referer','origin','accept-language') and isinstance(v,str) and '\r' not in v and '\n' not in v:
                            headers[k] = v
            request = Request(track['url'], headers=headers)
            client = opener or build_opener(NoRedirect())
            data = bytearray()
            with client.open(request, timeout=15) as response:
                if response.getcode() != 200 or not source_url(response.geturl()):
                    raise ValueError('Некорректный ответ сервера субтитров')
                length = response.headers.get('Content-Length')
                expected = int(length) if length and length.isdecimal() else None
                if expected is not None and expected > MAX_BYTES:
                    raise ValueError('Превышен размер файла субтитров')
                while True:
                    check()
                    started = time.monotonic()
                    chunk = response.read(16 * 1024)
                    if not chunk:
                        break
                    data.extend(chunk)
                    if len(data) > MAX_BYTES:
                        raise ValueError('Превышен размер файла субтитров')
                    if pace:
                        pace(len(chunk), time.monotonic() - started)
                if expected is not None and len(data) != expected:
                    raise IOError('Incomplete read: subtitles')
            data = bytes(data)
        check()
        if not valid_text(data, ext):
            raise ValueError('Некорректный формат файла субтитров')
        # Staged file stays private; never publish an incomplete response.
        if os.path.lexists(temp):
            os.unlink(temp)
        with open(temp, 'xb') as f:
            f.write(data)
        check()
        os.replace(temp, target)
        return target
    finally:
        if os.path.lexists(temp):
            os.unlink(temp)
