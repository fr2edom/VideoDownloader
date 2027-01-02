package ru.home.video;

public final class DirectHttpDiagnosticsTest {
 private static int passed;
 private static void check(boolean ok){if(!ok)throw new AssertionError("check "+(passed+1));passed++;}
 public static void main(String[] args){
  String record="1|end|head|HEAD|403|1|none|text/html|100|present|bytes|missing|strong|identity|missing|http_status";
  DirectHttpDiagnostics d=DirectHttpDiagnostics.parse(record);
  check(d!=null);check(d.failed());check(d.encode().equals(record));
  check(d.summary().contains("403"));check(d.summary().contains("Сервер отказал"));
  check(d.log().contains("http=403"));check(d.log().contains("redirects=1"));
  for(int n=0;n<=10;n++){
   String candidate=record.replace("|1|none","|"+n+"|none");
   check(DirectHttpDiagnostics.parse(candidate)!=null);
   check(DirectHttpDiagnostics.parse(candidate).log().contains("redirects="+n+" "));
  }
  check(d.description().contains("Content-Disposition: есть"));
  String probe="1|end|probe|GET|206|3|probe|video/mp4|12|missing|bytes|bytes:0-11/1000|strong|missing|missing|success";
  check(DirectHttpDiagnostics.parse(probe)!=null);
  check(!DirectHttpDiagnostics.parse(probe).failed());
  check(DirectHttpDiagnostics.describe(probe).contains("bytes:0-11/1000"));
  String request="1|request|head|HEAD|0|0|none|missing|missing|missing|missing|missing|missing|missing|missing|none";
  check(DirectHttpDiagnostics.parse(request)!=null);
  String redirect=record.replace("403","302").replace("http_status","redirect_target_rejected");
  check(DirectHttpDiagnostics.describe(redirect).contains("Адрес перенаправления"));
  check(DirectHttpDiagnostics.safeRecord("").isEmpty());
  String[] fields=record.split("\\|",-1);
  for(int i=0;i<fields.length;i++){
   String[] copy=fields.clone();copy[i]="https://secret.example/token=SECRET";
   String untrusted=String.join("|",copy);
   check(DirectHttpDiagnostics.safeRecord(untrusted).isEmpty());
   check(DirectHttpDiagnostics.describe(untrusted).isEmpty());
  }
  for(String raw:new String[]{record+"|SECRET",record.replace("403","900"),record.replace("|1|none","|11|none"),record.replace("|100|","|9999999999999|"),
        record.replace("http_status","none"),probe.replace("bytes:0-11/1000","bytes:0-1000/1000"),probe.replace("bytes:0-11/1000","bytes:0-11/SECRET"),
        request.replace("|0|0|none","|403|0|none"),record.replace("HEAD","GET"),record.replace("text/html","text/html\nSECRET")})
   check(DirectHttpDiagnostics.parse(raw)==null);
  EngineProbeResult old=EngineProbeResult.create("Прямой HTTPS (MP4)","permanent",0,"1.0.1",1000,10);
  check(old!=null&&old.direct.isEmpty());
  EngineProbeResult saved=EngineProbeResult.create("Прямой HTTPS (MP4)","permanent",0,"1.0.2",1000,10,record);
  check(saved.direct.equals(record));
  check(EngineProbeResult.create("RuTube","permanent",0,"2026.12.12",1000,10,record).direct.isEmpty());
  check(EngineProbeResult.create("Прямой HTTPS (MP4)","permanent",0,"1.0.2",1000,10,"SECRET").direct.isEmpty());
  System.out.println("Direct HTTP diagnostics: "+passed+" checks passed");
 }
}
