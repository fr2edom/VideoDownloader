"""Recognize single public video URL shapes without contacting a provider.

Keep new source shapes aligned with SearchDiagnostics.java via the shared vectors.
Recognition is not a promise of availability or extractor success.
"""
import re
from urllib.parse import urlsplit, urlunsplit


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
        ('tiktok', ('tiktok.com', 'www.tiktok.com', 'm.tiktok.com', 'vm.tiktok.com', 'vt.tiktok.com')),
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
    if kind == 'tiktok':
        route = tiktok_route(host, path)
        return '' if route in ('video', 'share') else 'collection' if route == 'collection' else 'unsupported'
    if kind == 'dailymotion':
        if host == 'dai.ly':
            return '' if re.fullmatch(r'/[A-Za-z0-9]+/?', path) else 'unsupported'
        if re.fullmatch(r'/(?:embed/)?video/[A-Za-z0-9]+(?:_[^/]+)?/?', path):
            return ''
        if re.match(r'^/(?:playlist|user|channel)(?:/|$)', path):
            return 'collection'
        return 'unsupported'
    return ''


def tiktok_route(host, path):
    """Single videos and short links supported by the pinned TikTok extractors."""
    if host in ('vm.tiktok.com', 'vt.tiktok.com'):
        return 'share' if re.fullmatch(r'/[A-Za-z0-9_]+/?', path) else 'other'
    if host in ('tiktok.com', 'www.tiktok.com') and re.fullmatch(r'/t/[A-Za-z0-9_]+/?', path):
        return 'share'
    if re.fullmatch(r'/(?:@[A-Za-z0-9_.-]+/video|share/video|embed)/[0-9]+/?', path):
        return 'video'
    if re.fullmatch(r'/@[A-Za-z0-9_.-]+/?', path) or re.match(r'^/(?:@[A-Za-z0-9_.-]+/collection|tag|music|sticker|discover)(?:/|$)', path):
        return 'collection'
    return 'other'


def tiktok_video_url(url):
    """Validate a direct TikTok video destination and canonicalize only its host."""
    if preflight(url):
        return ''
    p = urlsplit(url)
    if source(p.hostname) != 'tiktok' or tiktok_route(p.hostname, p.path) != 'video':
        return ''
    return urlunsplit(p._replace(netloc='www.tiktok.com'))


def operation_preflight(url):
    """Recognize deferred sources without contacting the network."""
    reason = preflight(url)
    if reason == 'invalid':
        return reason
    provider = source(urlsplit(url).hostname)
    if provider == 'youtube':
        return 'source_deferred'
    if provider == 'dailymotion':
        return 'source_removed'
    return reason


BLOCKED = ("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com",
           "ytimg.com", "dailymotion.com", "dai.ly", "dmcdn.net")
HOST = re.compile(r"(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}", re.I)


def direct_link(url):
    try:
        if (not isinstance(url, str) or len(url)>4096 or
                any(ord(c)<33 or ord(c)>126 or c in '\\\\<>"{}|^`' for c in url) or re.search(r"%(?![0-9A-Fa-f]{2})",url)):
            return False
        p = urlsplit(url)
        h = p.hostname or ""
        return (p.scheme.lower()=="https" and p.port in (None,443)
                and p.username is None and p.password is None and not p.fragment
                and "#" not in url and len(h)<=253 and HOST.fullmatch(h) is not None
                and source(h)=="other" and not any(h==x or h.endswith("."+x) for x in BLOCKED)
                and not any(h==x or h.endswith("."+x) or h.startswith(x+".") or ("."+x+".") in h
                            for x in ("vk.ru","vk.com","vkvideo.ru","ok.ru","rutube.ru","vimeo.com","tiktok.com", *BLOCKED))
                and h.rsplit(".",1)[-1] not in ("local","localhost","internal","onion","invalid","test","example","home")
                and _direct_path(p.path))
    except ValueError:
        return False



def _direct_path(path):
    leaf = path.rstrip("/").rsplit("/",1)[-1].lower()
    return path.lower().endswith(".mp4") or bool(leaf and "." not in leaf and "%2e" not in leaf)
