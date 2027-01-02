package ru.home.video;

import java.nio.file.Files;
import java.nio.file.Path;

public final class SourcePolicyTest {
 private static int passed;
 private static void eq(String context,Object expected,Object actual){
  if(!expected.equals(actual))throw new AssertionError(context+": expected "+expected+", got "+actual);
  passed++;
 }
 public static void main(String[] args)throws Exception{
  for(String row:Files.readAllLines(Path.of("tests/source_policy_vectors.tsv"))){
   if(row.startsWith("#")||row.isEmpty())continue;
   String[] fields=row.split("\t",-1);
   String url=fields[0],source=fields[1],reason=fields[2].equals("-")?"":fields[2];
   // Legacy extractor recognition is unchanged; these two unknown hosts
   // are now direct HTTPS metadata candidates, not claimed video sources.
   if(url.equals("https://example.org/video/123456")||url.equals("https://fakevimeo.com/123456")){
    source="http-direct";reason="";
   }
   eq(url+" source",source,SearchDiagnostics.sourceUrl(url));
   eq(url+" preflight",reason,SearchDiagnostics.preflight(url));
   String operation="invalid".equals(reason)?reason:"youtube".equals(source)?"source_deferred":"dailymotion".equals(source)?"source_removed":reason;
   eq(url+" operation preflight",operation,SearchDiagnostics.operationPreflight(url));
   eq(url+" share",!reason.equals("invalid"),SearchDiagnostics.acceptsSharedLink(url));
  }
  for(String row:Files.readAllLines(Path.of("tests/direct_policy_vectors.tsv"))){
   String[] fields=row.split("\\t",-1);boolean expected="yes".equals(fields[1]);
   eq("direct route",expected,SearchDiagnostics.directUrl(fields[0]));
   if(expected){
    eq("direct source","http-direct",SearchDiagnostics.sourceUrl(fields[0]));
    eq("direct preflight","",SearchDiagnostics.operationPreflight(fields[0]));
    eq("direct share",true,SearchDiagnostics.acceptsSharedLink(fields[0]));
   }
  }
  eq("deferred reason","source_deferred",SearchDiagnostics.kind("source_deferred"));
  eq("deferred message",true,SearchDiagnostics.message("source_deferred").contains("приостановлена"));
  eq("YouTube label","YouTube",SearchDiagnostics.sourceName("youtu.be"));
  eq("Vimeo label","Vimeo",SearchDiagnostics.sourceName("player.vimeo.com"));
  eq("Dailymotion historical label","Dailymotion",SearchDiagnostics.sourceName("dai.ly"));
  eq("TikTok label","TikTok",SearchDiagnostics.sourceName("vm.tiktok.com"));
  eq("removed reason","source_removed",SearchDiagnostics.kind("source_removed"));
  eq("removed message",true,SearchDiagnostics.message("source_removed").contains("Dailymotion"));
  eq("TikTok direct route","video",SearchDiagnostics.routeUrl("https://www.tiktok.com/@sample/video/123"));
  eq("TikTok short route","share",SearchDiagnostics.routeUrl("https://vt.tiktok.com/ZExample2/"));
  eq("TikTok collection route","collection",SearchDiagnostics.routeUrl("https://www.tiktok.com/@sample"));
  eq("legacy label","VK Видео",SearchDiagnostics.sourceName("vkvideo.ru"));
  eq("shorts route","shorts",SearchDiagnostics.routeUrl("https://youtube.com/shorts/AbCdEf123_-"));
  eq("short link route","share",SearchDiagnostics.routeUrl("https://youtu.be/AbCdEf123_-"));
  for(String kind:new String[]{"js_runtime_missing","js_ejs_missing","js_runtime_error","auth_required","bot_verification","age_restricted","members_only","youtube_skipped","video_unavailable","geo_restricted"}){
   eq("bounded reason",kind,SearchDiagnostics.kind(kind));
   eq("specific localized message",false,SearchDiagnostics.message(kind).equals(SearchDiagnostics.message("extractor_error")));
  }
  eq("bot verification restricted",true,SearchDiagnostics.accessRestricted("bot_verification"));
  eq("age restriction distinct",true,SearchDiagnostics.accessRestricted("age_restricted"));
  eq("timeout retryable",false,SearchDiagnostics.accessRestricted("timeout"));
  eq("blocked YouTube skipped",true,SearchDiagnostics.skipYouTubeAfterVerification(true,"https://youtu.be/AbCdEf123_-"));
  eq("ordinary YouTube searched",false,SearchDiagnostics.skipYouTubeAfterVerification(false,"https://youtu.be/AbCdEf123_-"));
  eq("VK continues",false,SearchDiagnostics.skipYouTubeAfterVerification(true,"https://vkvideo.ru/video-1_2"));
  eq("collection preflight preserved",false,SearchDiagnostics.skipYouTubeAfterVerification(true,"https://youtube.com/playlist?list=PLabc"));
  eq("all failed", "all_failed",SearchDiagnostics.batchOutcome("success",0,8));
  eq("partial outcome","partial",SearchDiagnostics.batchOutcome("success",4,4));
  eq("success outcome","success",SearchDiagnostics.batchOutcome("success",8,0));
  eq("cancellation preserved","cancelled",SearchDiagnostics.batchOutcome("cancelled",4,0));
  eq("runtime pass","pass",SearchDiagnostics.runtimeCheck("pass"));
  eq("runtime unknown sanitized","unknown",SearchDiagnostics.runtimeCheck("https://example.com/token"));
  String canonical="https://www.youtube.com/watch?v=AbCdEf123_-";
  for(String u:new String[]{canonical,"https://youtu.be/AbCdEf123_-?si=token","https://m.youtube.com/watch?list=PLabc&v=AbCdEf123_-","https://youtube.com/shorts/AbCdEf123_-/","https://youtube.com/embed/AbCdEf123_-"}){
   eq("external canonical",canonical,SearchDiagnostics.youtubeVideoUrl(u));
   eq("YouTube deadline",30000L,SearchGate.deadline(0,u));
   eq("YouTube attempts",2,SearchDiagnostics.attemptLimit(u));
  }
  for(String u:new String[]{"","https://youtube.com/","https://youtube.com/playlist?list=abc","https://youtube.com.evil.test/watch?v=AbCdEf123_-","https://user@youtube.com/watch?v=AbCdEf123_-","https://youtube.com/watch?v=AbCdEf123_-&v=AbCdEf123_-"})eq("no fallback or untrusted link","",SearchDiagnostics.youtubeVideoUrl(u));
  eq("legacy deadline",60000L,SearchGate.deadline(0,"https://rutube.ru/video/example"));
  eq("legacy attempts",3,SearchDiagnostics.attemptLimit("https://rutube.ru/video/example"));
  eq("engine phase label","Проверка локального движка YouTube…",SearchDiagnostics.searchStage(canonical,0));
  eq("attempt label","Получение информации: попытка 2 из 2",SearchDiagnostics.searchStage(canonical,2));
  eq("YouTube timeout label",true,SearchDiagnostics.messageFor("timeout",canonical).contains("30 с"));
  eq("legacy timeout label",true,SearchDiagnostics.messageFor("timeout","https://rutube.ru/video/example").contains("60 с"));
  System.out.println("Source policy: "+passed+" checks passed");
 }
}

