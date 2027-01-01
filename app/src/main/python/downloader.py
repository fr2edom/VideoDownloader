import json, os, traceback, time, sys, re, copy, html
from urllib.request import Request, urlopen
from urllib.parse import parse_qs, parse_qsl, urlencode
from yt_dlp.version import __version__
from urllib.parse import urlparse, urlunparse
import yt_dlp
from contextlib import nullcontext
from live_rate import LiveRate, native_rate_scope
from recovery import classify, search_failure
from search_policy import SearchBudget, SearchRejected, reject_collection
from size_policy import stream_size_info, combined_size, enrich_direct_sizes, positive
from media_policy import native_selection, parse_selection, codec, webm_pair_compatible, hls_selection, hls_vod
from subtitle_policy import choices as subtitle_choices, fetch_sidecar

from source_policy import preflight as source_preflight, operation_preflight, source as source_name, tiktok_video_url
from youtube_policy import is_youtube, canonical_url, runtime_options, YouTubeDiagnostics

def validate(url):
    reason = source_preflight(url)
    if reason == 'invalid':
        raise ValueError('Нужна HTTPS-ссылка на поддерживаемую видеоплощадку')
    if reason:
        raise SearchRejected(reason)

def normalize(url):
    validate(url)
    if is_youtube(url):
        return canonical_url(url)
    p = urlparse(url)
    if source_name(p.hostname) == "tiktok":
        direct = tiktok_video_url(url)
        if direct:
            return direct
        return urlunparse(p._replace(netloc="www.tiktok.com")) if p.hostname == "tiktok.com" else url
    if p.hostname == "vk.ru":
        p = p._replace(netloc="vk.com")
        url = urlunparse(p)
    # Detach only an unambiguous single-video reference from a feed/group wrapper.
    # Preserve all other query parameters; do not strip access hashes or list tokens.
    if p.hostname in ('vk.com','m.vk.com','vkvideo.ru') and re.fullmatch(r'/(?:feed|videos-?\d+)/?', p.path):
        pairs = parse_qsl(p.query, keep_blank_values=True)
        refs = [value for key,value in pairs if key == 'z']
        if len(refs)==1 and re.fullmatch(r'(?:video|clip)-?\d+_\d+', refs[0]):
            return urlunparse(p._replace(path='/'+refs[0],query=urlencode([(k,v) for k,v in pairs if k!='z'])))
    if p.hostname in ('ok.ru', 'm.ok.ru', 'www.ok.ru'):
        match = re.fullmatch(r'/video(?:embed)?/(\d+)/?', p.path)
        if match:
            return 'https://ok.ru/video/' + match.group(1)
    return url

def diagnostic():
    return "yt-dlp " + __version__ + "\n" + traceback.format_exc()

def check_cancelled(callback):
    if callback is not None and callback.cancelled():
        raise RuntimeError('Загрузка отменена')


def cancel_sleep(seconds, callback=None):
    """Sleep in bounded intervals so a pause cancels retry backoff."""
    remaining = max(0.0, float(seconds))
    while remaining > 0:
        check_cancelled(callback)
        step = min(0.25, remaining)
        time.sleep(step)
        remaining -= step
    check_cancelled(callback)


def notify_retry(callback):
    if callback is not None:
        callback.retry()


def options(callback=None, rate_limit=0, retry_limit=10, url=None, diagnostics=None):
    def retry_delay(n):
        delay = min(30, 2 ** min(n, 5))
        if callback is None:
            return delay
        cancel_sleep(delay, callback)
        notify_retry(callback)
        return 0
    retry_limit = max(0, min(20, int(retry_limit)))
    rate_limit = max(0, min(100 * 1024 * 1024, int(rate_limit)))
    opts = {'quiet': True, 'noplaylist': True, 'socket_timeout': 30,
            'retries': retry_limit, 'fragment_retries': retry_limit, 'extractor_retries': 0,
            'continuedl': True, 'nopart': False, 'cachedir': False,
            'retry_sleep_functions': {'http': retry_delay, 'fragment': retry_delay}}
    if rate_limit:
        opts['ratelimit'] = rate_limit
    if is_youtube(url):
        opts.update(runtime_options(callback))
        if diagnostics is not None:
            opts['logger'] = diagnostics
    return opts

