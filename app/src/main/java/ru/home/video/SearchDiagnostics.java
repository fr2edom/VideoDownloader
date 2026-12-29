package ru.home.video;
import java.util.Locale;
/** Safe, finite error labels: never persist URL, path, title, tokens or exception message. */
final class SearchDiagnostics {
 static String kind(String value){
  if(value==null)return "unknown";
  switch(value){case "unsupported":case "no_formats":case "transient":case "permanent":case "cancelled":case "invalid":return value;default:return "unknown";}
 }
 private static boolean host(String h,String d){return h.equals(d)||h.endsWith("."+d);}
 static String source(String host){
  String h=host==null?"":host.toLowerCase(Locale.ROOT);
  if(host(h,"vk.ru")||host(h,"vk.com")||host(h,"vkvideo.ru"))return "vk";
  if(host(h,"ok.ru"))return "ok";
  if(host(h,"rutube.ru"))return "rutube";
  return "other";
 }
 static String route(String path){
  String p=path==null?"":path.toLowerCase(Locale.ROOT);
  if(p.matches("^/clips?(?:[/0-9-].*)?$"))return "clip";
  if(p.matches("^/(?:video|videos|videoembed)(?:[/0-9-].*)?$"))return "video";
  if(p.matches("^/shorts?(?:/.*)?$"))return "shorts";
  if(p.matches("^/(?:s|share|redirect)(?:/.*)?$"))return "share";
  if(p.matches("^/wall(?:[/0-9-].*)?$"))return "wall";
  return "other";
 }
 static String message(String reason){
  switch(kind(reason)){
   case "unsupported":return "Этот формат ссылки не распознан. Проверьте ссылку и доступность видео в браузере.";
   case "no_formats":return "Не найден совместимый формат видео.";
   case "transient":return "Временная ошибка соединения. Повторите поиск позже.";
   case "permanent":return "Источник недоступен или получена постоянная ошибка. Проверьте ссылку и журнал.";
   case "cancelled":return "Поиск отменён.";
   case "invalid":return "Введите поддерживаемую HTTPS-ссылку на видео.";
   default:return "Не удалось получить информацию о видео. Сохраните диагностический журнал.";
  }
 }
}
