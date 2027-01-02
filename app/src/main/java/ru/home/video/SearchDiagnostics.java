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
   case "queue_busy":case "no_full_video":
   case "js_runtime_missing":case "js_ejs_missing":case "js_runtime_error":
   case "auth_required":case "bot_verification":case "age_restricted":case "members_only":
   case "source_removed":case "source_deferred":case "youtube_skipped":case "video_unavailable":case "geo_restricted":return value;
   default:return "unknown";
  }
 }
 private static boolean host(String h,String d){return h.equals(d)||h.endsWith("."+d);}
 static String source(String host){
  String h=host==null?"":host.toLowerCase(Locale.ROOT);
  if(host(h,"vk.ru")||host(h,"vk.com")||host(h,"vkvideo.ru"))return "vk";
  if(host(h,"ok.ru"))return "ok";
  if(host(h,"rutube.ru"))return "rutube";
  if(h.equals("youtube.com")||h.equals("www.youtube.com")||h.equals("m.youtube.com")||h.equals("youtu.be"))return "youtube";
  if(h.equals("vimeo.com")||h.equals("www.vimeo.com")||h.equals("player.vimeo.com"))return "vimeo";
  if(h.equals("tiktok.com")||h.equals("www.tiktok.com")||h.equals("m.tiktok.com")||h.equals("vm.tiktok.com")||h.equals("vt.tiktok.com"))return "tiktok";
  if(h.equals("dailymotion.com")||h.equals("www.dailymotion.com")||h.equals("m.dailymotion.com")||h.equals("dai.ly"))return "dailymotion";
  return "other";
 }
 static String sourceName(String host){
  switch(source(host)){
   case "vk":return "VK Видео";
   case "ok":return "OK.ru";
   case "rutube":return "Rutube";
   case "youtube":return "YouTube";
   case "vimeo":return "Vimeo";
   case "tiktok":return "TikTok";
   case "dailymotion":return "Dailymotion";
   default:return host==null?"":host.toLowerCase(Locale.ROOT);
  }
 }
 private static boolean newSource(String site){
  return "youtube".equals(site)||"vimeo".equals(site)||"dailymotion".equals(site)||"tiktok".equals(site);
 }
 private static String newRoute(URI uri,String site){
  String p=uri.getRawPath(),h=uri.getHost().toLowerCase(Locale.ROOT);
  if(p==null)p="";
  switch(site){
   case "youtube":
    if(h.equals("youtu.be"))return p.matches("/[A-Za-z0-9_-]{11}/?")?"share":"other";
    if(p.equals("/watch")||p.equals("/watch/")){
     String query=uri.getRawQuery();int count=0;boolean valid=false;
     if(query!=null)for(String part:query.split("&",-1))if(part.startsWith("v=")){count++;valid=part.substring(2).matches("[A-Za-z0-9_-]{11}");}
     return count==1&&valid?"video":"other";
    }
    if(p.matches("/shorts/[A-Za-z0-9_-]{11}/?"))return "shorts";
    if(p.matches("/embed/[A-Za-z0-9_-]{11}/?"))return "video";
    if(p.matches("/playlist(?:/.*)?"))return "playlist";
    if(p.matches("/(?:channel|user|c|@[^/]+)(?:/.*)?"))return "profile";
    return "other";
   case "vimeo":
    if(h.equals("player.vimeo.com"))return p.matches("/video/[0-9]+/?")?"video":"other";
    if(p.matches("/[0-9]+/?"))return "video";
    if(p.matches("/(?:channels|showcase|album|groups|user[0-9]+)(?:/.*)?"))return "collection";
    return "other";
   case "tiktok":
    if(h.equals("vm.tiktok.com")||h.equals("vt.tiktok.com"))return p.matches("/[A-Za-z0-9_]+/?")?"share":"other";
    if((h.equals("tiktok.com")||h.equals("www.tiktok.com"))&&p.matches("/t/[A-Za-z0-9_]+/?"))return "share";
    if(p.matches("/(?:@[A-Za-z0-9_.-]+/video|share/video|embed)/[0-9]+/?"))return "video";
    if(p.matches("/@[A-Za-z0-9_.-]+/?")||p.matches("/(?:@[A-Za-z0-9_.-]+/collection|tag|music|sticker|discover)(?:/.*)?"))return "collection";
    return "other";
   case "dailymotion":
    if(h.equals("dai.ly"))return p.matches("/[A-Za-z0-9]+/?")?"share":"other";
    if(p.matches("/(?:embed/)?video/[A-Za-z0-9]+(?:_[^/]+)?/?"))return "video";
    if(p.matches("/(?:playlist|user|channel)(?:/.*)?"))return "collection";
    return "other";
   default:return "other";
  }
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
  if(newSource(site))return newRoute(uri,site);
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
 static boolean directUrl(String value){
  if(value==null||value.length()>4096)return false;
  for(int i=0;i<value.length();i++)if(value.charAt(i)<33||value.charAt(i)>126)return false;
  URI u=parse(value);if(u==null||!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null
    ||(u.getPort()!=-1&&u.getPort()!=443)||u.getRawFragment()!=null)return false;
  String h=u.getHost().toLowerCase(Locale.ROOT),p=u.getRawPath();
  if(h.length()>253||!h.matches("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")||!"other".equals(source(h)))return false;
  for(String blocked:new String[]{"youtube.com","youtu.be","youtube-nocookie.com","googlevideo.com","ytimg.com","dailymotion.com","dai.ly","dmcdn.net","vk.ru","vk.com","vkvideo.ru","ok.ru","rutube.ru","vimeo.com","tiktok.com"})
   if(host(h,blocked)||h.startsWith(blocked+".")||h.contains("."+blocked+"."))return false;
  if(h.matches(".*\\.(local|localhost|internal|onion|invalid|test|example|home)"))return false;
  if(p==null)return false;
  p=p.toLowerCase(Locale.ROOT);
  if(p.endsWith(".mp4"))return true;
  String clean=p.replaceAll("/+$",""),leaf=clean.substring(clean.lastIndexOf('/')+1);
  return !leaf.isEmpty()&&!leaf.contains(".")&&!leaf.contains("%2e");
 }
 static String sourceUrl(String value){URI u=parse(value);return directUrl(value)?"http-direct":u==null?"other":source(u.getHost());}
 static String routeUrl(String value){return directUrl(value)?"direct-file":route(parse(value));}
 /** Share and clipboard use the same host validation as manual and batch search. */
 private static boolean validSourceUri(URI u){
  return u!=null&&"https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null
   &&(u.getPort()==-1||u.getPort()==443)&&!"other".equals(source(u.getHost()));
 }
 static boolean acceptsSharedLink(String value){return directUrl(value)||validSourceUri(parse(value));}
 /** Empty result means pass to the extractor, not guaranteed provider support. */
 static String preflight(String value){
  if(directUrl(value))return "";
  URI u=parse(value);
  if(!validSourceUri(u))return "invalid";
  switch(route(u)){
   case "channel":case "playlist":case "tag":case "profile":case "person":case "collection":return "collection";
   case "other":return newSource(source(u.getHost()))?"unsupported":"";
   default:return "";
  }
 }
 /** Availability is separate from route recognition so historical links can still be displayed. */
 static String operationPreflight(String value){
  String reason=preflight(value);
  if("invalid".equals(reason))return reason;
  String site=sourceUrl(value);
  if("youtube".equals(site))return "source_deferred";
  if("dailymotion".equals(site))return "source_removed";
  return reason;
 }
 /** Canonical public video link for external playback or copying; never fall back silently to the homepage. */
 static String youtubeVideoUrl(String value){
  URI u=parse(value);
  if(u==null||!"youtube".equals(source(u.getHost()))||!preflight(value).isEmpty())return "";
  String p=u.getRawPath(),id="";
  if(p.equals("/watch")||p.equals("/watch/")){
   for(String part:u.getRawQuery().split("&",-1))if(part.startsWith("v="))id=part.substring(2);
  }else{
   if(p.endsWith("/"))p=p.substring(0,p.length()-1);
   id=p.substring(p.lastIndexOf('/')+1);
  }
  return id.matches("[A-Za-z0-9_-]{11}")?"https://www.youtube.com/watch?v="+id:"";
 }
 static int attemptLimit(String url){return directUrl(url)?1:"youtube".equals(sourceUrl(url))?2:3;}
 static String searchStage(String url,int n){
  return directUrl(url)?"Проверка заголовков прямого файла…":n==0?"Проверка локального движка YouTube…":"Получение информации: попытка "+n+" из "+attemptLimit(url);
 }
 static String messageFor(String reason,String url){
  if("timeout".equals(kind(reason))&&"youtube".equals(sourceUrl(url)))return "Истекло время проверки YouTube (до 30 с). Попробуйте позже.";
  return message(reason);
 }
 static boolean accessRestricted(String reason){
  switch(kind(reason)){case "bot_verification":case "auth_required":case "age_restricted":case "members_only":return true;default:return false;}
 }
 static boolean skipYouTubeAfterVerification(boolean blocked,String url){
  return blocked&&"youtube".equals(sourceUrl(url))&&preflight(url).isEmpty();
 }
 static String batchOutcome(String terminal,int found,int errors){
  if(!"success".equals(terminal))return terminal;
  return errors==0?"success":found==0?"all_failed":"partial";
 }
 static String runtimeCheck(String value){
  if(value==null)return "unknown";
  switch(value){case "pass":case "runtime_missing":case "runtime_error":case "ejs_missing":case "ejs_error":return value;default:return "unknown";}
 }
 static String runtimeMessage(String value){
  switch(runtimeCheck(value)){
   case "pass":return "QuickJS: работает\nEJS: инициализация успешна";
   case "runtime_missing":return "QuickJS: исполняемый файл недоступен\nEJS: не проверен";
   case "runtime_error":return "QuickJS: запуск или тест не пройден\nEJS: не проверен";
   case "ejs_missing":return "QuickJS: работает\nEJS: модуль отсутствует";
   case "ejs_error":return "QuickJS: работает\nEJS: тест не пройден";
   default:return "Проверка не завершена";
  }
 }
 static String message(String reason){
  switch(kind(reason)){
   case "source_removed":return "Dailymotion исключён из списка источников. Вместо него добавлен TikTok.";
   case "source_deferred":return "Поддержка YouTube временно приостановлена. Выберите другую видеоплощадку.";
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
   case "js_runtime_missing":return "JavaScript-движок YouTube недоступен. Сохраните журнал очереди.";
   case "js_ejs_missing":return "Не удалось загрузить локальный модуль обработки YouTube (EJS). Сохраните журнал.";
   case "js_runtime_error":return "JavaScript-обработка YouTube завершилась ошибкой. Сохраните журнал.";
   case "auth_required":return "YouTube требует вход. Откройте видео на YouTube для проверки доступа. Загрузка в VidLode недоступна.";
   case "bot_verification":return "YouTube требует подтвердить, что вы не бот. Загрузка в VidLode недоступна.";
   case "age_restricted":return "YouTube требует подтверждения возраста. Загрузка в VidLode недоступна.";
   case "members_only":return "Видео доступно только участникам канала. Загрузка в VidLode недоступна.";
   case "youtube_skipped":return "Пропущено: YouTube уже потребовал подтвердить, что вы не бот. Другие платформы продолжают обрабатываться.";
   case "video_unavailable":return "Видео недоступно, удалено или является приватным.";
   case "geo_restricted":return "Источник сообщил о региональном ограничении доступа.";
   case "extractor_error":return "Обработчик источника не смог извлечь видео. Проверьте ссылку.";
   case "worker_exit":return "Процесс поиска завершился. Можно повторить поиск без перезапуска приложения.";
   case "queue_busy":return "Текущая загрузка не успела остановиться. Поиск отменён; попробуйте позже.";
   case "cancelled":return "Поиск отменён.";
   case "invalid":return "Введите HTTPS-ссылку на поддерживаемую видеоплощадку или прямой MP4.";
   default:return "Не удалось получить информацию о видео. Сохраните диагностический журнал.";
  }
 }
}