class SearchYoutubeDL(yt_dlp.YoutubeDL):
    def process_ie_result(self, ie_result, *args, **kwargs):
        # Also catches collections returned through a redirect/transparent URL.
        reject_collection(ie_result)
        return super().process_ie_result(ie_result, *args, **kwargs)


class TikTokYoutubeDL(SearchYoutubeDL):
    """Keep redirects from TikTok share links on individual TikTok videos."""
    def process_ie_result(self, ie_result, *args, **kwargs):
        reject_collection(ie_result)
        if isinstance(ie_result, dict) and ie_result.get('_type') in ('url', 'url_transparent'):
            target = ie_result.get('url')
            direct = tiktok_video_url(target)
            if not direct:
                raise SearchRejected('collection' if source_preflight(target) == 'collection' else 'unsupported')
            ie_result = {**ie_result, 'url': direct, 'ie_key': 'TikTok'}
        if isinstance(ie_result, dict) and ie_result.get('is_live'):
            raise SearchRejected('unsupported')
        return super().process_ie_result(ie_result, *args, **kwargs)


def extract_one(url, callback=None, budget=None):
    tiktok = source_name(urlparse(url).hostname) == 'tiktok'
    if budget is not None:
        while True:
            budget.begin()
            try:
                opts = options(callback, retry_limit=0, url=url, diagnostics=getattr(budget, 'youtube_diagnostics', None))
                opts.update(socket_timeout=budget.timeout(), playlistend=1, extractor_retries=0)
                with (TikTokYoutubeDL if tiktok else SearchYoutubeDL)(opts) as y:
                    result = y.extract_info(url, download=False)
                budget.check()
                reject_collection(result)
                return result
            except Exception as e:
                reason = search_failure(e)
                diagnostics = getattr(budget, 'youtube_diagnostics', None)
                if diagnostics is not None:
                    reason = diagnostics.resolve(e, reason)
                if not budget.retry(reason):
                    raise
                cancel_sleep(min(2, budget.attempts), callback)
                notify_retry(callback)
    # Download preparation retains its established retry and timeout policy.
    for attempt in range(6):
        if callback and callback.cancelled(): raise RuntimeError('Загрузка отменена')
        if callback: callback.attempt(attempt + 1)
        try:
            with (TikTokYoutubeDL if tiktok else yt_dlp.YoutubeDL)(options(callback, url=url)) as y:
                result = y.extract_info(url, download=False)
        except Exception as e:
            check_cancelled(callback)
            msg = str(e).lower()
            if attempt == 5 or not any(x in msg for x in ('incompleteread', 'incomplete read', 'timed out', 'timeout', 'connection reset', 'remote end closed', 'temporary failure', 'no address associated', 'name resolution', 'connection aborted', 'connection refused', 'network is unreachable', 'broken pipe', 'unexpected eof')):
                raise
            cancel_sleep((2, 4, 8, 15, 30)[attempt], callback)
            notify_retry(callback)
        else:
            check_cancelled(callback)
            return result

def clip_movie_id(page, clip_id):
    page = html.unescape(page).replace(r'\"', '"')
    pattern = r'"id"\s*:\s*"?' + re.escape(clip_id) + r'"?\s*,\s*"movieId"\s*:\s*"?(\d+)"?'
    ids = set(re.findall(pattern, page))
    if len(ids) != 1:
        raise ValueError('OK Клип: не найден однозначный movieId для клипа ' + clip_id)
    return ids.pop()

