package ru.home.video;

public final class EngineHistoryTest {
 private static int n;
 private static void eq(Object a,Object b){n++;if(!a.equals(b))throw new AssertionError("Expected "+a+" but got "+b);}
 private static void check(boolean b){eq(true,b);}
 public static void main(String[] args){
  EngineTrace e=new EngineTrace();eq(false,e.selected);eq("",e.first);eq("",e.last);eq(false,e.partial);
  e=e.observe("yt-dlp","2026.12.12");eq(true,e.selected);eq("2026.12.12",e.first);eq("2026.12.12",e.last);eq(false,e.changed);eq(false,e.partial);
  e=e.observe("yt-dlp","2026.12.12");eq(false,e.changed);
  e=e.observe("yt-dlp","2027.01.01");eq(true,e.changed);eq("2026.12.12",e.first);eq("2027.01.01",e.last);
  e=EngineTrace.decode(e.encode());eq(true,e.changed);eq("2027.01.01",e.last);eq("2026.12.12",e.first);
  e=e.observe("yt-dlp","bad\nSECRET");eq("",e.last);eq(true,e.partial);check(!e.encode().contains("SECRET"));
  e=e.observe("yt-dlp","2026.12.12");eq(true,e.changed);eq(true,e.partial);
  eq(false,EngineTrace.decode("1;1;https://secret;unknown;0;0").selected);
  eq(false,EngineTrace.decode("1;1;2026.12.12;2027.01.01;0;0").selected);
  eq(false,EngineTrace.decode("1;0;2026.12.12;2026.12.12;0;0").selected);
  eq(true,new EngineTrace().legacy().observe("yt-dlp","2026.12.12").partial);
  eq(false,new EngineTrace().observe("unknown","2026.12.12").selected);
  EngineTrace previous=EngineTrace.decode("1;1;2026.12.12;2026.12.12;0;0");eq("yt-dlp",previous.lastId);eq("2026.12.12",previous.last);
  EngineTrace direct=new EngineTrace().observe("http-direct","1.0.0");
  eq("http-direct",direct.firstId);eq("http-direct",direct.lastId);eq("1.0.0",direct.last);
  direct=EngineTrace.decode(direct.encode());eq("http-direct",direct.lastId);
  EngineTrace mixed=previous.observe("http-direct","1.0.0");eq(true,mixed.changed);eq("yt-dlp",mixed.firstId);eq("http-direct",EngineTrace.decode(mixed.encode()).lastId);
  eq(false,EngineTrace.decode("2;1;yt-dlp;2026.12.12;secret;1.0.0;1;0").selected);
  eq("Прямой HTTPS (MP4)",EngineCheckPolicy.sourceLabel("https://media.example.org/clip.mp4"));
  check(EngineProbeResult.create("Прямой HTTPS (MP4)","success",1,"1.0.0",1000,100)!=null);
  DownloadMetrics old=DownloadMetrics.decode("1|1|0|100|0|200|0|300|50|10.0|2|5|10");
  eq(false,old.engineTrace().selected);old.markPriorEngineSessions();eq(true,old.engineTrace().partial);
  old.engineSelected("yt-dlp","2026.12.12",2000);eq(true,old.engineTrace().selected);
  DownloadMetrics restored=DownloadMetrics.decode(old.encode(3000));restored.restoreEngineTrace(old.engineTrace().encode());
  eq(100L,restored.snapshot(3000).loaded);eq(2L,restored.snapshot(3000).retries);eq("2026.12.12",restored.engineTrace().last);eq(true,restored.engineTrace().partial);
  restored.restoreEngineTrace("broken");eq(100L,restored.snapshot(3000).loaded);eq(false,restored.engineTrace().selected);
  EngineProbeResult result=EngineProbeResult.create("RuTube","success",35,"2026.12.12",1000,2510);
  eq("Успешно",result.state());eq(35,result.formats);eq(2510L,result.elapsed);eq("2026.12.12",result.version);
  result=EngineProbeResult.create("RuTube","success",0,"",1000,-10);eq("Ошибка",result.state());eq("no_formats",result.reason);eq(0L,result.elapsed);
  result=EngineProbeResult.create("RuTube","SECRET https://url",5,"https://secret",1000,999999);eq("unknown",result.reason);eq(0,result.formats);eq("",result.version);eq(120000L,result.elapsed);
  eq("Отменено",EngineProbeResult.create("Vimeo","cancelled",0,"",1000,0).state());
  eq("Не поддерживается",EngineProbeResult.create("YouTube","source_deferred",0,"",1000,0).state());
  eq("Ошибка",EngineProbeResult.create("TikTok","timeout",0,"",1000,0).state());
  check(EngineProbeResult.create("untrusted title","success",1,"2026.12.12",1000,0)==null);
  check(EngineProbeResult.create("RuTube","success",1,"2026.12.12",0,0)==null);
  for(String label:new String[]{"VK Клипы","VK Видео (тип ссылки: видео)","VK Видео (тип ссылки: другой)","OK Клипы","OK Видео (тип ссылки: видео)","OK Видео (тип ссылки: другой)","RuTube","Vimeo","TikTok","YouTube","Dailymotion","Неизвестный источник"})check(EngineCheckPolicy.knownSourceLabel(label));
  System.out.println("EngineHistory: "+n+"/"+n+" passed");
 }
}
