"""Direct engine contracts with synthetic HTTP responses; no external video requests."""
import io
import json
import socket
import ssl
import sys
import tempfile
import unittest
from contextlib import contextmanager
from email.message import Message
from pathlib import Path
from unittest.mock import Mock, patch

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"app/src/main/python"))
import direct_http as http
import engine_dispatcher as dispatch
from source_policy import direct_link

URL="https://media.example.org/clip.mp4?token=TEST_ONLY_123"
PAYLOAD=b"\x00\x00\x00\x18ftypisom"+b"A"*(http.CHUNK*3)
NEW=b"\x00\x00\x00\x18ftypisom"+b"B"*(http.CHUNK*3)
ETAG='"test-v1"'


class Response:
    def __init__(self,status,body=b"",size=None,tag=ETAG,content_type="video/mp4",range_header=None,encoding=None):
        self.status=status
        self.headers=Message()
        self.headers["Content-Type"]=content_type
        self.headers["Content-Length"]=str(len(body) if size is None else size)
        if tag:self.headers["ETag"]=tag
        if range_header:self.headers["Content-Range"]=range_header
        if encoding:self.headers["Content-Encoding"]=encoding
        self.data=io.BytesIO(body)
        self.reads=0
    def read(self,n):
        self.reads+=1
        return self.data.read(n)


def head(tag=ETAG,payload=PAYLOAD):
    return Response(200,size=len(payload),tag=tag)


class HttpTest(unittest.TestCase):
    def setUp(self):
        self.dir=tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.root=Path(self.dir.name)
        self.cb=Mock()
        self.cb.cancelled.return_value=False
        self.cb.rateBytes.return_value=0
        self.requests=[]
        self.responses=[]
        @contextmanager
        def fake(url,method,headers=None):
            self.requests.append((url,method,headers or {}))
            yield self.responses.pop(0)
        self.start=patch.object(http,"_open",fake)
        self.start.start()
        self.addCleanup(self.start.stop)

    def transfer(self):
        return Path(dispatch.download(URL,http._format(),str(self.root),self.cb,live_rate=True))

    def seed(self,count,tag=ETAG,payload=PAYLOAD):
        p=self.root/"direct.mp4.part"
        p.write_bytes(payload[:count])
        (self.root/"direct-meta.json").write_text(json.dumps({"size":len(payload),"tag":http._digest(tag) if tag else "","url":http._digest(URL)}))
        return p

    def test_metadata_only(self):
        response=head()
        self.responses=[response]
        info=json.loads(dispatch.inspect(URL,self.cb))
        self.assertEqual(info["formats"][0]["size"],len(PAYLOAD))
        self.assertEqual(info["formats"][0]["id"],http._format())
        self.assertEqual(info["title"],"clip")
        self.assertNotIn("TEST_ONLY_123",json.dumps(info))
        self.assertEqual(response.reads,0)
        self.assertEqual(self.requests,[(URL,"HEAD",{})])

    def test_complete(self):
        self.responses=[head(),Response(200,PAYLOAD)]
        file=self.transfer()
        self.assertEqual(file.read_bytes(),PAYLOAD)
        self.cb.engineSelected.assert_called_once_with("http-direct","1.0.0")
        self.cb.streamFinished.assert_called_once_with(0,len(PAYLOAD))
        self.assertFalse((self.root/"direct.mp4.part").exists())
        self.assertEqual(self.requests[1],(URL,"GET",{}))

    def test_correct_range_append(self):
        count=http.CHUNK
        self.seed(count)
        self.responses=[head(),Response(206,PAYLOAD[count:],range_header=f"bytes {count}-{len(PAYLOAD)-1}/{len(PAYLOAD)}")]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)
        self.assertEqual(self.requests[1][2],{"Range":f"bytes={count}-","If-Range":ETAG})

    def test_range_wrong_start_preserves_partial(self):
        count=http.CHUNK
        part=self.seed(count)
        self.responses=[head(),Response(206,PAYLOAD[count:],range_header=f"bytes 0-{len(PAYLOAD)-1}/{len(PAYLOAD)}")]
        with self.assertRaises(http.DirectError):self.transfer()
        self.assertEqual(part.read_bytes(),PAYLOAD[:count])
        self.cb.failureKind.assert_called_once_with("permanent")

    def test_range_wrong_etag_preserves_partial(self):
        count=http.CHUNK
        part=self.seed(count)
        self.responses=[head(),Response(206,PAYLOAD[count:],tag='"other"',range_header=f"bytes {count}-{len(PAYLOAD)-1}/{len(PAYLOAD)}")]
        with self.assertRaises(http.DirectError):self.transfer()
        self.assertEqual(part.read_bytes(),PAYLOAD[:count])

    def test_range_ignored_restarts(self):
        self.seed(http.CHUNK)
        self.responses=[head(),Response(200,PAYLOAD)]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)
        self.assertIn("Range",self.requests[1][2])

    def test_changed_representation_never_appends(self):
        self.seed(http.CHUNK)
        self.responses=[head('"new"',NEW),Response(200,NEW,tag='"new"')]
        self.assertEqual(self.transfer().read_bytes(),NEW)
        self.assertEqual(self.requests[1][2],{})

    def test_weak_or_absent_validator_restarts(self):
        for tag in ("", 'W/"weak"'):
            self.seed(http.CHUNK,tag)
            self.responses=[head(tag),Response(200,PAYLOAD,tag=tag)]
            self.assertEqual(self.transfer().read_bytes(),PAYLOAD)
            self.assertEqual(self.requests[-1][2],{})

    def test_interrupted_partial_preserved_and_resumed(self):
        self.responses=[head(),Response(200,PAYLOAD[:http.CHUNK+12],size=len(PAYLOAD))]
        with self.assertRaisesRegex(http.DirectError,"transient"):self.transfer()
        part=self.root/"direct.mp4.part"
        count=part.stat().st_size
        self.assertGreater(count,0)
        self.assertEqual(part.read_bytes(),PAYLOAD[:count])
        self.cb.failureKind.assert_called_once_with("transient")
        self.responses=[head(),Response(206,PAYLOAD[count:],range_header=f"bytes {count}-{len(PAYLOAD)-1}/{len(PAYLOAD)}")]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)

    def test_cancel_after_block_keeps_partial(self):
        self.responses=[head(),Response(200,PAYLOAD)]
        def cancel_on_pace(*args):self.cb.cancelled.return_value=True;raise RuntimeError("Загрузка отменена")
        with patch.object(http.LiveRate,"pace",side_effect=cancel_on_pace):
            with self.assertRaises(http.DirectError):self.transfer()
        self.assertGreater((self.root/"direct.mp4.part").stat().st_size,0)
        self.assertFalse((self.root/"direct.mp4").exists())

    def test_completed_file_reused_with_validator(self):
        self.responses=[head(),Response(200,PAYLOAD)]
        self.transfer()
        self.responses=[head()]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)
        self.assertEqual([x[1] for x in self.requests],["HEAD","GET","HEAD"])

    def test_reject_html_even_if_extension_mp4(self):
        self.responses=[Response(200,size=100,content_type="text/html")]
        with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
        self.cb.searchFailure.assert_called_once_with("incompatible_formats")

    def test_reject_redirect_and_never_follow(self):
        self.responses=[Response(302,size=100)]
        with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
        self.assertEqual(len(self.requests),1)

    def test_reject_wrong_container_before_truncating(self):
        old=self.seed(64,tag='"old"')
        self.responses=[head(),Response(200,b"x"*len(PAYLOAD))]
        with self.assertRaises(http.DirectError):self.transfer()
        self.assertEqual(old.read_bytes(),PAYLOAD[:64])

    def test_reject_invalid_length_and_encoding(self):
        for response in (Response(200,size=0),Response(200,size=12,encoding="gzip"),Response(200,size=1<<41)):
            self.responses=[response]
            with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)

    def test_mismatched_selection_does_not_contact_server(self):
        with self.assertRaises(http.DirectError):
            dispatch.download(URL,'["anything",null,"mp4","av"]',str(self.root),self.cb)
        self.assertEqual(self.requests,[])

    def test_no_fallback_to_yt_dlp(self):
        self.responses=[Response(403,size=100)]
        with patch.object(dispatch._ENGINE,"inspect") as other:
            with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
            other.assert_not_called()


