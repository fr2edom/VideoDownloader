"""Bounded direct HTTPS MP4 engine, no HTML extraction or auth bypass.

The queue owns retries, staging and publication; this module handles one
file transfer with validated resume semantics. It never writes to the library.
"""
import hashlib
import http.client
import ipaddress
import json
import os
import re
import shutil
import socket
import ssl
import time
from contextlib import contextmanager
from pathlib import Path
from email.message import Message
from email.utils import collapse_rfc2231_value
from urllib.parse import urlsplit, unquote, urljoin

from recovery import search_failure
from source_policy import direct_link
from rate_pacing import LiveRate

ENGINE_ID = "http-direct"
__version__ = "1.0.1"
MAX_REDIRECTS = 3
MAX_SIZE = 1 << 40
CHUNK = 64 * 1024
RESERVE = 64 * 1024 * 1024
STRONG_ETAG = re.compile(r'"[\x21\x23-\x7e]{1,256}"')


class DirectError(RuntimeError):
    def __init__(self, reason):
        super().__init__("Direct HTTPS: "+reason)
        self.reason = reason


def normalize(url):
    if not direct_link(url):
        raise DirectError("invalid")
    # Keep path and query verbatim: same staging identity and signed URL.
    return url


def _cancel(callback):
    if callback is not None and callback.cancelled():
        raise DirectError("cancelled")


def _public(addr):
    ip = ipaddress.ip_address(addr)
    return (ip.is_global and not ip.is_multicast and not ip.is_reserved
            and not getattr(ip, "ipv4_mapped", None) and not getattr(ip, "sixtofour", None)
            and not getattr(ip, "teredo", None) and not ip.is_loopback and not ip.is_link_local
            and not (ip.version==6 and (ip in ipaddress.ip_network("64:ff9b::/96")
                                      or ip in ipaddress.ip_network("64:ff9b:1::/48"))))


def _addresses(host):
    addresses = list(dict.fromkeys(row[4][0] for row in
                                   socket.getaddrinfo(host,443,type=socket.SOCK_STREAM)))
    if not addresses or any(not _public(addr) for addr in addresses):
        raise DirectError("invalid")
    return addresses


class _PinnedHTTPS(http.client.HTTPSConnection):
    """Connect only to a DNS-vetted numeric address, retain TLS SNI and validation."""
    def __init__(self, host, address):
        super().__init__(host,443,timeout=10,context=ssl.create_default_context())
        self.address = address

    def connect(self):
        raw = socket.create_connection((self.address,443), self.timeout)
        try:
            self.sock = self._context.wrap_socket(raw, server_hostname=self.host)
        except BaseException:
            raw.close()
            raise


@contextmanager
def _request_once(url, method, headers=None):
    p = urlsplit(normalize(url))
    conn = _PinnedHTTPS(p.hostname, _addresses(p.hostname)[0])
    try:
        path = p.path + ("?"+p.query if p.query else "")
        conn.request(method,path,headers={"Accept-Encoding":"identity","User-Agent":"VidLode/1.6",**(headers or {})})
        response = conn.getresponse()
        try:
            yield response
        finally:
            response.close()
    finally:
        conn.close()


@contextmanager
def _open(url, method, headers=None, allow_redirect=True):
    current = normalize(url)
    seen = {current}
    for hop in range(MAX_REDIRECTS+1):
        with _request_once(current,method,headers) as response:
            if response.status not in (301,302,303,307,308):
                response.resolved_url = current
                yield response
                return
            location = _header(response,"Location")
            if not allow_redirect or not location or hop == MAX_REDIRECTS:
                raise DirectError("permanent")
            target = normalize(urljoin(current,location))
            if target in seen:
                raise DirectError("permanent")
            seen.add(target)
            current = target


def _status(response, allowed):
    if response.status not in allowed:
        if response.status in (408,429,500,502,503,504):
            raise DirectError("transient")
        # Unexpected redirects and access failures are not retried internally.
        raise DirectError("permanent")


def _header(response, name):
    values = response.headers.get_all(name) or []
    if len(values)>1:
        raise DirectError("permanent")
    return values[0].strip() if values else ""


def _length(response):
    value = _header(response,"Content-Length")
    if not value.isascii() or not value.isdecimal() or len(value)>13:
        raise DirectError("incompatible_formats")
    n = int(value)
    if not 12<=n<=MAX_SIZE:
        raise DirectError("incompatible_formats")
    return n