def resolve_ok_clip(url, callback=None, budget=None):
    p = urlparse(url)
    if p.hostname not in ('ok.ru', 'm.ok.ru', 'www.ok.ru'):
        return url
    match = re.fullmatch(r'/clip/(-?\d+)/(\d+)/?', p.path)
    q = parse_qs(p.query)
    if match:
        owner, clip = match.groups()
    elif p.path.rstrip('/') in ('/clip', '/clips', '') and re.fullmatch(r'-?\d+', q.get('owner_id', [''])[0]) and re.fullmatch(r'\d+', q.get('clip_id', [''])[0]):
        owner, clip = q['owner_id'][0], q['clip_id'][0]
    else:
        return url
    canonical = 'https://ok.ru/clip/' + owner + '/' + clip
    for attempt in range(6 if budget is None else 3):
        if budget is not None:
            budget.begin()
        else:
            if callback and callback.cancelled(): raise RuntimeError('Загрузка отменена')
            if callback: callback.attempt(attempt + 1)
        try:
            req = Request(canonical, headers={'User-Agent':'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36', 'Accept-Language':'ru-RU,ru;q=0.9'})
            with urlopen(req, timeout=30 if budget is None else budget.timeout()) as response:
                final = urlparse(response.geturl())
                if final.scheme != 'https' or final.hostname not in ('ok.ru','m.ok.ru','www.ok.ru'):
                    raise ValueError('OK Клип: неожиданный адрес перенаправления')
                raw = response.read(12*1024*1024+1)
                if len(raw)>12*1024*1024: raise ValueError('OK Клип: слишком большая страница')
            check_cancelled(callback)
            movie = clip_movie_id(raw.decode('utf-8', errors='replace'), clip)
            return 'https://ok.ru/video/' + movie
        except OSError as e:
            check_cancelled(callback)
            if budget is not None:
                if not budget.retry(search_failure(e)):
                    raise
                cancel_sleep(min(2, budget.attempts), callback)
            else:
                if attempt == 5: raise RuntimeError('OK Клип: ошибка получения HTML: '+str(e)) from e
                cancel_sleep((2, 4, 8, 15, 30)[attempt], callback)
            notify_retry(callback)

def extract(url, callback=None, budget=None):
    original = url
    url = resolve_ok_clip(url, callback, budget)
    try:
        return extract_one(url, callback, budget)
    except Exception as e:
        match = re.fullmatch(r'https://ok\.ru/video/(\d+)', url)
        msg = str(e).lower()
        if not match or (budget is not None and not budget.can_attempt()) or (callback and callback.cancelled()) or not any(x in msg for x in ('unable to extract player', 'unsupported url', 'incomplete read', 'incompleteread', 'timeout', 'timed out')):
            raise
        try:
            notify_retry(callback)
            return extract_one('https://ok.ru/videoembed/' + match.group(1), callback, budget)
        except Exception as fallback:
            if original != url:
                raise RuntimeError('OK Клип: '+original+' -> '+url+'; '+str(fallback)) from fallback
            raise

def versions():
    return 'Python ' + sys.version.split()[0] + ' · yt-dlp ' + __version__

def format_size(value):
    units = ('Б', 'КБ', 'МБ', 'ГБ', 'ТБ', 'ПБ', 'ЭБ')
    value = max(0, float(value))
    index = 0
    while value >= 1024 and index < len(units) - 1:
        value /= 1024
        index += 1
    if index and index < len(units) - 1 and round(value, 2) >= 1024:
        value /= 1024
        index += 1
    return (('%.2f' if index else '%.0f') % value) + ' ' + units[index]


