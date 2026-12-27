"""VL-004: deterministic live-rate and native downloader integration checks."""
import sys
import unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"app"/"src"/"main"/"python"))
from yt_dlp.downloader.common import FileDownloader
from yt_dlp.downloader.http import HttpFD
from yt_dlp.downloader.fragment import HttpQuietDownloader
from live_rate import LiveRate, native_rate_scope

class Clock:
    def __init__(self):
        self.now=0.0
        self.sleeps=[]
        self.change=None
    def monotonic(self): return self.now
    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.now+=seconds
        if self.change: self.change()

class Callback:
    def __init__(self, rate):
        self.rate=rate
        self.cancel=False
        self.beats=0
    def rateBytes(self): return self.rate
    def cancelled(self): return self.cancel
    def rateHeartbeat(self): self.beats+=1

class LiveRateTests(unittest.TestCase):
    def make(self, rate):
        clock=Clock();cb=Callback(rate)
        limiter=LiveRate(cb,clock=clock.monotonic,sleep=clock.sleep)
        return limiter,cb,clock
    def test_limit_applied_per_block(self):
        l,c,t=self.make(1024)
        l.pace(1024,0)
        self.assertAlmostEqual(t.now,1,places=5)
        self.assertLessEqual(max(t.sleeps),0.1)
    def test_lowering_does_not_charge_old_bytes(self):
        l,c,t=self.make(0)
        l.pace(1024*1024,0)
        c.rate=1024
        l.pace(1024,0)
        self.assertAlmostEqual(t.now,1,places=5)
    def test_removing_limit_during_sleep_releases(self):
        l,c,t=self.make(1024)
        t.change=lambda:setattr(c,"rate",0)
        l.pace(1024*100,0)
        self.assertLessEqual(t.now,0.1)
    def test_raise_during_wait_recomputes(self):
        l,c,t=self.make(1024)
        t.change=lambda:setattr(c,"rate",10240)
        l.pace(10240,0)
        self.assertLess(t.now,1.2)
    def test_cancel_during_wait(self):
        l,c,t=self.make(1024)
        t.change=lambda:setattr(c,"cancel",True)
        with self.assertRaisesRegex(RuntimeError,"отменена"): l.pace(1024*100,0)
        self.assertLessEqual(t.now,0.1)
    def test_network_time_counts(self):
        l,c,t=self.make(1024)
        l.pace(1024,1.1)
        self.assertEqual(t.now,0)
    def test_long_intentional_wait_has_heartbeat(self):
        l,c,t=self.make(1024)
        l.pace(1024*4,0)
        self.assertGreaterEqual(c.beats,3)
    def test_counter_reset_for_fragment_and_retry(self):
        l,c,t=self.make(1024)
        fd=object()
        l.block(fd,10,1024,0)
        l.block(fd,10,2048,0)
        l.block(fd,11,1024,0)
        self.assertAlmostEqual(t.now,3,places=5)
    def test_scope_inherits_native_http_and_hls_and_restores(self):
        original=FileDownloader.slow_down
        l,c,t=self.make(0)
        with native_rate_scope(l):
            self.assertIs(HttpFD.slow_down,FileDownloader.slow_down)
            self.assertIs(HttpQuietDownloader.slow_down,FileDownloader.slow_down)
            self.assertIsNot(FileDownloader.slow_down,original)
        self.assertIs(FileDownloader.slow_down,original)
    def test_scope_restored_on_exception(self):
        original=FileDownloader.slow_down
        l,c,t=self.make(0)
        with self.assertRaises(ValueError):
            with native_rate_scope(l): raise ValueError("test")
        self.assertIs(FileDownloader.slow_down,original)
