"""Explicit, resumable source formats; no conversion or speculative codec inference."""
import json
import re
import math
from urllib.parse import urlparse

VIDEO_EXT = frozenset('mp4 m4v mkv webm mov avi mpg mpeg ts mts m2ts flv f4v wmv asf 3gp 3g2 ogv vob'.split())
AUDIO_EXT = frozenset('mp3 aac m4a flac wav opus ogg oga alac wma aiff aif amr ac3 eac3 dts mka mp4 webm mkv 3gp 3g2 asf'.split())
NATIVE_PROTOCOLS = frozenset(('http', 'https', 'http_dash_segments'))


def safe_id(value):
    return isinstance(value, str) and bool(re.fullmatch(r'[A-Za-z0-9._-]{1,200}', value))


def codec(value):
    return value.lower() if isinstance(value, str) and value and len(value) <= 100 and re.fullmatch(r'[A-Za-z0-9._-]+', value) else ''


def native_selection(f):
    """Only explicit track metadata; unknown track layouts remain legacy-only."""
    ext = f.get('ext')
    if not isinstance(ext, str) or not safe_id(f.get('format_id')) or f.get('has_drm') or not f.get('url') or f.get('protocol') not in NATIVE_PROTOCOLS:
        return None
    v, a = codec(f.get('vcodec')), codec(f.get('acodec'))
    if not v or not a or v == a == 'none' or v == 'unknown' or a == 'unknown':
        return None
    kind = 'audio' if v == 'none' else 'video' if a == 'none' else 'av'
    if ext not in (AUDIO_EXT if kind == 'audio' else VIDEO_EXT):
        return None
    # Keep direct and muxed legacy MP4 A/V choices and identifiers unchanged.
    if ext == 'mp4' and kind == 'av':
        return None
    if ext == 'webm' and ((v != 'none' and not v.startswith(('vp8','vp9','vp08','vp09','av01','av1'))) or (a != 'none' and a not in ('opus','vorbis'))):
        return None
    return json.dumps([f['format_id'], None, ext, kind])


def hls_vod(info):
    """Offer the new path only for finite, recorded media reported by the extractor."""
    if isinstance(info.get('duration'), bool):
        return False
    try:
        duration = float(info.get('duration') or 0)
    except (ValueError, TypeError, OverflowError):
        return False
    return (not info.get('is_live') and info.get('live_status') in (None, 'not_live', 'was_live')
            and math.isfinite(duration) and duration > 0)


def hls_selection(f):
    """Separate identity for an HLS input remuxed locally to actual MP4/M4A.
    Do not enable external HLS, unknown codecs, or arbitrary container conversion.
    """
    if (f.get('protocol') != 'm3u8_native' or f.get('has_drm')
            or not safe_id(f.get('format_id')) or f.get('ext') not in ('mp4', 'm4a', 'ts')):
        return None
    try:
        url = urlparse(f.get('url') or '')
        if url.scheme not in ('http', 'https') or not url.hostname or url.username or url.password:
            return None
    except (TypeError, ValueError, AttributeError):
        return None
    v, a = codec(f.get('vcodec')), codec(f.get('acodec'))
    aac = a in ('aac', 'mp4a.40') or a.startswith('mp4a.40.')
    if v == 'none' and aac:
        ext, kind = 'm4a', 'audio'
    elif (v in ('avc', 'avc1', 'avc3', 'h264') or v.startswith(('avc1.', 'avc3.'))):
        if a == 'none':
            ext, kind = 'mp4', 'video'
        elif aac:
            ext, kind = 'mp4', 'av'
        else:
            return None
    else:
        return None
    return json.dumps([f['format_id'], None, ext, kind, 'hls-remux'])


def webm_pair_compatible(video, audio):
    """No codecs are converted. Only explicit, independently fetchable WebM tracks."""
    if not video or not audio or video.get('ext') != 'webm' or audio.get('ext') != 'webm':
        return False
    if not native_selection(video) or not native_selection(audio) or video['format_id'] == audio['format_id']:
        return False
    return (codec(video.get('vcodec')).startswith(('vp8', 'vp9', 'vp08', 'vp09'))
            and codec(video.get('acodec')) == 'none'
            and codec(audio.get('vcodec')) == 'none'
            and codec(audio.get('acodec')) in ('opus', 'vorbis'))


def parse_selection(value):
    key = json.loads(value)
    if not isinstance(key, list):
        raise ValueError('Некорректный формат')
    if len(key) == 2 and isinstance(key[0], str) and key[0] and (key[1] is None or isinstance(key[1], str) and key[1]):
        return key[0], key[1], 'mp4', 'av'
    if len(key) == 5:
        fid, audio, ext, kind, mode = key
        if (safe_id(fid) and audio is None and mode == 'hls-remux'
                and ((ext == 'mp4' and kind in ('av', 'video')) or (ext == 'm4a' and kind == 'audio'))):
            return fid, None, ext, kind
    if len(key) == 4:
        fid, audio, ext, kind = key
        if safe_id(fid) and safe_id(audio) and fid != audio and ext == 'webm' and kind == 'av':
            return fid, audio, ext, kind
        if safe_id(fid) and audio is None and isinstance(ext, str) and isinstance(kind, str) and kind in ('av','audio','video') and ext in (AUDIO_EXT if kind == 'audio' else VIDEO_EXT) and not (ext == 'mp4' and kind == 'av'):
            return fid, None, ext, kind
    raise ValueError('Некорректный формат')