class DirectPolicyTest(unittest.TestCase):
    def test_shared_vectors(self):
        for line in (ROOT/"tests/direct_policy_vectors.tsv").read_text().splitlines():
            url,allowed=line.split("\t")
            with self.subTest(url=url):self.assertEqual(direct_link(url),allowed=="yes")

    def test_reject_nonpublic_dns_answers(self):
        for addr in ("127.0.0.1","10.0.0.1","192.168.1.1","169.254.169.254","100.64.0.1","::1","fc00::1","ff02::1","::ffff:8.8.8.8"):
            with self.subTest(addr=addr), patch.object(socket,"getaddrinfo",return_value=[(0,0,0,"",(addr,443))]):
                with self.assertRaises(http.DirectError):http._addresses("media.example.org")
        with patch.object(socket,"getaddrinfo",return_value=[(0,0,0,"",("8.8.8.8",443)),(0,0,0,"",("192.168.1.1",443))]):
            with self.assertRaises(http.DirectError):http._addresses("media.example.org")

    def test_pinned_connection_tls_verification_and_sni(self):
        conn=http._PinnedHTTPS("media.example.org","8.8.8.8")
        self.assertEqual(conn._context.verify_mode,ssl.CERT_REQUIRED)
        self.assertTrue(conn._context.check_hostname)
        raw=Mock()
        with patch.object(socket,"create_connection",return_value=raw) as connect, patch.object(conn._context,"wrap_socket",return_value=Mock()) as wrap:
            conn.connect()
            connect.assert_called_once_with(("8.8.8.8",443),10)
            wrap.assert_called_once_with(raw,server_hostname="media.example.org")
