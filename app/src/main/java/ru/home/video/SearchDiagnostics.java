package ru.home.video;

import java.net.URI;
import java.util.Locale;

/** Classify link shapes without contacting providers; persist only finite labels. */
final class SearchDiagnostics {
 static String kind(String value){
  if(value==null)return "unknown";
  switch(value){
   case "unsupported":case "no_formats":case "incompatible_formats":case "collection":
   case "dns":case "timeout":case "transient":case "permanent":case "cancelled":case "invalid":
   case "extractor_metadata":case "extractor_error":case "protected":case "worker_exit":
   case "queue_busy":case "no_full_video":return value;
   default:return "unknown";
  }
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
 private static URI parse(String value){
  try{return new URI(value==null?"":value.trim());}catch(Exception e){return null;}
 }
 private static String route(URI uri){
  if(uri==null)return "other";
  String p=uri.getPath()==null?"":uri.getPath().toLowerCase(Locale.ROOT),site=source(uri.getHost());
  String q=uri.getQuery()==null?"":uri.getQuery().toLowerCase(Locale.ROOT);
  if("rutube".equals(site)){
   if(p.matches("^/video/person(?:/.*)?$"))return "person";
   if(p.matches("^/tags(?:/.*)?$"))return "tag";
   if(p.matches("^/(?:plst|playlist|playlists)(?:/.*)?$"))return "playlist";
   if(p.matches("^/channel(?:/.*)?$"))return "channel";
   if(p.matches("^/u(?:/.*)?$"))return "profile";
  }
  if("vk".equals(site)){
   // Nested direct video or z=video references are not collection-only links.
   if(p.matches(".*/(?:video|clip)-?[0-9]+_[0-9]+/?$")||q.matches(".*(?:^|&)z=(?:video|clip)-?[0-9]+_[0-9]+(?:[/?&].*)?$"))return p.contains("/clip")||q.contains("z=clip")?"clip":"video";
   if(p.matches("^/playlist(?:/.*)?$"))return "playlist";
   if(p.matches("^/(?:video|videos|clips)/@[^/]+(?:/.*)?$")||p.matches("^/@[^/]+(?:/.*)?$"))return "profile";
   if(p.matches("^/(?:videos|clips)(?:-?[0-9]+)?/?$")||p.matches("^/video/?$"))return "channel";
   if(p.matches("^/video_ext\\.php/?$"))return "video";
   if(p.matches("^/live-?[0-9]+_[0-9]+/?$"))return "live";
  }
  if("ok".equals(site)){
   if(p.matches("^/(?:profile|group)/[^/]+/(?:video|videos|clips)(?:/.*)?$"))return "profile";
   if(p.matches("^/(?:video/c[^/]+|playlist|playlists)(?:/.*)?$"))return "playlist";
   if(p.matches("^/videos?/?$")&&q.isEmpty())return "channel";
  }
  return route(p);
 }
 static String sourceUrl(String value){URI u=parse(value);return u==null?"other":source(u.getHost());}
 static String routeUrl(String value){return route(parse(value));}
 /** Empty result means pass to the extractor, not guaranteed provider support. */
 static String preflight(String value){
  URI u=parse(value);
  if(u==null||!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||"other".equals(source(u.getHost())))return "invalid";
  switch(route(u)){case "channel":case "playlist":case "tag":case "profile":case "person":return "collection";default:return "";}
 }
 static String message(String reason){
  switch(kind(reason)){
   case "collection":return "Это канал, профиль, плейлист или подборка. Сейчас выберите ссылку на отдельное видео.";
   case "unsupported":return "Этот формат ссылки не распознан. Откройте само видео и скопируйте его ссылку.";
   case "no_formats":return "Источник не вернул доступных форматов видео.";
   case "incompatible_formats":return "Медиа найдено, но нет доступного поддерживаемого формата.";
   case "no_full_video":return "Нет видео со звуком для пакетного добавления. Проверьте форматы отдельно.";
   case "protected":return "Источник сообщил о защите видео. Скачивание недоступно.";
   case "dns":return "Не удалось определить адрес сервера (DNS). Проверьте подключение и повторите поиск.";
   case "timeout":return "Истекло время поиска (до 60 с на одну ссылку). Повторите позже.";
   case "transient":return "Временная ошибка соединения. Повторите поиск позже.";
   case "permanent":return "Источник недоступен или получена постоянная ошибка. Проверьте ссылку и журнал.";
   case "extractor_metadata":return "Источник не вернул необходимые метаданные видео. Повторите позже или выберите другое видео.";
   case "extractor_error":return "Обработчик источника не смог извлечь видео. Проверьте ссылку.";
   case "worker_exit":return "Процесс поиска завершился. Можно повторить поиск без перезапуска приложения.";
   case "queue_busy":return "Текущая загрузка не успела остановиться. Поиск отменён; попробуйте позже.";
   case "cancelled":return "Поиск отменён.";
   case "invalid":return "Введите поддерживаемую HTTPS-ссылку на видео.";
   default:return "Не удалось получить информацию о видео. Сохраните диагностический журнал.";
  }
 }
}
