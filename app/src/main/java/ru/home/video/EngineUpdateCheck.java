package ru.home.video;

import android.os.SystemClock;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** Explicit release metadata check. No redirects, executable payloads or credentials. */
final class EngineUpdateCheck {
 private static final long DEADLINE=18000;
 private static final int MAX_BYTES=512*1024;
 private static final EngineReleaseLimiter LIMITER=new EngineReleaseLimiter();
 private EngineUpdateCheck(){}
 private static EngineReleaseResult result(EngineReleaseChannel channel,String status,String installed){
  return EngineReleaseResult.create(channel,status,"",0,System.currentTimeMillis(),installed);
 }
 static EngineReleaseResult check(EngineReleaseChannel channel,String installed){
  if(!LIMITER.claim(channel,SystemClock.elapsedRealtime()))return result(channel,"cooldown",installed);
  HttpsURLConnection connection=null;
  try{
   long deadline=SystemClock.elapsedRealtime()+DEADLINE;
   connection=(HttpsURLConnection)new URL(channel.api()).openConnection();
   connection.setInstanceFollowRedirects(false);
   connection.setConnectTimeout(8000);connection.setReadTimeout(8000);
   connection.setUseCaches(false);
   connection.setRequestProperty("Accept","application/vnd.github+json");
   connection.setRequestProperty("User-Agent","VidLode-EngineCenter");
   int status=connection.getResponseCode();
   if(status==403||status==429)return result(channel,"limited",installed);
   if(status!=200)return result(channel,"http",installed);
   if(connection.getContentLengthLong()>MAX_BYTES)return result(channel,"too_large",installed);
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=connection.getInputStream()){
    byte[] buffer=new byte[4096];int n;
    while(true){
     if(SystemClock.elapsedRealtime()>=deadline)return result(channel,"timeout",installed);
     n=in.read(buffer);if(n<0)break;
     if(bytes.size()+n>MAX_BYTES)return result(channel,"too_large",installed);
     bytes.write(buffer,0,n);
    }
   }
   if(SystemClock.elapsedRealtime()>=deadline)return result(channel,"timeout",installed);
   JSONObject metadata=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
   if(!Boolean.FALSE.equals(metadata.opt("draft"))||!Boolean.FALSE.equals(metadata.opt("prerelease")))return result(channel,"invalid",installed);
   EngineReleaseResult verified=EngineReleaseResult.create(channel,"ok",metadata.optString("tag_name",""),
     EngineReleaseResult.publicationTime(metadata.optString("published_at","")),System.currentTimeMillis(),installed);
   return verified==null?result(channel,"invalid",installed):verified;
  }catch(SocketTimeoutException e){return result(channel,"timeout",installed);}
  catch(org.json.JSONException e){return result(channel,"invalid",installed);}
  catch(Exception e){return result(channel,"network",installed);}
  finally{try{if(connection!=null)connection.disconnect();}finally{LIMITER.release();}}
 }
}
