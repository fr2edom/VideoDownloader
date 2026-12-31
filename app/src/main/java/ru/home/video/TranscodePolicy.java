package ru.home.video;

import java.util.*;

/** Encoding requests are explicit and bounded; no upscaling or frame interpolation. */
final class TranscodePolicy {
 enum Mode {
  MP4_AV("mp4","av","MP4 · H.264 + AAC"),MP4_VIDEO("mp4","video","MP4 · H.264 без звука"),
  M4A("m4a","audio","M4A · AAC"),MP3("mp3","audio","MP3 · аудио");
  final String ext,kind,label;
  Mode(String ext,String kind,String label){this.ext=ext;this.kind=kind;this.label=label;}
  boolean video(){return !"audio".equals(kind);}
  boolean audio(){return !"video".equals(kind);}
  MediaSpec spec(){return new MediaSpec(ext,kind);}
 }
 static List<Mode> choices(int video,int audio,int channels,boolean mp3Available){
  List<Mode> result=new ArrayList<>();
  if(video==1&&audio==1)result.add(Mode.MP4_AV);
  if(video==1)result.add(Mode.MP4_VIDEO);
  if(audio==1){result.add(Mode.M4A);if(mp3Available&&channels>=1&&channels<=2)result.add(Mode.MP3);}
  return result;
 }
 static final int[] SHORT_SIDES={2160,1440,1080,720,480,360};
 static final int[] VIDEO_KBPS={1000,2000,4000,6000,8000,12000,20000};
 static final int[] AUDIO_KBPS={96,128,192,256,320};
 static final int[] FPS={0,24,25,30,50,60};
 static final class Dimensions {
  final int width,height;
  Dimensions(int width,int height){this.width=width;this.height=height;}
  String label(){return width+" × "+height;}
 }
 static Dimensions dimensions(int width,int height,int shortSide){
  if(width<2||height<2||width>16384||height>16384||shortSide<2||shortSide>2160)throw new IllegalArgumentException("Разрешение недоступно");
  double scale=Math.min(1.0,shortSide/(double)Math.min(width,height));
  int w=Math.max(2,((int)(width*scale))/2*2),h=Math.max(2,((int)(height*scale))/2*2);
  if(Math.max(w,h)>4096)throw new IllegalArgumentException("Выберите меньшее разрешение");
  return new Dimensions(w,h);
 }
 static boolean contains(int[] array,int value){for(int i:array)if(i==value)return true;return false;}
 static final class Request {
  final Mode mode;final int width,height,videoKbps,audioKbps,fps;
  Request(Mode mode,int w,int h,int v,int a,int fps){
   if(mode==null||mode.video()&&(w<2||h<2||w>4096||h>4096||w%2!=0||h%2!=0||!contains(VIDEO_KBPS,v)||!contains(FPS,fps))
     ||!mode.video()&&(w!=0||h!=0||v!=0||fps!=0)||mode.audio()&&!contains(AUDIO_KBPS,a)||!mode.audio()&&a!=0)
    throw new IllegalArgumentException("Параметры перекодирования");
   this.mode=mode;width=w;height=h;videoKbps=v;audioKbps=a;this.fps=fps;
  }
  String label(){
   return mode.label+(mode.video()?" · "+width+" × "+height+" · "+videoKbps+" кбит/с · "+(fps==0?"исходная частота":"до "+fps+" FPS"):"")+(mode.audio()?" · звук "+audioKbps+" кбит/с":"");
  }
  long estimate(long durationUs){
   if(durationUs<=0)return -1;
   double bytes=(durationUs/1_000_000.0)*(videoKbps+audioKbps)*125.0;
   // Approximate bitrates; extra 25% + 8 MiB for container/encoder variability.
   double total=bytes*1.25+8*1024*1024;
   return !Double.isFinite(total)||total>Long.MAX_VALUE/2?-1:(long)Math.ceil(total);
  }
  String outputName(String original,UUID token){
   return SubtitleBundle.stem(original)+" (перекодировано) ["+token.toString().replace("-","").substring(0,12)+"]."+mode.ext;
  }
 }
 static int[] mp3Bitrates(int sampleRate){return sampleRate>=32000?new int[]{128,192,256,320}:new int[]{96,128};}
 private TranscodePolicy(){}
}
