package ru.home.video;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Only lossless, explicitly selected, unambiguous track combinations. */
final class ConversionPolicy {
 enum Mode {
  MP4("mp4","av","MP4 · видео и звук"),
  MP4_VIDEO("mp4","video","MP4 · только видео"),
  M4A("m4a","audio","M4A · только звук (AAC)"),
  WEBM("webm","av","WebM · видео и звук"),
  WEBM_VIDEO("webm","video","WebM · только видео"),
  OPUS("opus","audio","Ogg Opus · только звук");
  final String ext,kind,label;
  Mode(String ext,String kind,String label){this.ext=ext;this.kind=kind;this.label=label;}
  boolean video(){return !"audio".equals(kind);}
  boolean audio(){return !"video".equals(kind);}
  MediaSpec spec(){return new MediaSpec(ext,kind);}
 }
 static List<Mode> choices(List<String> mimes,String sourceExt,int rotation){
  int videos=0,audios=0;String video="",audio="";
  for(String m:mimes){
   if(m==null)continue;
   if(m.startsWith("video/")){videos++;video=m;}
   else if(m.startsWith("audio/")){audios++;audio=m;}
  }
  boolean avc=videos==1&&"video/avc".equals(video),aac=audios==1&&"audio/mp4a-latm".equals(audio);
  boolean webmVideo=videos==1&&rotation==0&&("video/x-vnd.on2.vp8".equals(video)||"video/x-vnd.on2.vp9".equals(video));
  boolean opus=audios==1&&"audio/opus".equals(audio),webmAudio=opus||audios==1&&"audio/vorbis".equals(audio);
  String ext=sourceExt==null?"":sourceExt.toLowerCase(Locale.ROOT);
  List<Mode> modes=new ArrayList<>();
  if(avc&&aac&&!ext.equals("mp4"))modes.add(Mode.MP4);
  if(avc&&(audios>0||!ext.equals("mp4")))modes.add(Mode.MP4_VIDEO);
  if(aac&&(videos>0||!ext.equals("m4a")))modes.add(Mode.M4A);
  if(webmVideo&&webmAudio&&!ext.equals("webm"))modes.add(Mode.WEBM);
  if(webmVideo&&(audios>0||!ext.equals("webm")))modes.add(Mode.WEBM_VIDEO);
  if(opus&&(videos>0||!ext.equals("opus")&&!ext.equals("ogg")))modes.add(Mode.OPUS);
  return modes;
 }
 static String extension(String name){int n=name.lastIndexOf('.');return n<0?"":name.substring(n+1).toLowerCase(Locale.ROOT);}
 static String outputName(String name,Mode mode,UUID token){
  return SubtitleBundle.stem(name)+" ("+("audio".equals(mode.kind)?"аудио":"video".equals(mode.kind)?"без звука":"копия")+") ["+token.toString().replace("-","").substring(0,12)+"]."+mode.ext;
 }
 static final long RESERVE=64L*1024*1024;
 static boolean enough(long free,long size){return size>0&&free>=RESERVE&&size<=free-RESERVE;}
 static boolean sample(long size,long time,boolean encrypted,boolean partial){return size>0&&size<=32L*1024*1024&&time>=0&&!encrypted&&!partial;}
 static final class Control {
  private volatile boolean cancelled;
  private boolean committing;
  synchronized boolean cancel(){if(committing)return false;cancelled=true;return true;}
  boolean cancelled(){return cancelled||Thread.currentThread().isInterrupted();}
  synchronized boolean commit(){if(cancelled())return false;committing=true;return true;}
 }
 private ConversionPolicy(){}
}
