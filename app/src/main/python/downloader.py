import json, os, traceback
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

def formats(info):
    return [f for f in info.get('formats', []) if f.get('vcodec') not in (None,'none') and f.get('acodec') not in (None,'none') and f.get('ext') == 'mp4' and not f.get('has_drm')]

def _inspect(url):
    url = normalize(url)
    with yt_dlp.YoutubeDL({'quiet':True,'noplaylist':True}) as y:
        info = y.extract_info(url, download=False)
    fs = formats(info)
    if not fs: raise ValueError('Нет доступных MP4 со звуком без объединения потоков')
    fs.sort(key=lambda f:(f.get('height') or 0, f.get('tbr') or 0),reverse=True)
    return json.dumps({'title':info.get('title','Видео'),'formats':[{'id':f['format_id'],'label':str(f.get('height') or '?')+'p · MP4 · '+str(round(f.get('tbr') or 0))+' кбит/с'} for f in fs]},ensure_ascii=False)

def _download(url, fmt, directory, callback):
    url = normalize(url)
    def hook(d):
        if d['status']=='downloading':
            total=d.get('total_bytes') or d.get('total_bytes_estimate') or 0
            callback.update(int(100*d.get('downloaded_bytes',0)/total) if total else -1)
    with yt_dlp.YoutubeDL({'quiet':True,'noplaylist':True,'format':fmt,'outtmpl':os.path.join(directory,'%(title).100s-%(id)s.%(ext)s'),'restrictfilenames':False,'progress_hooks':[hook]}) as y:
        info=y.extract_info(url,download=False)
        if fmt not in [f['format_id'] for f in formats(info)]: raise ValueError('Формат недоступен')
        info=y.extract_info(url,download=True)
        return y.prepare_filename(info)


def inspect(url):
    try:
        return _inspect(url)
    except Exception as e:
        raise RuntimeError(diagnostic()) from e

def download(url, fmt, directory, callback):
    try:
        return _download(url, fmt, directory, callback)
    except Exception as e:
        raise RuntimeError(diagnostic()) from e
