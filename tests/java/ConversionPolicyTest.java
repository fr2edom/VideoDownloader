package ru.home.video;
import java.util.*;
import static ru.home.video.ConversionPolicy.Mode.*;
public final class ConversionPolicyTest {
 static int n;
 static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 static List<ConversionPolicy.Mode> c(String ext,int rotation,String... m){return ConversionPolicy.choices(Arrays.asList(m),ext,rotation);}
 public static void main(String[] args){
  String h="video/avc",a="audio/mp4a-latm",v="video/x-vnd.on2.vp9",o="audio/opus",b="video/x-vnd.on2.vp8",vorbis="audio/vorbis";
  ok(c("mkv",0,h,a).equals(List.of(MP4,MP4_VIDEO,M4A)));
  ok(c("mp4",90,h,a).equals(List.of(MP4_VIDEO,M4A)));
  ok(c("mov",270,h,a).contains(MP4));
  ok(c("m4a",0,a).isEmpty());
  ok(c("aac",0,a).equals(List.of(M4A)));
  ok(c("mkv",0,v,o).equals(List.of(WEBM,WEBM_VIDEO,OPUS)));
  ok(c("webm",0,v,o).equals(List.of(WEBM_VIDEO,OPUS)));
  ok(c("mkv",0,b,vorbis).equals(List.of(WEBM,WEBM_VIDEO)));
  ok(c("mkv",90,v,o).equals(List.of(OPUS)));
  ok(c("webm",0,v).isEmpty());
  ok(c("mkv",0,v).equals(List.of(WEBM_VIDEO)));
  ok(c("opus",0,o).isEmpty());
  ok(c("webm",0,o).equals(List.of(OPUS)));
  ok(c("mkv",0,h,a,a).equals(List.of(MP4_VIDEO)));
  ok(c("mkv",0,h,v,a).equals(List.of(M4A)));
  ok(c("mkv",0,h,o).equals(List.of(MP4_VIDEO,OPUS)));
  ok(c("avi",0,"video/mpeg2","audio/mpeg").isEmpty());
  ok(c("mkv",0,h,a,"text/vtt").contains(MP4));
  ok(c("mkv",0).isEmpty());
  ok(ConversionPolicy.extension("film.MP4").equals("mp4"));
  ok(ConversionPolicy.extension("film").isEmpty());
  UUID u=UUID.fromString("12345678-9abc-4def-8123-456789abcdef");
  String name=ConversionPolicy.outputName("../bad/film.mp4",M4A,u);
  ok(name.endsWith("[123456789abc].m4a"));ok(SubtitleBundle.safeName(name));
  ok(!name.equals(ConversionPolicy.outputName("../bad/film.mp4",M4A,UUID.randomUUID())));
  ok(OPUS.spec().mime.equals("audio/ogg"));ok(MP4_VIDEO.spec().kind.equals("video"));
  long r=ConversionPolicy.RESERVE;ok(!ConversionPolicy.enough(r,1));ok(ConversionPolicy.enough(r+1,1));ok(!ConversionPolicy.enough(Long.MAX_VALUE,0));ok(!ConversionPolicy.enough(r+1,Long.MAX_VALUE));
  ok(ConversionPolicy.sample(1,0,false,false));ok(!ConversionPolicy.sample(0,0,false,false));ok(!ConversionPolicy.sample(1,-1,false,false));ok(!ConversionPolicy.sample(1,0,true,false));ok(!ConversionPolicy.sample(1,0,false,true));ok(!ConversionPolicy.sample(32L*1024*1024+1,0,false,false));
  ConversionPolicy.Control first=new ConversionPolicy.Control();ok(first.cancel());ok(!first.commit());
  ConversionPolicy.Control next=new ConversionPolicy.Control();ok(next.commit());ok(!next.cancel());ok(!next.cancelled());
  System.out.println("ConversionPolicyTest: "+n+" checks passed");
 }
}
