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
   eq(url+" source",source,SearchDiagnostics.sourceUrl(url));
   eq(url+" preflight",reason,SearchDiagnostics.preflight(url));
   eq(url+" share",!reason.equals("invalid"),SearchDiagnostics.acceptsSharedLink(url));
  }
  eq("YouTube label","YouTube",SearchDiagnostics.sourceName("youtu.be"));
  eq("Vimeo label","Vimeo",SearchDiagnostics.sourceName("player.vimeo.com"));
  eq("Dailymotion label","Dailymotion",SearchDiagnostics.sourceName("dai.ly"));
  eq("legacy label","VK Видео",SearchDiagnostics.sourceName("vkvideo.ru"));
  eq("shorts route","shorts",SearchDiagnostics.routeUrl("https://youtube.com/shorts/AbCdEf123_-"));
  eq("short link route","share",SearchDiagnostics.routeUrl("https://youtu.be/AbCdEf123_-"));
  for(String kind:new String[]{"js_runtime_missing","js_ejs_missing","js_runtime_error","auth_required","video_unavailable","geo_restricted"}){
   eq("bounded reason",kind,SearchDiagnostics.kind(kind));
   eq("specific localized message",false,SearchDiagnostics.message(kind).equals(SearchDiagnostics.message("extractor_error")));
  }
  System.out.println("Source policy: "+passed+" checks passed");
 }
}

