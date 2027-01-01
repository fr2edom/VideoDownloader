"""Recognize single public video URL shapes without contacting a provider.

Keep new source shapes aligned with SearchDiagnostics.java via the shared vectors.
Recognition is not a promise of availability or extractor success.
"""
import re
from urllib.parse import urlsplit


def source(host):
    host = (host or '').lower()
    for name, domains in (
        ('vk', ('vk.ru', 'vk.com', 'vkvideo.ru')),
        ('ok', ('ok.ru',)), ('rutube', ('rutube.ru',)),
    ):
        if any(host == d or host.endswith('.' + d) for d in domains):
            return name
    for name, hosts in (
        ('youtube', ('youtube.com', 'www.youtube.com', 'm.youtube.com', 'youtu.be')),
        ('vimeo', ('vimeo.com', 'www.vimeo.com', 'player.vimeo.com')),
        ('dailymotion', ('dailymotion.com', 'www.dailymotion.com', 'm.dailymotion.com', 'dai.ly')),
    ):
        if host in hosts:
            return name
    return 'other'


def preflight(url):
    """Return a bounded rejection reason or empty string; legacy routes are unchanged."""
    try:
        # URL parser otherwise strips some controls from the original address.
        if not isinstance(url, str) or any(c.isspace() or ord(c) < 32 for c in url):
            return 'invalid'
        p = urlsplit(url)
        if p.scheme.lower() != 'https' or p.username is not None or p.password is not None or p.port not in (None, 443):
            return 'invalid'
        host = p.hostname or ''
        kind = source(host)
        if kind == 'other':
            return 'invalid'
    except ValueError:
        return 'invalid'
    path = p.path
    if kind == 'youtube':
        if host == 'youtu.be':
            return '' if re.fullmatch(r'/[A-Za-z0-9_-]{11}/?', path) else 'unsupported'
        if path in ('/watch', '/watch/'):
            ids = [part[2:] for part in p.query.split('&') if part.startswith('v=')]
            return '' if len(ids) == 1 and re.fullmatch(r'[A-Za-z0-9_-]{11}', ids[0]) else 'unsupported'
        if re.fullmatch(r'/(?:shorts|embed)/[A-Za-z0-9_-]{11}/?', path):
            return ''
        if re.match(r'^/(?:playlist|channel|user|c|@[^/]+)(?:/|$)', path):
            return 'collection'
        return 'unsupported'
    if kind == 'vimeo':
        if host == 'player.vimeo.com':
            return '' if re.fullmatch(r'/video/[0-9]+/?', path) else 'unsupported'
        if re.fullmatch(r'/[0-9]+/?', path):
            return ''
        if re.match(r'^/(?:channels|showcase|album|groups|user[0-9]+)(?:/|$)', path):
            return 'collection'
        return 'unsupported'
    if kind == 'dailymotion':
        if host == 'dai.ly':
            return '' if re.fullmatch(r'/[A-Za-z0-9]+/?', path) else 'unsupported'
        if re.fullmatch(r'/(?:embed/)?video/[A-Za-z0-9]+(?:_[^/]+)?/?', path):
            return ''
        if re.match(r'^/(?:playlist|user|channel)(?:/|$)', path):
            return 'collection'
        return 'unsupported'
    return ''


def operation_preflight(url):
    """Recognize deferred sources without contacting the network."""
    reason = preflight(url)
    if reason != 'invalid' and source(urlsplit(url).hostname) == 'youtube':
        return 'source_deferred'
    return reason
