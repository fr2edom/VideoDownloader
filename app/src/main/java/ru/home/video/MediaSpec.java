package ru.home.video;

import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

/** Publication contract. A container label never replaces verification of actual tracks. */
final class MediaSpec {
 private static final Map<String,String> VIDEO=mimeMap(
  "mp4=video/mp4","m4v=video/x-m4v","mkv=video/x-matroska",
  "webm=video/webm","mov=video/quicktime","avi=video/x-msvideo",
  "mpg=video/mpeg","mpeg=video/mpeg","ts=video/mp2t",
  "mts=video/mp2t","m2ts=video/mp2t","flv=video/x-flv",
  "f4v=video/mp4","wmv=video/x-ms-wmv","asf=video/x-ms-asf",
  "3gp=video/3gpp","3g2=video/3gpp2","ogv=video/ogg","vob=video/mpeg");
 private static final Map<String,String> AUDIO=mimeMap(
  "mp3=audio/mpeg","aac=audio/aac","m4a=audio/mp4",
  "flac=audio/flac","wav=audio/wav","opus=audio/ogg",
  "ogg=audio/ogg","oga=audio/ogg","alac=audio/mp4",
  "wma=audio/x-ms-wma","aiff=audio/aiff","aif=audio/aiff",
  "amr=audio/amr","ac3=audio/ac3","eac3=audio/eac3",
  "dts=audio/vnd.dts","mka=audio/x-matroska","mp4=audio/mp4",
  "webm=audio/webm","mkv=audio/x-matroska","3gp=audio/3gpp",
  "3g2=audio/3gpp2","asf=audio/x-ms-wma");
 private static Map<String,String> mimeMap(String... entries){
  Map<String,String> result=new HashMap<>();
  for(String entry:entries){int sep=entry.indexOf('=');result.put(entry.substring(0,sep),entry.substring(sep+1));}
  return result;
 }
 final String extension,kind,mime;
 MediaSpec(String extension,String kind){
  this.extension=extension;this.kind=kind;
  if(!"av".equals(kind)&&!"video".equals(kind)&&!"audio".equals(kind)&&!("direct".equals(kind)&&"mp4".equals(extension)))throw new IllegalArgumentException("Тип медиа");
  mime=("audio".equals(kind)?AUDIO:VIDEO).get(extension);
  if(mime==null)throw new IllegalArgumentException("Контейнер");
 }
 static MediaSpec legacy(){return new MediaSpec("mp4","av");}
 static boolean hlsOutput(String extension,String kind){
  return ("mp4".equals(extension)&&("av".equals(kind)||"video".equals(kind)))
    ||("m4a".equals(extension)&&"audio".equals(kind));
 }
 static boolean hlsMime(String mime){
  return "video/avc".equals(mime)||"audio/mp4a-latm".equals(mime);
 }
 static boolean hlsTrackCounts(String kind,int videos,int audios){
  return ("av".equals(kind)&&videos==1&&audios==1)
    ||("video".equals(kind)&&videos==1&&audios==0)
    ||("audio".equals(kind)&&videos==0&&audios==1);
 }
 static boolean webmPair(String videoMime,String audioMime){
  return ("video/x-vnd.on2.vp8".equals(videoMime)||"video/x-vnd.on2.vp9".equals(videoMime))
    &&("audio/vorbis".equals(audioMime)||"audio/opus".equals(audioMime));
 }
 boolean accepts(boolean video,boolean audio){
  if("direct".equals(kind))return video;if("av".equals(kind))return video&&audio;if("video".equals(kind))return video&&!audio;return !video&&audio;
 }
 boolean matchesName(String name){return name.toLowerCase(Locale.ROOT).endsWith("."+extension);}
 String outputName(String title){
  String name=title.replaceAll("[\\p{Cntrl}/]","_").replace((char)92,'_').trim();
  // Remove only an existing known media suffix; preserve unrelated title text.
  while(true){int dot=name.lastIndexOf('.');if(dot<0)break;String suffix=name.substring(dot+1).toLowerCase(Locale.ROOT);if(!VIDEO.containsKey(suffix)&&!AUDIO.containsKey(suffix))break;name=name.substring(0,dot).trim();}
  if(name.isEmpty()||name.equals(".")||name.equals(".."))name="Медиа";
  if(name.length()>100){int end=100;if(Character.isHighSurrogate(name.charAt(end-1)))end--;name=name.substring(0,end);}
  return name+"."+extension;
 }
}
