package ru.home.video;

import java.time.Instant;

/** Structured metadata only. Persist no upstream body, URLs, credentials or exception strings. */
final class EngineReleaseResult {
 final EngineReleaseChannel channel;
 final String status,tag,installed;
 final long published,checked;
 private EngineReleaseResult(EngineReleaseChannel channel,String status,String tag,long published,long checked,String installed){
  this.channel=channel;this.status=status;this.tag=tag;this.published=published;this.checked=checked;this.installed=installed;
 }
 static long publicationTime(String iso){
  if(iso==null||iso.length()>40)return 0;
  try{long n=Instant.parse(iso).toEpochMilli();return validTime(n)?n:0;}catch(RuntimeException e){return 0;}
 }
 private static boolean validTime(long value){return value>0&&value<=253402300799999L;}
 static boolean validStatus(String status){
  if(status==null)return false;
  switch(status){
   case "ok":case "network":case "timeout":case "limited":case "http":case "invalid":case "too_large":case "cooldown":return true;
   default:return false;
  }
 }
 static EngineReleaseResult create(EngineReleaseChannel channel,String status,String tag,long published,long checked,String installed){
  if(channel==null||!validStatus(status)||!validTime(checked))return null;
  if("ok".equals(status)){
   if(!channel.validTag(tag)||!validTime(published))return null;
  }else{tag="";published=0;}
  return new EngineReleaseResult(channel,status,tag,published,checked,EngineCheckPolicy.versionToken(installed));
 }
 String encode(){return "1;"+channel.key+";"+status+";"+tag+";"+published+";"+checked+";"+installed;}
 static EngineReleaseResult decode(EngineReleaseChannel expected,String raw){
  if(raw==null||raw.length()>256)return null;
  String[] p=raw.split(";",-1);
  if(p.length!=7||!"1".equals(p[0])||expected==null||!expected.key.equals(p[1])||!validStatus(p[2])||"cooldown".equals(p[2]))return null;
  try{
   EngineReleaseResult r=create(expected,p[2],p[3],Long.parseLong(p[4]),Long.parseLong(p[5]),p[6]);
   return r!=null&&r.encode().equals(raw)?r:null;
  }catch(RuntimeException e){return null;}
 }
 boolean success(){return "ok".equals(status);}
 boolean persistable(){return !"cooldown".equals(status);}
 String message(){
  switch(status){
   case "ok":return "Метаданные релиза получены.";
   case "network":return "Не удалось связаться с GitHub. Проверьте сеть.";
   case "timeout":return "Истекло время проверки обновлений.";
   case "limited":return "GitHub ограничил доступ к API. Повторите позже.";
   case "http":return "GitHub вернул ошибку HTTP.";
   case "invalid":return "Ответ не содержит подтверждённых сведений о релизе выбранного канала.";
   case "too_large":return "Ответ GitHub превышает допустимый размер.";
   default:return "Проверка уже выполняется или ещё не прошла минута для этого канала.";
  }
 }
}