def _filename(response):
    value = _header(response,"Content-Disposition")
    if not value or len(value)>2048:
        return ""
    message = Message()
    message["Content-Disposition"] = value
    params = message.get_params(header="content-disposition",unquote=True) or []
    names = [name for key,name in params if key.lower()=="filename"]
    extended = [collapse_rfc2231_value(name,errors="replace") for name in names if isinstance(name,tuple)]
    name = extended[0] if extended else next((name for name in names if isinstance(name,str)),"")
    return _clean_name(name)


def _clean_name(name):
    name = name.replace("\\","/").rsplit("/",1)[-1]
    return re.sub(r"[\x00-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]", "_", name).strip()


def _representation(response,url,filename_hint=""):
    filename = _filename(response)
    mime = _header(response,"Content-Type").split(";")[0].strip().lower()
    declared_mp4 = any(x.lower().endswith(".mp4") for x in (filename,filename_hint,urlsplit(url).path))
    if ((mime not in ("video/mp4","application/mp4") and
         not (mime=="application/octet-stream" and declared_mp4))
            or _header(response,"Content-Encoding").lower() not in ("","identity")
            or _header(response,"Transfer-Encoding")):
        raise DirectError("incompatible_formats")
    tag = _header(response,"ETag")
    return _length(response), tag if STRONG_ETAG.fullmatch(tag) else "", filename


def _head(url, callback):
    _cancel(callback)
    with _open(url,"HEAD") as response:
        target = getattr(response,"resolved_url",url)
        if response.status not in (405,501):
            _status(response,(200,))
            size,tag,filename = _representation(response,target)
            if _header(response,"Content-Range"):
                raise DirectError("permanent")
            _cancel(callback)
            return size,tag,filename,target
    _cancel(callback)
    # Some file servers disallow HEAD. Inspect headers of a bounded-range GET,
    # never read a response body during discovery, even if Range is ignored.
    with _open(target,"GET",{"Range":"bytes=0-11"}) as response:
        target = getattr(response,"resolved_url",target)
        _status(response,(200,206))
        size,tag,filename = _representation(response,target)
        content_range = _header(response,"Content-Range")
        if response.status==206:
            match = re.fullmatch(r"bytes 0-11/([0-9]{1,13})",content_range)
            if size!=12 or not match or not 12<=int(match[1])<=MAX_SIZE:
                raise DirectError("permanent")
            size = int(match[1])
        elif content_range:
            raise DirectError("permanent")
    _cancel(callback)
    return size,tag,filename,target


def _digest(value):
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def _format():
    return json.dumps([ENGINE_ID,None,"mp4","direct"])


def _safe_title(url,filename=""):
    name = filename or _clean_name(unquote(urlsplit(url).path.rstrip("/").rsplit("/",1)[-1]))
    if name.lower().endswith(".mp4"): name=name[:-4]
    return name.strip()[:100] or "Видео"


def _reason(error):
    return error.reason if isinstance(error,DirectError) else search_failure(error)


def inspect(url, callback=None, size_probe_limit=6):
    try:
        if callback is not None: callback.attempt(1)
        size,_,filename,target = _head(url,callback)
        return json.dumps({"videoId":"http-direct:"+_digest(url),"title":_safe_title(target,filename),
            "duration":0,"thumbnail":"","subtitles":[],
            "formats":[{"id":_format(),"label":"Исходное качество · MP4 · "+str(size)+" Б",
                        "size":size,"sizeKind":"exact","extension":"mp4","kind":"direct","native":True}]},
            ensure_ascii=False)
    except Exception as error:
        if callback is not None: callback.searchFailure(_reason(error))
        raise DirectError(_reason(error)) from None


def _signature(data):
    return len(data)>=12 and data[4:8]==b"ftyp" and 8<=int.from_bytes(data[:4],"big")


def _safe_file(path):
    if path.is_symlink() or (path.exists() and not path.is_file()):
        raise DirectError("permanent")


def _load_meta(path):
    _safe_file(path)
    try:
        if path.stat().st_size>2048: return {}
        value=json.loads(path.read_text(encoding="utf-8"))
        return value if isinstance(value,dict) else {}
    except (OSError,ValueError):
        return {}


def _save_meta(path, value):
    temp=path.with_suffix(".tmp")
    _safe_file(temp)
    with temp.open("w",encoding="utf-8") as out:
        json.dump(value,out)
        out.flush()
        os.fsync(out.fileno())
    os.replace(temp,path)


def _file_signature(path):
    with path.open("rb") as f: return _signature(f.read(12))


