package ru.home.video;
import java.util.Objects;
public final class SearchSafetyTest {
 private static int passed;
 private static void eq(String what,Object expected,Object actual){if(!Objects.equals(expected,actual))throw new AssertionError(what+": "+actual+" != "+expected);passed++;}
 private static void collection(String url,String route){
  eq("route "+route,route,SearchDiagnostics.routeUrl(url));eq("reject collection","collection",SearchDiagnostics.preflight(url));
 }
 private static void accepted(String u){eq("allow eligible direct route","",SearchDiagnostics.preflight(u));}
 public static void main(String[] args){
  // Eight exact user-reported RUTUBE routes. No network or account required.
  collection("https://rutube.ru/channel/25902603/","channel");
  collection("https://rutube.ru/channel/639184/videos/","channel");
  collection("https://rutube.ru/channel/47836766/shorts/","channel");
  collection("https://rutube.ru/channel/25902603/playlists/","channel");
  collection("https://rutube.ru/u/statehistoricalmuseum/videos/","profile");
  collection("https://rutube.ru/plst/1803619/","playlist");
  collection("https://rutube.ru/tags/video/1800/","tag");
  collection("https://rutube.ru/video/person/313878/","person");
  collection("https://vkvideo.ru/playlist/-204353299_426","playlist");
  collection("https://vk.com/video/@mobidevices","profile");
  collection("https://vk.com/videos-82402911","channel");
  collection("https://ok.ru/group/12345/video","profile");
  collection("https://ok.ru/video/c12345","playlist");
  accepted("https://rutube.ru/video/61252f66097234a49ca314125fcadca5/");
  accepted("https://rutube.ru/shorts/61252f66097234a49ca314125fcadca5/");
  accepted("https://rutube.ru/play/embed/61252f66097234a49ca314125fcadca5");
  accepted("https://vkvideo.ru/video-17791956_456240206");
  accepted("https://vkvideo.ru/playlist/-212131631_-2/video-212131631_456240209");
  accepted("https://vk.com/videos-82402911?z=video-82402911_456239476");
  accepted("https://vk.com/feed?z=video-82402911_456239475");
  accepted("https://vkvideo.ru/video_ext.php?oid=-17791956&id=456240206&hash=value");
  accepted("https://vk.ru/live-30315369_456244956");
  accepted("https://ok.ru/video/12345");
  accepted("https://ok.ru/videoembed/12345");
  accepted("https://ok.ru/clip/-123/456");
  accepted("https://ok.ru/clips?owner_id=123&clip_id=456");
  eq("VK embedded route","video",SearchDiagnostics.routeUrl("https://vkvideo.ru/video_ext.php?oid=-1&id=2"));
  eq("VK z wrapper route","video",SearchDiagnostics.routeUrl("https://vk.com/videos-1?z=video-1_2"));
  for(String u:new String[]{"https://rutube.ru.example.test/video/1","https://user@rutube.ru/video/1","http://rutube.ru/video/1","not a URL","https://example.test/video/1"})eq("invalid URL","invalid",SearchDiagnostics.preflight(u));
  for(String reason:new String[]{"collection","dns","timeout","extractor_metadata","incompatible_formats","protected","worker_exit","queue_busy","extractor_error"})eq("new safe reason",reason,SearchDiagnostics.kind(reason));
  eq("unknown redacted","unknown",SearchDiagnostics.kind("https://secret.test/token"));
  SearchGate gate=new SearchGate();gate.begin(1);
  eq("current owns",true,gate.owns(1));eq("old can't close",false,gate.finish(0));
  eq("cancel closes exactly once",true,gate.finish(1));eq("duplicate finish ignored",false,gate.finish(1));
  gate.begin(2);eq("old callback won't release new",false,gate.finish(1));eq("new still active",true,gate.owns(2));
  boolean rejected=false;try{gate.begin(3);}catch(IllegalStateException e){rejected=true;}eq("no duplicate active gate",true,rejected);
  eq("new completes",true,gate.finish(2));
  long end=SearchGate.deadline(12345);eq("absolute deadline",72345L,end);
  eq("reserved cleanup",59000L,SearchGate.workRemaining(end,12345));
  eq("deadline cannot go negative",0L,SearchGate.workRemaining(end,end+1));
  eq("cleanup uses remaining time",500L,SearchGate.remaining(end,end-500));
  eq("drain bounded",15000L,SearchGate.DRAIN_MS);
  System.out.println("Search safety: "+passed+" checks passed");
 }
}
