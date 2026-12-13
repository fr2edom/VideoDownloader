import json, os, traceback, time, sys
from yt_dlp.version import __version__
from urllib.parse import urlparse, urlunparse
import yt_dlp

def validate(url):
    p = urlparse(url)
    host = p.hostname or ''
    if p.scheme != 'https' or p.username or p.password or not any(host == d or host.endswith('.'+d) for d in ('vkvideo.ru','vk.com','vk.ru','rutube.ru','ok.ru')):
        raise ValueError('Нужна HTTPS-ссылка на VK Видео, Rutube или OK.ru')

def normalize(url):
    validate(url)
    p = urlparse(url)
    if p.hostname == "vk.ru":
        return urlunparse(p._replace(netloc="vk.com"))
    return url

def diagnostic():
    return "yt-dlp " + __version__ + "\n" + traceback.format_exc()

def options():
    return {'quiet': True, 'noplaylist': True, 'socket_timeout': 30,
            'retries': 3, 'fragment_retries': 3, 'extractor_retries': 0}

def extract(url, callback=None):
    for attempt in range(3):
        if callback and callback.cancelled(): raise RuntimeError('Загрузка отменена')
        if callback: callback.attempt(attempt + 1)
        try:
            with yt_dlp.YoutubeDL(options()) as y:
                return y.extract_info(url, download=False)
        except Exception as e:
            msg = str(e).lower()
            if attempt == 2 or not any(x in msg for x in ('incompleteread', 'incomplete read', 'timed out', 'timeout', 'connection reset', 'remote end closed', 'temporary failure')):
                raise
            time.sleep(attempt + 1)

def versions():
    return 'Python ' + sys.version.split()[0] + ' · yt-dlp ' + __version__

def formats(info):
    fs = [f for f in info.get('formats', []) if not f.get('has_drm') and f.get('url')]
    audio = [f for f in fs if f.get('vcodec') == 'none' and str(f.get('acodec','')).startswith(('mp4a','aac')) and f.get('ext') in ('m4a','mp4')]
    audio.sort(key=lambda f:f.get('abr') or f.get('tbr') or 0, reverse=True)
    result = []
    for f in fs:
        if f.get('ext') != 'mp4' or f.get('vcodec') in (None,'none'): continue
        a = None
        if f.get('acodec') in (None,'none'):
            if not audio or not str(f.get('vcodec')).startswith(('avc','h264','hev','hvc')): continue
            a = audio[0]
        key = json.dumps([f['format_id'], a['format_id'] if a else None])
        size = (f.get('filesize') or f.get('filesize_approx') or 0)
        if a and size:
            extra = a.get('filesize') or a.get('filesize_approx') or 0
            size = size + extra if extra else 0
        label = str(f.get('height') or '?')+'p · MP4'+(' · объединение' if a else '')
        if size: label += ' · ~%.1f МБ' % (size/1048576)
        result.append((key,label,f.get('height') or 0,f.get('tbr') or 0))
    return sorted(result,key=lambda x:(x[2],x[3]),reverse=True)

def _inspect(url, callback=None):
    url = normalize(url)
    info = extract(url, callback)
    fs = formats(info)
    if not fs:
        summary = [{k:f.get(k) for k in ('format_id','ext','vcodec','acodec','height','protocol','has_drm')} for f in info.get('formats',[])]
        raise ValueError('Нет совместимых форматов: '+json.dumps(summary,ensure_ascii=False))
    return json.dumps({'title':info.get('title','Видео'),'duration':info.get('duration') or 0,'formats':[{'id':f[0],'label':f[1]} for f in fs]},ensure_ascii=False)

def _download(url, fmt, directory, callback):
    url = normalize(url)
    info = extract(url, callback)
    if fmt not in [f[0] for f in formats(info)]: raise ValueError('Формат недоступен')
    video,audio=json.loads(fmt)
    def fetch(fid, stage, template):
        def hook(d):
            if callback.cancelled(): raise RuntimeError('Загрузка отменена')
            if d['status']=='downloading':
                total=d.get('total_bytes') or d.get('total_bytes_estimate') or 0
                fraction=min(1,d.get('downloaded_bytes',0)/total) if total else 0
                n=int((stage+fraction)*45) if audio else int(fraction*100)
                callback.report(n, float(d.get('speed') or 0), int(d.get('eta') or -1))
        with yt_dlp.YoutubeDL({**options(),'format':fid,'outtmpl':os.path.join(directory,template),'restrictfilenames':False,'progress_hooks':[hook]}) as y:
            result=y.extract_info(url,download=True)
            return y.prepare_filename(result)
    v=fetch(video,0,'%(title).100s-%(id)s.%(ext)s')
    if not audio: return v
    a=fetch(audio,1,'audio.%(ext)s')
    if callback.cancelled(): raise RuntimeError('Загрузка отменена')
    out=os.path.splitext(v)[0]+'-merged.mp4'
    callback.merge(v,a,out)
    return out

def inspect(url, callback=None):
    try:
        return _inspect(url, callback)
    except Exception as e:
        raise RuntimeError(diagnostic()) from e

def download(url, fmt, directory, callback):
    try:
        return _download(url, fmt, directory, callback)
    except Exception as e:
        raise RuntimeError(diagnostic()) from e
