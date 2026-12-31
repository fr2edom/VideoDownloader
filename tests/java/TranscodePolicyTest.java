package ru.home.video;
import java.util.*;
import static ru.home.video.TranscodePolicy.Mode.*;
public final class TranscodePolicyTest {
 static int n;
 static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 static void bad(Runnable r){boolean thrown=false;try{r.run();}catch(IllegalArgumentException e){thrown=true;}ok(thrown);}
 public static void main(String[] args){
  ok(TranscodePolicy.choices(1,1,2,true).equals(List.of(MP4_AV,MP4_VIDEO,M4A,MP3)));
  ok(TranscodePolicy.choices(1,1,6,true).equals(List.of(MP4_AV,MP4_VIDEO,M4A)));
  ok(TranscodePolicy.choices(1,0,0,true).equals(List.of(MP4_VIDEO)));
  ok(TranscodePolicy.choices(0,1,1,true).equals(List.of(M4A,MP3)));
  ok(TranscodePolicy.choices(0,1,2,false).equals(List.of(M4A)));
  ok(TranscodePolicy.choices(2,2,2,true).isEmpty());
  ok(TranscodePolicy.choices(1,2,2,true).equals(List.of(MP4_VIDEO)));
  ok(TranscodePolicy.choices(0,0,0,true).isEmpty());
  var d=TranscodePolicy.dimensions(3840,2160,1080);ok(d.width==1920&&d.height==1080);
  d=TranscodePolicy.dimensions(2160,3840,720);ok(d.width==720&&d.height==1280);
  d=TranscodePolicy.dimensions(640,360,1080);ok(d.width==640&&d.height==360);
  d=TranscodePolicy.dimensions(853,479,480);ok(d.width==852&&d.height==478);
  bad(()->TranscodePolicy.dimensions(0,100,720));bad(()->TranscodePolicy.dimensions(8192,100,720));
  var req=new TranscodePolicy.Request(MP4_AV,1920,1080,4000,128,30);
  ok(req.estimate(60_000_000)>30_000_000);ok(req.estimate(0)<0);
  ok(req.estimate(Long.MAX_VALUE)<0);
  ok(req.label().contains("1920 × 1080"));ok(req.label().contains("30 FPS"));
  ok(req.outputName("film.webm",UUID.randomUUID()).endsWith(".mp4"));
  var mp3=new TranscodePolicy.Request(MP3,0,0,0,128,0);ok(mp3.mode.spec().mime.equals("audio/mpeg"));
  ok(mp3.outputName("film.mp4",UUID.randomUUID()).endsWith(".mp3"));
  ok(TranscodePolicy.mp3Bitrates(24000).length==2);ok(TranscodePolicy.mp3Bitrates(48000).length==4);
  bad(()->new TranscodePolicy.Request(MP4_AV,1921,1080,4000,128,30));
  bad(()->new TranscodePolicy.Request(MP4_VIDEO,1920,1080,4000,128,30));
  bad(()->new TranscodePolicy.Request(MP3,1920,1080,0,128,0));
  bad(()->new TranscodePolicy.Request(MP3,0,0,0,1000,0));
  bad(()->new TranscodePolicy.Request(MP4_AV,1920,1080,4000,128,120));
  String original="1920 × 1080 · MP4 · HLS · без перекодирования · avc1.640028 · mp4a.40.2 · ≈ 1.47 ГБ";
  String display=FormatLabel.display(original);
  ok(display.startsWith("1920 × 1080 · MP4 · ≈ 1.47 ГБ\n"));ok(display.contains("H.264 (avc1.640028)"));ok(display.contains("AAC (mp4a.40.2)"));ok(display.contains("без перекодирования"));
  ok(FormatLabel.display("1280 × 720 · MP4 · 741.55 МБ").equals("1280 × 720 · MP4 · 741.55 МБ"));
  ok(FormatLabel.display("Audio · M4A · Размер неизвестен").contains("Размер неизвестен"));
  ok(FormatLabel.display("WebM · VP9 · 12.5 МБ").contains("12.5 МБ"));
  ok(FormatLabel.display("short").equals("short"));ok(FormatLabel.display(null).isEmpty());
  System.out.println("TranscodePolicyTest: "+n+" checks passed");
 }
}
