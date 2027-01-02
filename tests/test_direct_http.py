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
        def fake(url,method,headers=None,allow_redirect=True,trace=None,stage="head"):
            self.requests.append((url,method,headers or {}))
            if trace: trace.request(stage,method,headers)
            response=self.responses.pop(0)
            if trace: trace.response(response)
            yield response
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

    def events(self):
        return [call.args[0].split("|") for call in self.cb.directDiagnostic.call_args_list]

    def test_http_status_detail_and_privacy(self):
        for status in (401,403,404,429,503):
            self.cb.directDiagnostic.reset_mock()
            response=Response(status,size=100,tag='"SECRET_ETAG"')
            response.headers["Content-Disposition"]='attachment; filename="SECRET_TITLE.mp4"'
            response.headers["Location"]="https://secret.example.org/path?token=SECRET_REDIRECT"
            self.responses=[response]
            with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
            events=self.events()
            self.assertEqual([x[1] for x in events],["request","response","end"])
            self.assertEqual(events[-1][2:7],["head","HEAD",str(status),"0","none"])
            self.assertEqual(events[-1][15],"http_status")
            self.assertEqual(events[-1][9],"present")
            self.assertEqual(events[-1][12],"strong")
            self.assertNotIn("SECRET",str(events))
            self.assertNotIn("TEST_ONLY_123",str(events))
            self.assertNotIn("https://",str(events))

    def test_duplicate_and_invalid_headers_are_bounded(self):
        response=Response(200,size=12,content_type="SECRET_TOKEN")
        response.headers["Content-Type"]="video/mp4"
        response.headers["Accept-Ranges"]="SECRET_RANGES"
        self.responses=[response]
        with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
        event=self.events()[-1]
        self.assertEqual(event[7],"duplicate")
        self.assertEqual(event[10],"other")
        self.assertEqual(event[15],"duplicate_header")
        self.assertNotIn("SECRET",str(event))

    def test_metadata_fallback_records_stage_and_range_total(self):
        self.responses=[Response(405),Response(206,size=12,range_header=f"bytes 0-11/{len(PAYLOAD)}")]
        dispatch.inspect(URL,self.cb)
        events=self.events()
        self.assertEqual(events[1][2:5],["head","HEAD","405"])
        self.assertEqual(events[-1][2:7],["probe","GET","206","0","probe"])
        self.assertEqual(events[-1][11],f"bytes:0-11/{len(PAYLOAD)}")
        self.assertEqual(events[-1][15],"success")

    def test_incompatible_type_detail(self):
        self.responses=[Response(200,size=100,content_type="text/html; token=SECRET")]
        with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)
        self.assertEqual(self.events()[-1][7],"text/html")
        self.assertEqual(self.events()[-1][15],"mime_incompatible")
        self.assertNotIn("SECRET",str(self.events()))

    def test_reporting_failure_does_not_change_download(self):
        self.cb.directDiagnostic.side_effect=RuntimeError("IPC unavailable")
        self.responses=[head(),Response(200,PAYLOAD)]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)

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

    def test_extensionless_filename_and_binary_type(self):
        target="https://media.example.org/download/12345"
        response=Response(200,size=len(PAYLOAD),content_type="application/octet-stream")
        response.headers["Content-Disposition"]="attachment; filename*=UTF-8''%D0%A2%D0%B5%D1%81%D1%82.mp4"
        self.responses=[response]
        info=json.loads(dispatch.inspect(target,self.cb))
        self.assertEqual(info["title"],"Тест")
        self.assertEqual(info["formats"][0]["size"],len(PAYLOAD))
        self.assertEqual(response.reads,0)
        self.responses=[response,Response(200,PAYLOAD,content_type="application/octet-stream")]
        file=Path(dispatch.download(target,http._format(),str(self.root),self.cb,live_rate=True))
        self.assertEqual(file.read_bytes(),PAYLOAD)

    def test_extensionless_mp4_mime(self):
        self.responses=[head()]
        self.assertEqual(json.loads(dispatch.inspect("https://media.example.org/load/123",self.cb))["title"],"123")

    def test_extensionless_non_mp4_rejected(self):
        for mime in ("text/html","application/json","application/octet-stream","video/webm"):
            self.responses=[Response(200,size=100,content_type=mime)]
            with self.assertRaisesRegex(http.DirectError,"incompatible_formats"):
                dispatch.inspect("https://media.example.org/load/123",self.cb)

    def test_metadata_get_fallback_without_body_read(self):
        for status in (405,501):
            response=Response(206,size=12,range_header=f"bytes 0-11/{len(PAYLOAD)}")
            self.responses=[Response(status),response]
            info=json.loads(dispatch.inspect(URL,self.cb))
            self.assertEqual(info["formats"][0]["size"],len(PAYLOAD))
            self.assertEqual(response.reads,0)
            self.assertEqual(self.requests[-1],(URL,"GET",{"Range":"bytes=0-11"}))
        response=Response(200,size=len(PAYLOAD))
        self.responses=[Response(405),response]
        self.assertEqual(json.loads(dispatch.inspect(URL,self.cb))["formats"][0]["size"],len(PAYLOAD))
        self.assertEqual(response.reads,0)

    def test_metadata_get_wrong_range_rejected(self):
        self.responses=[Response(405),Response(206,size=12,range_header="bytes 1-12/100")]
        with self.assertRaises(http.DirectError):dispatch.inspect(URL,self.cb)

    def test_complete(self):
        self.responses=[head(),Response(200,PAYLOAD)]
        file=self.transfer()
        self.assertEqual(file.read_bytes(),PAYLOAD)
        self.cb.engineSelected.assert_called_once_with("http-direct","1.0.3")
        self.cb.streamFinished.assert_called_once_with(0,len(PAYLOAD))
        self.cb.directStart.assert_called_once_with(0,len(PAYLOAD))
        self.cb.directBytes.assert_called_once_with(len(PAYLOAD))
        self.assertFalse((self.root/"direct.mp4.part").exists())
        self.assertEqual(self.requests[1],(URL,"GET",{}))

    def test_correct_range_append(self):
        count=http.CHUNK
        self.seed(count)
        self.responses=[head(),Response(206,PAYLOAD[count:],range_header=f"bytes {count}-{len(PAYLOAD)-1}/{len(PAYLOAD)}")]
        self.assertEqual(self.transfer().read_bytes(),PAYLOAD)
        self.assertEqual(self.requests[1][2],{"Range":f"bytes={count}-","If-Range":ETAG})
        self.cb.directStart.assert_called_once_with(count,len(PAYLOAD))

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
        self.assertEqual([x.args for x in self.cb.directStart.call_args_list],[(http.CHUNK,len(PAYLOAD)),(0,len(PAYLOAD))])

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
        count=(self.root/"direct.mp4.part").stat().st_size
        self.assertGreater(count,0)
        self.cb.directBytes.assert_called_once_with(count)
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