def legacy_formats(info):
    fs = [f for f in info.get('formats', []) if not f.get('has_drm') and f.get('url')]
    audio = [f for f in fs if f.get('vcodec') == 'none' and str(f.get('acodec','')).startswith(('mp4a','aac')) and f.get('ext') in ('m4a','mp4')]
    audio.sort(key=lambda f:f.get('abr') or f.get('tbr') or 0, reverse=True)
    result = []
    is_ok = str(info.get('extractor_key') or info.get('extractor') or '').lower() == 'odnoklassniki'
    is_vk = str(info.get('extractor_key') or info.get('extractor') or '').lower() == 'vk'
    for f in fs:
        if f.get('ext') != 'mp4' or f.get('vcodec') == 'none': continue
        unknown_direct = ((is_ok or (is_vk and re.fullmatch(r'url\d+', str(f.get('format_id', ''))))) and f.get('protocol') in ('http','https')
                      and f.get('vcodec') is None and f.get('acodec') is None)
        if f.get('vcodec') is None and not unknown_direct: continue
        a = None
        if not unknown_direct and f.get('acodec') in (None,'none'):
            if not audio or not str(f.get('vcodec')).startswith(('avc','h264','hev','hvc')): continue
            a = audio[0]
        key = json.dumps([f['format_id'], a['format_id'] if a else None])
        size, kind = combined_size(f, a, info.get('duration'))
        names = {'mobile':'Мобильное','lowest':'Минимальное','low':'Низкое','sd':'SD','hd':'HD','full':'Full HD','quad':'QHD','ultra':'Ultra HD'}
        resolution = (str(f['width'])+' × '+str(f['height'])) if f.get('width') and f.get('height') else str(f['height'])+'p' if f.get('height') else names.get(f['format_id'],f['format_id'])
        label = resolution+' · MP4'+(' · проверка дорожек' if unknown_direct else ' · объединение' if a else '')
        label += ' · ' + (('≈ ' if kind != 'exact' else '') + format_size(size) if size else 'Размер неизвестен')
        result.append((key,label,f.get('height') or 0,f.get('tbr') or 0))
    if is_ok:
        order = {'mobile':1,'lowest':2,'low':3,'sd':4,'hd':5,'full':6,'quad':7,'ultra':8}
        return sorted(result,key=lambda x:(order.get(json.loads(x[0])[0],0),x[2],x[3]),reverse=True)
    return sorted(result,key=lambda x:(x[2],x[3]),reverse=True)

def formats(info):
    result = legacy_formats(info)
    # Live sources retain the existing policy; do not introduce new
    # unbounded recordings through a native-only choice.
    if info.get('is_live') or info.get('live_status') == 'is_live':
        return result
    groups = {'av': [], 'video': [], 'audio': []}
    seen = set()
    from collections import Counter
    counts = Counter(f.get("format_id") for f in info.get("formats", []) if isinstance(f.get("format_id"), str))
    can_remux_hls = hls_vod(info)
    for f in info.get('formats', []):
        key = native_selection(f) or (hls_selection(f) if can_remux_hls else None)
        if key is None or key in seen or counts[f["format_id"]] != 1:
            continue
        seen.add(key)
        _, _, ext, kind = parse_selection(key)
        height = positive(f.get('height'))
        width = positive(f.get('width'))
        rate = positive(f.get('tbr')) or positive(f.get('abr')) or positive(f.get('vbr'))
        resolution = (str(int(width))+' × '+str(int(height))) if width and height else str(int(height))+'p' if height else 'Видео'
        label = ('Только звук' if kind == 'audio' else resolution) + ' · ' + ext.upper()
        if len(json.loads(key)) == 5:
            label += ' · HLS · без перекодирования'
        if kind == 'video':
            label += ' · Без звука'
        for c in (codec(f.get('vcodec')), codec(f.get('acodec'))):
            if c != 'none':
                label += ' · ' + c
        if rate:
            label += ' · '+str(round(rate))+' кбит/с'
        size, size_kind = combined_size(f, None, info.get('duration'))
        if size and len(json.loads(key)) == 5:
            size_kind = 'estimate'
        label += ' · ' + (('≈ ' if size_kind != 'exact' else '') + format_size(size) if size else 'Размер неизвестен')
        groups[kind].append((key, label, height, rate))
    # Each compatible video gets one best explicit audio representation.
    # An already queued pair remains selectable by its exact IDs on resume.
    candidates = [f for f in info.get('formats', []) if isinstance(f.get('format_id'), str)
                  and counts[f['format_id']] == 1 and f.get('ext') == 'webm'
                  and native_selection(f)]
    audios = sorted((f for f in candidates if codec(f.get('vcodec')) == 'none'),
                    key=lambda f: (positive(f.get('abr')) or positive(f.get('tbr')), f['format_id']), reverse=True)
    for v in candidates:
        if codec(v.get('acodec')) != 'none':
            continue
        a = next((f for f in audios if webm_pair_compatible(v, f)), None)
        if a is None:
            continue
        key = json.dumps([v['format_id'], a['format_id'], 'webm', 'av'])
        height, width = positive(v.get('height')), positive(v.get('width'))
        rate = (positive(v.get('vbr')) or positive(v.get('tbr'))) + (positive(a.get('abr')) or positive(a.get('tbr')))
        resolution = (str(int(width))+' × '+str(int(height))) if width and height else str(int(height))+'p' if height else 'Видео'
        label = resolution+' · WEBM · Видео + звук · '+codec(v.get('vcodec'))+' · '+codec(a.get('acodec'))
        if rate:
            label += ' · '+str(round(rate))+' кбит/с'
        size, size_kind = combined_size(v, a, info.get('duration'))
        label += ' · '+(('≈ ' if size_kind != 'exact' else '')+format_size(size) if size else 'Размер неизвестен')
        groups['av'].append((key, label, height, rate))
    for kind in ('av', 'video', 'audio'):
        result.extend(sorted(groups[kind], key=lambda x:(x[2], x[3]), reverse=True))
    return result


