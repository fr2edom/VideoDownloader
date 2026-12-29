"""Size metadata and bounded, header-only direct-file probes. No media bytes are read."""
import math
from media_policy import native_selection
import time
from urllib.error import HTTPError
from urllib.parse import urlparse
from urllib.request import Request, HTTPRedirectHandler, build_opener

MAX_BYTES = (1 << 63) - 1
UNKNOWN = (0, 'unknown')


def positive(value):
    if isinstance(value, bool):
        return 0
    try:
        n = float(value)
        return n if math.isfinite(n) and n > 0 else 0
    except (ValueError, TypeError, OverflowError):
        return 0


def byte_count(value):
    if isinstance(value, bool):
        return 0
    try:
        # Preserve integral filesize/Content-Length metadata without float rounding.
        n = int(value)
        return n if 0 < n <= MAX_BYTES else 0
    except (ValueError, TypeError, OverflowError):
        return 0


def stream_size_info(item, duration=None):
    if not item:
        return UNKNOWN
    exact = byte_count(item.get('filesize'))
    if exact:
        return exact, 'exact'
    approximate = byte_count(item.get('filesize_approx'))
    if approximate:
        return approximate, 'estimate'
    seconds = positive(item.get('duration')) or positive(duration)
    bitrate = positive(item.get('tbr'))
    if not bitrate:
        video, audio = item.get('vcodec'), item.get('acodec')
        video_rate, audio_rate = positive(item.get('vbr')), positive(item.get('abr'))
        if video == 'none' and audio not in (None, 'none'):
            bitrate = audio_rate
        elif audio == 'none' and video not in (None, 'none'):
            bitrate = video_rate
        elif video not in (None, 'none') and audio not in (None, 'none') and video_rate and audio_rate:
            bitrate = video_rate + audio_rate
    estimate = byte_count(round(seconds * bitrate * 1000 / 8)) if seconds and bitrate and math.isfinite(seconds * bitrate * 1000 / 8) else 0
    return (estimate, 'estimate') if estimate else UNKNOWN


def combined_size(video, audio=None, duration=None):
    v, vk = stream_size_info(video, duration)
    if audio is None:
        return v, vk
    a, _ = stream_size_info(audio, duration)
    # Combined output is an estimate even when both input lengths are exact:
    # the MP4 container changes during muxing.
    return (v + a, 'estimate') if v and a and v + a <= MAX_BYTES else UNKNOWN


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        # urllib may turn redirected HEAD into GET; never follow redirects here.
        return None


def head_size(item, timeout, opener=None):
    if item.get('has_drm') or (item.get('ext') not in ('mp4', 'm4a') and native_selection(item) is None) or item.get('protocol') not in ('http', 'https'):
        return 0
    url = item.get('url') or ''
    try:
        parsed = urlparse(url)
        if parsed.scheme != 'https' or not parsed.hostname or parsed.username or parsed.password:
            return 0
        # The source extractor supplies direct HTTPS CDN URLs. No cookies,
        # authorization, redirects, range requests or media GETs are sent here.
        if parsed.hostname == 'localhost' or parsed.hostname.endswith(('.localhost', '.local')):
            return 0
        import ipaddress
        try:
            ipaddress.ip_address(parsed.hostname)
            return 0
        except ValueError:
            pass
        headers = {'Accept-Encoding': 'identity'}
        for key, value in (item.get('http_headers') or {}).items():
            if str(key).lower() in ('user-agent', 'referer', 'origin') and isinstance(value, str) and '\r' not in value and '\n' not in value:
                headers[key] = value
        request = Request(url, headers=headers, method='HEAD')
        client = opener or build_opener(NoRedirect())
        with client.open(request, timeout=timeout) as response:
            if response.getcode() != 200 or response.headers.get('Content-Encoding', 'identity').lower() not in ('', 'identity'):
                return 0
            media_type = response.headers.get('Content-Type', '').split(';', 1)[0].strip().lower()
            if not (media_type.startswith(('video/', 'audio/')) or media_type == 'application/octet-stream'):
                return 0
            return byte_count(response.headers.get('Content-Length'))
    except HTTPError as error:
        error.close()
        return 0
    except (OSError, ValueError, TypeError, AttributeError):
        return 0


def enrich_direct_sizes(info, format_ids, cancelled, limit=6, budget=4.0, probe=head_size, clock=time.monotonic):
    # Only for already-selected compatible alternatives, and only if metadata
    # cannot give a reliable estimate. Search remains usable on probe failure.
    by_id = {f.get('format_id'): f for f in info.get('formats', [])}
    deadline = clock() + budget
    seen = set()
    for fid in format_ids:
        if cancelled() or limit <= 0 or clock() >= deadline:
            return
        if not fid or fid in seen:
            continue
        seen.add(fid)
        f = by_id.get(fid)
        if not f or f.get('has_drm') or f.get('protocol') not in ('http', 'https') or (f.get('ext') not in ('mp4', 'm4a') and native_selection(f) is None) or stream_size_info(f, info.get('duration'))[0]:
            continue
        limit -= 1
        try:
            size = byte_count(probe(f, min(1.5, max(0.1, deadline - clock()))))
        except Exception:
            size = 0
        if size:
            f['filesize'] = size