class RedirectTest(unittest.TestCase):
    def setUp(self):
        self.requests=[]
        self.responses=[]
        @contextmanager
        def fake(url,method,headers=None):
            self.requests.append((url,method,headers or {}))
            yield self.responses.pop(0)
        patcher=patch.object(http,"_request_once",fake)
        patcher.start()
        self.addCleanup(patcher.stop)

    def redirect(self,location):
        response=Response(302)
        response.headers["Location"]=location
        return response

    def test_redirect_trace_and_rejected_destination(self):
        cb=Mock();cb.cancelled.return_value=False
        self.responses=[self.redirect("/download/123"),self.redirect("https://127.0.0.1/SECRET.mp4")]
        with self.assertRaises(http.DirectError):http.inspect(URL,cb)
        events=[c.args[0].split("|") for c in cb.directDiagnostic.call_args_list]
        self.assertEqual(events[-1][4:6],["302","1"])
        self.assertEqual(events[-1][15],"redirect_target_rejected")
        self.assertNotIn("SECRET",str(events))
        self.assertNotIn("127.0.0.1",str(events))
        self.assertEqual(len(self.requests),2)

    def test_transport_error_detail(self):
        cb=Mock();cb.cancelled.return_value=False
        for error,detail in ((socket.gaierror("SECRET_DNS"),"dns_error"),
                             (ssl.SSLCertVerificationError("SECRET_TLS"),"tls_certificate"),
                             (TimeoutError("SECRET_TIMEOUT"),"timeout")):
            cb.directDiagnostic.reset_mock()
            with patch.object(http,"_request_once",side_effect=error):
                with self.assertRaises(http.DirectError):http.inspect(URL,cb)
            events=[c.args[0].split("|") for c in cb.directDiagnostic.call_args_list]
            self.assertEqual([x[1] for x in events],["request","end"])
            self.assertEqual(events[-1][4],"0")
            self.assertEqual(events[-1][15],detail)
            self.assertNotIn("SECRET",str(events))

    def test_relative_and_cross_host_redirects(self):
        self.responses=[self.redirect("/download/123"),self.redirect("https://cdn.example.org/file.mp4"),head()]
        info=json.loads(http.inspect(URL))
        self.assertEqual(info["title"],"file")
        self.assertEqual(len(self.requests),3)

    def test_unsafe_targets_never_contacted(self):
        for target in ("http://media.example.org/file.mp4","https://127.0.0.1/file.mp4",
                       "https://server.local/file.mp4","https://googlevideo.com/file.mp4","https://user@media.example.org/file.mp4"):
            self.responses=[self.redirect(target)]
            self.requests.clear()
            with self.assertRaises(http.DirectError):http.inspect(URL)
            self.assertEqual(len(self.requests),1)

    def test_redirect_loop_and_limit(self):
        self.responses=[self.redirect(URL)]
        with self.assertRaises(http.DirectError):http.inspect(URL)
        self.assertEqual(len(self.requests),1)
        self.requests.clear()
        cb=Mock();cb.cancelled.return_value=False
        self.responses=[self.redirect("/file"+str(i)+".mp4") for i in range(11)]
        with self.assertRaises(http.DirectError) as err:http.inspect(URL,cb)
        self.assertEqual(err.exception.detail,"redirect_limit")
        self.assertEqual(len(self.requests),11)
        end=cb.directDiagnostic.call_args_list[-1].args[0].split("|")
        self.assertEqual(end[4:6],["302","10"])
        self.assertEqual(end[15],"redirect_limit")

    def test_ten_redirects_succeed(self):
        cb=Mock();cb.cancelled.return_value=False
        self.responses=[self.redirect("/file"+str(i)+".mp4") for i in range(10)]+[head()]
        self.assertEqual(json.loads(http.inspect(URL,cb))["title"],"file9")
        self.assertEqual(len(self.requests),11)
        end=cb.directDiagnostic.call_args_list[-1].args[0].split("|")
        self.assertEqual(end[4:6],["200","10"])
        self.assertEqual(end[15],"success")

    def test_head_and_range_get_share_redirect_budget(self):
        cb=Mock();cb.cancelled.return_value=False
        for extra in (False,True):
            self.requests.clear()
            self.responses=[self.redirect("/head"+str(i)) for i in range(6)]+[Response(405)]
            self.responses += [self.redirect("/probe"+str(i)) for i in range(4+int(extra))]
            if extra:
                with self.assertRaises(http.DirectError) as err:http.inspect(URL,cb)
                self.assertEqual(err.exception.detail,"redirect_limit")
            else:
                self.responses.append(Response(206,size=12,range_header=f"bytes 0-11/{len(PAYLOAD)}"))
                self.assertEqual(json.loads(http.inspect(URL,cb))["formats"][0]["size"],len(PAYLOAD))
            self.assertEqual(len(self.requests),12)
            end=cb.directDiagnostic.call_args_list[-1].args[0].split("|")
            self.assertEqual(end[2:7],["probe","GET","302" if extra else "206","10","probe"])
            self.assertEqual(end[15],"redirect_limit" if extra else "success")

    def test_unsafe_destination_still_blocked_in_long_chain(self):
        self.responses=[self.redirect("/file"+str(i)+".mp4") for i in range(8)]
        self.responses.append(self.redirect("http://media.example.org/blocked.mp4"))
        with self.assertRaises(http.DirectError) as err:http.inspect(URL)
        self.assertEqual(err.exception.detail,"redirect_target_rejected")
        self.assertEqual(len(self.requests),9)
        self.assertTrue(all(u.startswith("https://") for u,_,_ in self.requests))

    def test_cancel_between_redirects(self):
        cb=Mock()
        cb.cancelled.side_effect=lambda:len(self.requests)>=1
        self.responses=[self.redirect("/next.mp4"),head()]
        with self.assertRaises(http.DirectError) as err:http.inspect(URL,cb)
        self.assertEqual(err.exception.detail,"cancelled")
        self.assertEqual(len(self.requests),1)

    def test_no_transfer_redirect_or_if_range_forwarding(self):
        self.responses=[self.redirect("https://cdn.example.org/file.mp4")]
        with self.assertRaises(http.DirectError):
            with http._open(URL,"GET",{"Range":"bytes=64-","If-Range":ETAG},allow_redirect=False):pass
        self.assertEqual(len(self.requests),1)

    def test_redirected_transfer_binds_destination(self):
        cb=Mock();cb.cancelled.return_value=False;cb.rateBytes.return_value=0
        target="https://cdn.example.org/file.mp4"
        with tempfile.TemporaryDirectory() as root:
            self.responses=[self.redirect(target),head(),Response(200,PAYLOAD)]
            file=Path(http.download(URL,http._format(),root,cb,live_rate=True))
            self.assertEqual(file.read_bytes(),PAYLOAD)
            self.assertEqual(self.requests[-1],(target,"GET",{}))
            saved=json.loads((Path(root)/"direct-meta.json").read_text())
            self.assertEqual(saved["target"],http._digest(target))
            self.assertNotIn("TEST_ONLY_123",json.dumps(saved))
            other="https://other.example.org/file.mp4"
            self.responses=[self.redirect(other),head(),Response(200,NEW)]
            self.assertEqual(Path(http.download(URL,http._format(),root,cb,live_rate=True)).read_bytes(),NEW)
            self.assertEqual(self.requests[-1],(other,"GET",{}))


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
