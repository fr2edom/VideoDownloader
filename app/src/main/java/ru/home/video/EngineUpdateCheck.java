package ru.home.video;

import android.os.SystemClock;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** Explicit stable-release metadata check, not an installer. No redirects, executable payloads or credentials. */
final class EngineUpdateCheck {
 private static final String API="https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest";
 static final String RELEASE_PAGE="https://github.com/yt-dlp/yt-dlp/releases/latest";
 private static final long COOLDOWN=60000, DEADLINE=18000;
 private static final int MAX_BYTES=512*1024;
 private static long lastStart=-COOLDOWN;
 private static boolean running;
 private EngineUpdateCheck(){}
 private static synchronized boolean claim(){
  long now=SystemClock.elapsedRealtime();
  if(running||now-lastStart<COOLDOWN)return false;
  lastStart=now;running=true;return true;
 }
 private static synchronized void release(){running=false;}
 static String check(String installed){
  if(!claim())return "Повторная проверка доступна не чаще одного раза в минуту.";
  HttpsURLConnection connection=null;
  try{
   long deadline=SystemClock.elapsedRealtime()+DEADLINE;
   connection=(HttpsURLConnection)new URL(API).openConnection();
   connection.setInstanceFollowRedirects(false);
   connection.setConnectTimeout(8000);connection.setReadTimeout(8000);
   connection.setUseCaches(false);
   connection.setRequestProperty("Accept","application/vnd.github+json");
   connection.setRequestProperty("User-Agent","VidLode-EngineCenter");
   int status=connection.getResponseCode();
   if(status==403||status==429)return "GitHub ограничил доступ к API. Повторите позже.";
   if(status!=200)return "Не удалось проверить обновления (HTTP "+status+").";
   if(connection.getContentLengthLong()>MAX_BYTES)return "Ответ GitHub превышает допустимый размер.";
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=connection.getInputStream()){
    byte[] buffer=new byte[4096];int n;
    while(true){
     if(SystemClock.elapsedRealtime()>=deadline)return "Истекло время проверки обновлений.";
     n=in.read(buffer);if(n<0)break;
     if(bytes.size()+n>MAX_BYTES)return "Ответ GitHub превышает допустимый размер.";
     bytes.write(buffer,0,n);
    }
   }
   if(SystemClock.elapsedRealtime()>=deadline)return "Истекло время проверки обновлений.";
   JSONObject release=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
   String latest=release.optString("tag_name","");
   if(release.optBoolean("draft",true)||release.optBoolean("prerelease",true)||!EngineCheckPolicy.validTag(latest))
    return "GitHub не вернул подтверждённую стабильную версию.";
   String result;
   switch(EngineCheckPolicy.updateStatus(installed,latest)){
    case "newer":result="Доступна более новая версия.";break;
    case "current":result="Установлена актуальная стабильная версия.";break;
    case "ahead":result="Установленная версия новее опубликованной стабильной.";break;
    default:result="Сравнить с установленной версией не удалось.";
   }
   return "Последняя стабильная версия: "+latest+"\n"+result;
  }catch(Exception e){return "Не удалось проверить обновления. Проверьте подключение и повторите позже.";}
  finally{try{if(connection!=null)connection.disconnect();}finally{release();}}
 }
}
