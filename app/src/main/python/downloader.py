import json, os
from urllib.parse import urlparse
import yt_dlp

def validate(url):
    p = urlparse(url)
    host = p.hostname or ''
    if p.scheme != 'https' or p.username or p.password or not any(host == d or host.endswith('.'+d) for d in ('vkvideo.ru','vk.com','rutube.ru','ok.ru')):
        raise ValueError('Нужна HTTPS-ссылка на VK Видео, Rutube или OK.ru')

def formats(info):
    return [f for f in info.get('formats', []) if f.get('vcodec') not in (None,'none') and f.get('acodec') not in (None,'none') and f.get('ext') == 'mp4' and not f.get('has_drm')]

def inspect(url):
    validate(url)
    with yt_dlp.YoutubeDL({'quiet':True,'noplaylist':True}) as y:
        info = y.extract_info(url, download=False)
    fs = formats(info)
    if not fs: raise ValueError('Нет доступных MP4 со звуком без объединения потоков')
    fs.sort(key=lambda f:(f.get('height') or 0, f.get('tbr') or 0),reverse=True)
    return json.dumps({'title':info.get('title','Видео'),'formats':[{'id':f['format_id'],'label':str(f.get('height') or '?')+'p · '+f['format_id']} for f in fs]},ensure_ascii=False)

def download(url, fmt, directory, callback):
    validate(url)
    def hook(d):
        if d['status']=='downloading':
            total=d.get('total_bytes') or d.get('total_bytes_estimate') or 0
            callback.update(int(100*d.get('downloaded_bytes',0)/total) if total else -1)
    with yt_dlp.YoutubeDL({'quiet':True,'noplaylist':True,'format':fmt,'outtmpl':os.path.join(directory,'%(title).100s-%(id)s.%(ext)s'),'restrictfilenames':True,'progress_hooks':[hook]}) as y:
        info=y.extract_info(url,download=False)
        if fmt not in [f['format_id'] for f in formats(info)]: raise ValueError('Формат недоступен')
        info=y.extract_info(url,download=True)
        return y.prepare_filename(info)