def _progress(callback, count, size, speed):
    eta=int(min(2147483647,(size-count)/speed)) if speed>0 else -1
    callback.report(min(99,100*count//size),float(speed),eta,count,size,"Видео")


def _transfer(url,fmt,directory,callback,rate_limit,retry_limit,live_rate,subtitle):
    if json.loads(fmt)!=json.loads(_format()) or subtitle:
        raise DirectError("incompatible_formats")
    callback.attempt(1)
    size,tag,filename,target=_head(url,callback)
    root=Path(directory)
    if not root.is_dir() or root.is_symlink(): raise DirectError("permanent")
    part,final,meta=(root/name for name in ("direct.mp4.part","direct.mp4","direct-meta.json"))
    for path in (part,final,meta): _safe_file(path)
    expected={"size":size,"tag":_digest(tag) if tag else "", "url":_digest(url)}
    if target!=url: expected["target"]=_digest(target)
    prior=_load_meta(meta)
    same=bool(tag) and prior==expected
    callback.configure(False,size,0)
    callback.beginStream(0)
    if same and final.exists() and final.stat().st_size==size and _file_signature(final):
        _cancel(callback);callback.directStart(size,size);callback.streamFinished(0,size);return str(final)
    offset=part.stat().st_size if same and part.exists() else 0
    if offset and (offset>=size or not _file_signature(part)):
        if offset==size and _file_signature(part):
            _cancel(callback);callback.directStart(size,size);os.replace(part,final);callback.streamFinished(0,size);return str(final)
        offset=0
    headers={"Range":"bytes="+str(offset)+"-","If-Range":tag} if offset else {}
    # Do not destroy old data until the new response is fully validated.
    _cancel(callback)
    with _open(target,"GET",headers,allow_redirect=False) as response:
        _status(response,(200,206) if offset else (200,))
        length,returned_tag,_=_representation(response,target,filename)
        if response.status==206:
            if returned_tag!=tag or length!=size-offset or _header(response,"Content-Range")!=f"bytes {offset}-{size-1}/{size}":
                raise DirectError("permanent")
        else:
            if length!=size or (tag and returned_tag!=tag) or _header(response,"Content-Range"):
                raise DirectError("permanent")
            if offset: callback.directStart(offset,size)
            offset=0
        if shutil.disk_usage(root).free < size-offset+RESERVE:
            raise DirectError("permanent")
        _cancel(callback)
        first=b""
        if offset==0:
            first=response.read(12)
            if not _signature(first): raise DirectError("incompatible_formats")
            _cancel(callback)
        # Truncation must precede publication of new validators, preventing
        # crash recovery from labelling old bytes with a new ETag.
        if not offset:
            with part.open("wb"): pass
            _save_meta(meta,expected)
        if final.exists(): final.unlink()
        count=offset
        limiter=LiveRate(callback) if live_rate else None
        rate=max(0,int(rate_limit))
        callback.directStart(offset,size)
        try:
            with part.open("ab") as out:
                if first:
                    out.write(first);count+=len(first)
                _progress(callback,count,size,0)
                last=time.monotonic();mark=count
                while count<size:
                    _cancel(callback)
                    before=time.monotonic()
                    block=response.read(min(CHUNK,size-count))
                    if not block: raise DirectError("transient")
                    out.write(block);count+=len(block)
                    if limiter: limiter.pace(len(block),time.monotonic()-before)
                    elif rate:
                        until=before+len(block)/rate
                        while time.monotonic()<until:
                            _cancel(callback)
                            time.sleep(max(0,min(0.1,until-time.monotonic())))
                    now=time.monotonic()
                    if now-last>=0.5 or count==size:
                        _progress(callback,count,size,(count-mark)/max(0.001,now-last))
                        last,mark=now,count
                out.flush();os.fsync(out.fileno())
        finally:
            # Include bytes written before cancellation or a failed progress callback.
            if part.exists(): callback.directBytes(part.stat().st_size)
        _cancel(callback)
    os.replace(part,final)
    callback.streamFinished(0,size)
    return str(final)


def download(url,fmt,directory,callback,rate_limit=0,retry_limit=10,live_rate=False,subtitle=""):
    try:
        return _transfer(normalize(url),fmt,directory,callback,rate_limit,retry_limit,live_rate,subtitle)
    except Exception as error:
        reason=_reason(error)
        callback.failureKind("transient" if reason in ("dns","timeout","transient") else "permanent")
        raise DirectError(reason) from None
