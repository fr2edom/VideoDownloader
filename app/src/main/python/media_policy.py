"""Explicit, resumable source formats; no conversion or speculative codec inference."""
import json
import re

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
    if len(key) == 4:
        fid, audio, ext, kind = key
        if safe_id(fid) and safe_id(audio) and fid != audio and ext == 'webm' and kind == 'av':
            return fid, audio, ext, kind
        if safe_id(fid) and audio is None and isinstance(ext, str) and isinstance(kind, str) and kind in ('av','audio','video') and ext in (AUDIO_EXT if kind == 'audio' else VIDEO_EXT) and not (ext == 'mp4' and kind == 'av'):
            return fid, None, ext, kind
    raise ValueError('Некорректный формат')
