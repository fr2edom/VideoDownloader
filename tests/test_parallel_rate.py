"""Two native scopes must coexist without serializing transfer threads."""
import sys
import threading
import unittest
import tempfile
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from yt_dlp import YoutubeDL
from yt_dlp.downloader.http import HttpFD
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"app"/"src"/"main"/"python"))
from yt_dlp.downloader.common import FileDownloader
from live_rate import native_rate_scope

class Recorder:
    def __init__(self): self.calls=[]
    def block(self,fd,start,counter,elapsed): self.calls.append(counter)

class ParallelRateTests(unittest.TestCase):
    def test_scopes_overlap_and_dispatch_by_thread(self):
        original=FileDownloader.slow_down
        ready=threading.Event()
        peer=threading.Event()
        release=threading.Event()
        errors=[]
        first,second=Recorder(),Recorder()
        def worker(limiter,signal,other,number):
            try:
                with native_rate_scope(limiter):
                    signal.set()
                    if not other.wait(2): raise AssertionError("parallel scope blocked")
                    FileDownloader.slow_down(object(),0,None,number)
                    if not release.wait(5): raise AssertionError("release timeout")
            except BaseException as exc: errors.append(str(exc))
        a=threading.Thread(target=worker,args=(first,ready,peer,11),daemon=True)
        b=threading.Thread(target=worker,args=(second,peer,ready,22),daemon=True)
        a.start()
        self.assertTrue(ready.wait(2))
        b.start()
        overlapped=peer.wait(2)
        release.set()
        a.join(6);b.join(6)
        self.assertTrue(overlapped)
        self.assertFalse(a.is_alive() or b.is_alive())
        self.assertEqual(errors,[])
        self.assertEqual(first.calls,[11])
        self.assertEqual(second.calls,[22])
        self.assertIs(FileDownloader.slow_down,original)

    def test_nested_scope_restores_outer_dispatch(self):
        a,b=Recorder(),Recorder()
        original=FileDownloader.slow_down
        with native_rate_scope(a):
            FileDownloader.slow_down(object(),0,None,1)
            with native_rate_scope(b):
                FileDownloader.slow_down(object(),0,None,2)
            FileDownloader.slow_down(object(),0,None,3)
        self.assertEqual(a.calls,[1,3])
        self.assertEqual(b.calls,[2])
        self.assertIs(FileDownloader.slow_down,original)

    def test_five_native_http_transfers_overlap_and_keep_files_separate(self):
        payloads=[bytes([i])*(128*1024) for i in range(5)]
        barrier=threading.Barrier(5,timeout=8)
        requests=[]
        errors=[]
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*args): pass
            def do_GET(self):
                index=int(self.path[1:])
                requests.append(index)
                data=payloads[index]
                self.send_response(200)
                self.send_header("Content-Length",str(len(data)))
                self.end_headers()
                self.wfile.write(data)
        class Gate(Recorder):
            def block(self,fd,start,counter,elapsed):
                if not self.calls: barrier.wait()
                super().block(fd,start,counter,elapsed)
        server=ThreadingHTTPServer(("127.0.0.1",0),Handler)
        listener=threading.Thread(target=server.serve_forever,daemon=True)
        listener.start()
        original=FileDownloader.slow_down
        try:
            with tempfile.TemporaryDirectory() as directory:
                def run(index):
                    try:
                        opts={"quiet":True,"noprogress":True,"buffersize":64*1024,
                              "noresizebuffer":True,"continuedl":True,"nopart":False}
                        path=str(Path(directory)/f"media-{index}.bin")
                        gate=Gate()
                        with YoutubeDL(opts) as ydl,native_rate_scope(gate):
                            result,_=HttpFD(ydl,opts).download(path,{"url":f"http://127.0.0.1:{server.server_port}/{index}","ext":"bin","protocol":"http"})
                        if not result or Path(path).read_bytes()!=payloads[index]:
                            raise AssertionError("incorrect file")
                    except BaseException as e: errors.append(repr(e))
                threads=[threading.Thread(target=run,args=(i,),daemon=True) for i in range(5)]
                for t in threads:t.start()
                for t in threads:t.join(12)
                self.assertFalse(any(t.is_alive() for t in threads))
                self.assertEqual(errors,[])
                self.assertEqual(sorted(requests),list(range(5)))
        finally:
            server.shutdown()
            server.server_close()
            listener.join(2)
        self.assertIs(FileDownloader.slow_down,original)