def find_format(info, fid):
    return next((f for f in info.get('formats', []) if fid and f.get('format_id') == fid), None)


def stream_size(info, fid):
    return stream_size_info(find_format(info, fid), info.get('duration'))[0]


def selected_size_info(info, fmt):
    v, a, _, _ = parse_selection(fmt)
    video, audio = find_format(info, v), find_format(info, a)
    if not video or (a and not audio):
        return 0, 'unknown'
    size, kind = combined_size(video, audio, info.get('duration'))
    return size, ('estimate' if size and len(json.loads(fmt)) == 5 else kind)


def selected_size(info, fmt):
    return selected_size_info(info, fmt)[0]


def _inspect(url, callback=None, size_probe_limit=6, diagnostics=None):
    url = normalize(url)
    budget = SearchBudget(callback, youtube=is_youtube(url))
    budget.youtube_diagnostics = diagnostics
    info = extract(url, callback, budget)
    budget.check()
    reject_collection(info)
    if not isinstance(info, dict):
        raise SearchRejected('extractor_metadata')
    raw = info.get('formats') or []
    if not isinstance(raw, list) or any(not isinstance(f, dict) for f in raw):
        raise SearchRejected('extractor_metadata')
    if not raw:
        raise SearchRejected('no_formats')
    fs = formats(info)
    if not fs:
        raise SearchRejected('protected' if all(f.get('has_drm') for f in raw) else 'incompatible_formats')
    if size_probe_limit:
        # A package automatically chooses the highest quality; do not spend
        # extra probe time on its other alternatives.
        candidates = fs[:1] if size_probe_limit==1 else fs
        enrich_direct_sizes(info, [fid for f in candidates for fid in json.loads(f[0])[:2]],
                            lambda: bool(callback and callback.cancelled()), limit=min(6, max(0, int(size_probe_limit))))
        budget.check()
        fs = formats(info)
    result=[]
    for f in fs:
        size, kind = selected_size_info(info, f[0])
        _, _, ext, media_kind = parse_selection(f[0])
        result.append({'id':f[0],'label':f[1],'size':size,'sizeKind':kind,'extension':ext,'kind':media_kind,'native':len(json.loads(f[0])) != 2})
    return json.dumps({'videoId':str(info.get('extractor_key') or info.get('extractor') or '') + ':' + str(info['id']) if info.get('id') else '', 'title':info.get('title','Видео'),'duration':info.get('duration') or 0,'thumbnail':info.get('thumbnail') or '', 'formats':result, 'subtitles':list(subtitle_choices(info))},ensure_ascii=False)

