package ru.home.video;
import java.util.Arrays;
import java.util.List;
public class SubtitleSpecTest {
 private static int count=0;
 private static void check(boolean yes){count++;if(!yes)throw new AssertionError("SubtitleSpec check "+count);}
 public static void main(String[] args){
  check(SubtitleSpec.parse("")==null);check(SubtitleSpec.parse(null)==null);
  for(String key:Arrays.asList("x:ru:vtt","auto:../ru:vtt","manual:ru:exe","manual:ru:vtt:extra","manual::srt","manual:ru:VTT","manual:ru/cn:srt"))check(SubtitleSpec.parse(key)==null);
  SubtitleSpec s=SubtitleSpec.parse("manual:ru:vtt");check(s!=null);check(s.mime.equals("text/vtt"));check(s.stagedName().equals("subtitle-manual-ru.vtt"));check(s.outputName("My.Video (1).webm").equals("My.Video (1).ru.vtt"));check(s.label().contains("VTT"));
  check(SubtitleSpec.parse("auto:en-US:srt").mime.equals("application/x-subrip"));
  check(SubtitleSpec.parse("manual:ru:ass").mime.equals("text/x-ssa"));
  check(SubtitleSpec.parse("manual:ru:ttml").mime.equals("application/ttml+xml"));
  List<String> options=Arrays.asList("","manual:ru:srt","auto:ru:vtt","manual:en:vtt");
  check(SubtitleSpec.preferred(options,"manual:ru:vtt").equals("manual:ru:srt"));
  check(SubtitleSpec.preferred(options,"auto:ru:vtt").equals("auto:ru:vtt"));
  check(SubtitleSpec.preferred(options,"manual:zh:vtt").isEmpty());
  check(SubtitleSpec.preferred(options,"auto:en:vtt").isEmpty());
  check(SubtitleSpec.preferred(options,"").isEmpty());
  System.out.println("SubtitleSpecTest: "+count+" assertions passed");
 }
}
