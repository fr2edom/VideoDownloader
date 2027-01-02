package ru.home.video;

public class MediaSpecTest {
 private static int count=0;
 private static void check(boolean value){count++;if(!value)throw new AssertionError("MediaSpec check "+count);}
 private static void rejects(String extension,String kind){
  boolean failed=false;try{new MediaSpec(extension,kind);}catch(IllegalArgumentException ex){failed=true;}check(failed);
 }
 public static void main(String[] args){
  MediaSpec legacy=MediaSpec.legacy();check(legacy.mime.equals("video/mp4"));check(legacy.kind.equals("av"));
  check(legacy.accepts(true,true));check(!legacy.accepts(true,false));check(!legacy.accepts(false,true));check(!legacy.accepts(false,false));
  MediaSpec webm=new MediaSpec("webm","av");check(webm.mime.equals("video/webm"));check(webm.outputName("Name.mp4").equals("Name.webm"));check(webm.matchesName("VIDEO.WEBM"));check(!webm.matchesName("video.mp4"));
  MediaSpec audio=new MediaSpec("mp3","audio");check(audio.mime.equals("audio/mpeg"));check(audio.accepts(false,true));check(!audio.accepts(true,true));check(!audio.accepts(false,false));check(audio.outputName("Track.mp3.mp3").equals("Track.mp3"));
  MediaSpec silent=new MediaSpec("mkv","video");check(silent.mime.equals("video/x-matroska"));check(silent.accepts(true,false));check(!silent.accepts(true,true));check(!silent.accepts(false,true));check(!silent.accepts(false,false));
  check(new MediaSpec("webm","audio").mime.equals("audio/webm"));check(new MediaSpec("mp4","audio").mime.equals("audio/mp4"));check(new MediaSpec("flac","audio").mime.equals("audio/flac"));
  check(new MediaSpec("ts","av").mime.equals("video/mp2t"));check(new MediaSpec("mov","av").mime.equals("video/quicktime"));
  check(legacy.outputName("A/B\\C").equals("A_B_C.mp4"));check(legacy.outputName("..").equals("Медиа.mp4"));check(legacy.outputName("Title.2026").equals("Title.2026.mp4"));
  rejects("../mp4","av");rejects("exe","av");rejects("mp3","video");rejects("avi","audio");rejects("mp4","unknown");
  check(MediaSpec.webmPair("video/x-vnd.on2.vp8","audio/vorbis"));
  check(MediaSpec.webmPair("video/x-vnd.on2.vp9","audio/opus"));
  check(MediaSpec.webmPair("video/x-vnd.on2.vp8","audio/opus"));
  check(MediaSpec.webmPair("video/x-vnd.on2.vp9","audio/vorbis"));
  check(!MediaSpec.webmPair("video/avc","audio/opus"));
  check(!MediaSpec.webmPair("video/av01","audio/opus"));
  check(!MediaSpec.webmPair("video/x-vnd.on2.vp9","audio/mp4a-latm"));
  check(!MediaSpec.webmPair(null,"audio/opus"));check(!MediaSpec.webmPair("video/x-vnd.on2.vp9",null));
  check(MediaSpec.hlsOutput("mp4","av"));check(MediaSpec.hlsOutput("mp4","video"));check(MediaSpec.hlsOutput("m4a","audio"));
  check(!MediaSpec.hlsOutput("mp4","audio"));check(!MediaSpec.hlsOutput("webm","av"));check(!MediaSpec.hlsOutput("m4a","video"));
  check(MediaSpec.hlsMime("video/avc"));check(MediaSpec.hlsMime("audio/mp4a-latm"));
  check(!MediaSpec.hlsMime("video/hevc"));check(!MediaSpec.hlsMime("audio/opus"));check(!MediaSpec.hlsMime(null));
  check(MediaSpec.hlsTrackCounts("av",1,1));check(MediaSpec.hlsTrackCounts("video",1,0));check(MediaSpec.hlsTrackCounts("audio",0,1));
  check(!MediaSpec.hlsTrackCounts("av",1,0));check(!MediaSpec.hlsTrackCounts("av",2,1));check(!MediaSpec.hlsTrackCounts("audio",1,1));check(!MediaSpec.hlsTrackCounts("video",0,0));
  MediaSpec direct=new MediaSpec("mp4","direct");check(direct.accepts(true,true));check(direct.accepts(true,false));check(!direct.accepts(false,true));check(!direct.accepts(false,false));rejects("webm","direct");
  System.out.println("MediaSpecTest: "+count+" assertions passed");
 }
}