def _download(url, fmt, directory, callback, rate_limit=0, retry_limit=10, live_rate=False, subtitle=''):
    url = normalize(url)
    info = extract(url, callback)
    check_cancelled(callback)
    video,audio,extension,media_kind=parse_selection(fmt)
    webm_pair = extension == 'webm' and audio is not None
    hls_remux = len(json.loads(fmt)) == 5
    if webm_pair:
        # Exact identity, including on resume if the preferred audio changed.
        videos = [f for f in info.get('formats', []) if f.get('format_id') == video]
        audios = [f for f in info.get('formats', []) if f.get('format_id') == audio]
        if (info.get('is_live') or info.get('live_status') == 'is_live' or len(videos) != 1
                or len(audios) != 1 or not webm_pair_compatible(videos[0], audios[0])):
            raise ValueError('Выбранная пара WebM недоступна или несовместима')
    elif fmt not in [f[0] for f in formats(info)]:
        raise ValueError('Формат недоступен')
    callback.configure(bool(audio),stream_size(info,video),stream_size(info,audio))
    def finish(path):
        if subtitle:
            callback.subtitlePhase()
            try:
                pace = LiveRate(callback).pace if live_rate else None
                fetch_sidecar(info, subtitle, directory, callback.cancelled, callback.subtitleHeartbeat, pace)
                check_cancelled(callback)
            except Exception as e:
                if not callback.cancelled() and classify(e) != 'transient':
                    callback.subtitleFailure()
                raise
        return path
    def fetch(fid, stage, template):
        selected = next(f for f in info['formats'] if f['format_id'] == fid)
        host = urlparse(selected['url']).hostname or 'unknown'
        def hook(d):
            if callback.cancelled(): raise RuntimeError('Загрузка отменена')
            if d['status']=='downloading':
                total=d.get('total_bytes') or d.get('total_bytes_estimate') or 0
                fraction=min(1,d.get('downloaded_bytes',0)/total) if total else 0
                n=int((stage+fraction)*45) if audio else int(fraction*100)
                callback.report(n, float(d.get('speed') or 0), int(d.get('eta') if d.get('eta') is not None else -1), int(d.get('downloaded_bytes') or 0), int(total), 'Звук' if stage == 1 or media_kind == 'audio' else 'Видео')
        # HLS manifest requests can fail before yt-dlp's fragment retries start.
        # Retry the same selected representation and output template; do not
        # substitute formats/CDNs or delete existing partial files.
        for attempt in range(3):
            if callback.cancelled():
                raise RuntimeError('Загрузка отменена')
            try:
                callback.beginStream(stage)
                opts = {**options(callback,rate_limit,retry_limit,url=url),'format':fid,'outtmpl':os.path.join(directory,template),'restrictfilenames':False,'progress_hooks':[hook]}
                if live_rate:
                    # Native HTTP/HLS/DASH use the per-block hook. Keep a bounded
                    # block size and one fragment worker; retain the initial
                    # static rate as fallback for non-native downloaders.
                    opts.update(buffersize=64*1024, noresizebuffer=True, concurrent_fragment_downloads=1, hls_prefer_native=True)
                if hls_remux:
                    # No ffmpeg fixup and no silently missing fragments on this path.
                    opts.update(hls_prefer_native=True, skip_unavailable_fragments=False, fixup='never', concurrent_fragment_downloads=1)
                scope = native_rate_scope(LiveRate(callback)) if live_rate else nullcontext()
                with scope, yt_dlp.YoutubeDL(opts) as y:
                    source=copy.deepcopy(info)
                    if len(json.loads(fmt)) != 2:
                        source['formats']=[copy.deepcopy(selected)]
                    result=y.process_ie_result(source, download=True)
                    if callback.cancelled():
                        raise RuntimeError('Загрузка отменена')
                    filename = y.prepare_filename(result)
                    if os.path.isfile(filename):
                        callback.streamFinished(stage, os.path.getsize(filename))
                    return filename
            except Exception as e:
                if callback.cancelled():
                    raise RuntimeError('Загрузка отменена') from e
                msg = str(e).lower()
                permanent = any(x in msg for x in ('certificate verify failed', 'certificate_verify_failed', 'certificate verification', 'hostname mismatch', 'self-signed certificate', 'http error 403', 'http error 401', 'http error 404', 'forbidden', 'unauthorized', 'drm', 'загрузка отменена'))
                transient = any(x in msg for x in ('timed out', 'timeout', 'connection reset', 'remote end closed', 'temporary failure', 'connection aborted', 'connection refused', 'network is unreachable', 'broken pipe', 'unexpected eof', 'incomplete read', 'incompleteread'))
                if attempt == 2 or permanent or not transient:
                    raise RuntimeError('CDN (из списка форматов): '+host+'; '+str(e)) from e
                # Short polling keeps cancellation responsive during backoff.
                cancel_sleep((2, 5)[attempt], callback)
                notify_retry(callback)
    if hls_remux:
        source = fetch(video, 0, 'hls-source.%(ext)s')
        check_cancelled(callback)
        out = os.path.join(directory, 'hls-remuxed.' + extension)
        if (not os.path.isfile(source) or not os.path.getsize(source)
                or os.path.islink(source) or os.path.dirname(os.path.realpath(source)) != os.path.realpath(directory)
                or os.path.realpath(source) == os.path.realpath(out)):
            raise ValueError('Некорректный исходный файл HLS')
        try:
            if os.path.lexists(out):
                os.remove(out)
            callback.remuxHls(source, out, media_kind)
            check_cancelled(callback)
            if not os.path.isfile(out) or not os.path.getsize(out) or os.path.islink(out):
                raise ValueError('Не получен готовый файл HLS')
        except Exception:
            if os.path.lexists(out):
                os.remove(out)
            raise
        return finish(out)
    v=fetch(video,0,('audio' if media_kind == 'audio' else 'video')+'.%(ext)s')
    if len(json.loads(fmt)) == 4 and (not os.path.isfile(v) or os.path.splitext(v)[1].lower() != '.'+extension):
        raise ValueError('Полученный файл не соответствует выбранному формату')
    if not audio: return finish(v)
    a=fetch(audio,1,'audio.%(ext)s')
    if callback.cancelled(): raise RuntimeError('Загрузка отменена')
    if webm_pair and (not os.path.isfile(a) or os.path.splitext(a)[1].lower() != '.webm'):
        raise ValueError('Звуковой файл не соответствует выбранному WebM')
    out=os.path.splitext(v)[0]+'-merged.'+extension
    if os.path.exists(out): os.remove(out)
    if webm_pair:
        try:
            callback.mergeWebm(v,a,out)
            check_cancelled(callback)
        except Exception:
            # Never discard the completed source tracks on failure or pause.
            if os.path.isfile(out):
                os.remove(out)
            raise
    else:
        callback.merge(v,a,out)
    return finish(out)

