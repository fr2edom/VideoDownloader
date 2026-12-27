"""Two native scopes must coexist without serializing transfer threads."""
import sys
import threading
import unittest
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
