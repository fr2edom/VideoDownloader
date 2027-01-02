package ru.home.video;

public final class EngineReleaseTest {
 private static int n;
 private static void eq(Object a,Object b){n++;if(!a.equals(b))throw new AssertionError("Expected "+a+" got "+b);}
 private static void check(boolean b){eq(true,b);}
 public static void main(String[] args){
  EngineReleaseChannel stable=EngineReleaseChannel.STABLE,nightly=EngineReleaseChannel.NIGHTLY;
  eq(stable,EngineReleaseChannel.from(null));eq(stable,EngineReleaseChannel.from("master"));eq(nightly,EngineReleaseChannel.from("nightly"));
  eq("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest",stable.api());
  eq("https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest",nightly.api());
  eq("https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12",stable.notesPage("2026.12.12"));
  eq("https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/tag/2026.12.22.232701",nightly.notesPage("2026.12.22.232701"));
  eq("https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/latest",nightly.notesPage("https://foreign.invalid/secret"));
  check(stable.validTag("2026.12.12"));check(stable.validTag("2026.12.12.1"));check(!stable.validTag("2026.02.29"));
  check(nightly.validTag("2026.12.22.232701"));check(nightly.validTag("2026.12.22.000000"));
  for(String tag:new String[]{"2026.12.22","2026.12.22.1","2026.12.22.240000","2026.12.22.236000","2026.12.22.235960","2026.12.22.232701.1","2026.12.22.232701\nsecret","2026.12.32.000000","2026.12.22.00000"})check(!nightly.validTag(tag));
  eq("newer",EngineCheckPolicy.updateStatus("2026.12.12","2026.12.22.232701"));
  long published=EngineReleaseResult.publicationTime("2026-12-22T23:34:13Z"),checked=1798875000000L;
  check(published>0);eq(0L,EngineReleaseResult.publicationTime("invalid"));eq(0L,EngineReleaseResult.publicationTime("https://private/token"));
  EngineReleaseResult result=EngineReleaseResult.create(nightly,"ok","2026.12.22.232701",published,checked,"2026.12.12");
  check(result!=null&&result.success());check(result.persistable());
  EngineReleaseResult restored=EngineReleaseResult.decode(nightly,result.encode());check(restored!=null);
  eq(result.tag,restored.tag);eq(result.published,restored.published);eq(result.checked,restored.checked);eq(result.installed,restored.installed);
  check(EngineReleaseResult.decode(stable,result.encode())==null);
  check(EngineReleaseResult.create(nightly,"ok","2026.12.12",published,checked,"")==null);
  check(EngineReleaseResult.create(stable,"ok","2026.12.12",0,checked,"")==null);
  check(EngineReleaseResult.create(stable,"ok","https://secret",published,checked,"")==null);
  check(EngineReleaseResult.create(stable,"custom secret","",0,checked,"")==null);
  check(EngineReleaseResult.decode(stable,"1;stable;ok;https://secret;1;2;") == null);
  result=EngineReleaseResult.create(stable,"network","https://private",published,checked,"bad\nprivate");
  eq("",result.tag);eq("",result.installed);eq(0L,result.published);check(!result.success());check(result.persistable());
  check(!result.encode().contains("private"));check(EngineReleaseResult.decode(stable,result.encode())!=null);
  EngineReleaseResult cooldown=EngineReleaseResult.create(stable,"cooldown","",0,checked,"");
  check(!cooldown.persistable());check(EngineReleaseResult.decode(stable,cooldown.encode())==null);
  EngineReleaseLimiter limiter=new EngineReleaseLimiter();
  check(limiter.claim(stable,0));check(!limiter.claim(nightly,1));limiter.release();
  check(!limiter.claim(stable,59999));check(limiter.claim(nightly,59999));limiter.release();
  check(limiter.claim(stable,60000));limiter.release();
  check(!limiter.claim(nightly,119998));check(limiter.claim(nightly,119999));limiter.release();
  check(!limiter.claim(null,120000));check(!limiter.claim(stable,-1));
  System.out.println("EngineRelease: "+n+"/"+n+" passed");
 }
}
