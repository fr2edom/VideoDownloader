package ru.home.video;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only finite diagnostic labels and validated stable release tags can enter reports. */
final class EngineCheckPolicy {
 private static final Pattern TAG=Pattern.compile("([0-9]{4})\\.([0-9]{2})\\.([0-9]{2})(?:\\.([0-9]{1,6}))?");
 private EngineCheckPolicy(){}
 private static long releaseNumber(String tag){
  Matcher m=TAG.matcher(tag==null?"":tag);
  if(!m.matches())return -1;
  try{
   LocalDate date=LocalDate.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)));
   if(date.getYear()<2000)return -1;
   return date.toEpochDay()*1000000L+(m.group(4)==null?0:Integer.parseInt(m.group(4)));
  }catch(RuntimeException e){return -1;}
 }
 static String versionToken(String v){
  return v!=null&&v.matches("[A-Za-z0-9][A-Za-z0-9._+\\-]{0,79}")?v:"";
 }
 static boolean knownSourceLabel(String label){
  if(label==null)return false;
  switch(label){
   case "VK Клипы":case "VK Видео (тип ссылки: видео)":case "VK Видео (тип ссылки: другой)":
   case "OK Клипы":case "OK Видео (тип ссылки: видео)":case "OK Видео (тип ссылки: другой)":
   case "Прямой HTTPS (MP4)":case "RuTube":case "Vimeo":case "TikTok":case "YouTube":case "Dailymotion":case "Неизвестный источник":return true;
   default:return false;
  }
 }
 static boolean validTag(String tag){return releaseNumber(tag)>=0;}
 static String updateStatus(String installed,String latest){
  long local=releaseNumber(installed),remote=releaseNumber(latest);
  if(local<0||remote<0)return "unknown";
  return remote>local?"newer":remote==local?"current":"ahead";
 }
 static String sourceLabel(String url){
  String route=SearchDiagnostics.routeUrl(url);
  switch(SearchDiagnostics.sourceUrl(url)){
   case "http-direct":return "Прямой HTTPS (MP4)";
   case "vk":return "clip".equals(route)?"VK Клипы":"VK Видео (тип ссылки: "+(route.equals("video")?"видео":"другой")+")";
   case "ok":return "clip".equals(route)?"OK Клипы":"OK Видео (тип ссылки: "+(route.equals("video")?"видео":"другой")+")";
   case "rutube":return "RuTube";
   case "vimeo":return "Vimeo";
   case "tiktok":return "TikTok";
   case "youtube":return "YouTube";
   case "dailymotion":return "Dailymotion";
   default:return "Неизвестный источник";
  }
 }
 static String probeStatus(String reason,int formats){
  if("success".equals(reason)&&formats>0)return "Метаданные и доступные форматы получены: "+formats+". Загрузка не проверялась.";
  switch(SearchDiagnostics.kind(reason)){
   case "invalid":case "unsupported":case "collection":case "source_deferred":case "source_removed":
    return "Не поддерживается: "+SearchDiagnostics.message(reason);
   case "dns":case "transient":case "permanent":case "timeout":case "video_unavailable":case "geo_restricted":
    return "Доступность не подтверждена: "+SearchDiagnostics.message(reason);
   case "cancelled":return "Проверка отменена.";
   default:return "Ошибка проверки: "+SearchDiagnostics.message("success".equals(reason)?"no_formats":reason);
  }
 }
}