def inspect(url, callback=None, size_probe_limit=6):
    diagnostics = None
    try:
        reason = operation_preflight(url)
        if reason in ("source_deferred", "source_removed"):
            raise SearchRejected(reason)
        diagnostics = YouTubeDiagnostics(callback) if is_youtube(url) else None
        return _inspect(url, callback, size_probe_limit, diagnostics)
    except Exception as e:
        failure = getattr(callback, 'searchFailure', None)
        if failure is not None:
            base = search_failure(e)
            failure(diagnostics.resolve(e, base) if diagnostics is not None else base)
        raise RuntimeError(diagnostic()) from e

def download(url, fmt, directory, callback, rate_limit=0, retry_limit=10, live_rate=False, subtitle=''):
    try:
        reason = operation_preflight(url)
        if reason in ("source_deferred", "source_removed"):
            raise SearchRejected(reason)
        return _download(url, fmt, directory, callback, rate_limit, retry_limit, live_rate, subtitle)
    except Exception as e:
        # Report only a bounded category, before diagnostic() adds source lines.
        failure = getattr(callback, "failureKind", None)
        if failure is not None:
            failure(e.reason if isinstance(e, SearchRejected) and e.reason in ("source_deferred", "source_removed") else classify(e))
        raise RuntimeError(diagnostic()) from e


