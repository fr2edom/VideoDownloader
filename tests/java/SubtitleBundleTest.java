package ru.home.video;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

public class SubtitleBundleTest {
 private static int count=0;
 private static void check(boolean yes){count++;if(!yes)throw new AssertionError("SubtitleBundle check "+count);}
 public static void main(String[] args) throws Exception {
  String token="0123456789ab",other="f1e2d3c4b5a6";
  String folder=SubtitleBundle.folderName("Название видео.mp4",token);
  check(folder.equals("Название видео [0123456789ab]"));
  check(SubtitleBundle.ownedName(folder));
  check(!folder.equals(SubtitleBundle.folderName("Название видео.mp4",other)));
  check(SubtitleBundle.relativePath(folder).equals("Download/VidLode/"+folder+"/"));
  check(SubtitleBundle.stem("Док. фильм.mp4").equals("Док. фильм"));
  check(SubtitleBundle.stem(".hidden.mp4").equals("hidden"));
  check(SubtitleBundle.stem("..mp4").equals("Медиа"));
  check(SubtitleBundle.stem("A/B\\C:*?<>|.mp4").equals("A_B_C______"));
  String longName=SubtitleBundle.stem("😀".repeat(90)+".mp4");
  check(longName.getBytes(StandardCharsets.UTF_8).length<=150);
  check(!longName.endsWith("\uFFFD")&&longName.codePointCount(0,longName.length())==37);
  check(SubtitleBundle.ownedName(SubtitleBundle.folderName("я".repeat(100)+".mp4",token)));
  boolean badToken=false;try{SubtitleBundle.folderName("Video.mp4","../foo");}catch(IllegalArgumentException ex){badToken=true;}check(badToken);
  for(String name:new String[]{"","..",".secret","a/b","a\\b","bad:folder","bad\nname","trailing.","trailing ","../Video [0123456789ab]","Video [wrong]"})check(!SubtitleBundle.ownedName(name));
  SubtitleSpec subs=SubtitleSpec.parse("manual:ru:vtt");
  check(SubtitleBundle.pairedNames("Название.mp4","Название.ru.vtt",subs));
  check(SubtitleBundle.pairedNames("Мой.фильм.webm","Мой.фильм.ru.vtt",subs));
  check(!SubtitleBundle.pairedNames("Title.mp4","Title.ru (1).vtt",subs));
  check(!SubtitleBundle.pairedNames("Title.mp4","Different.ru.vtt",subs));
  check(!SubtitleBundle.pairedNames("Title.mp4","../Title.ru.vtt",subs));
  check(!SubtitleBundle.pairedNames("Title.mp4","Title.ru.vtt",null));
  Path root=Files.createTempDirectory("vidlode-bundle-");
  try{
   Path dir=Files.createDirectory(root.resolve(folder));
   Path unrelated=Files.writeString(dir.resolve("other.txt"),"keep");
   check(!SubtitleBundle.deleteEmpty(root.toFile(),folder));
   check(Files.readString(unrelated).equals("keep"));
   Files.delete(unrelated);
   check(SubtitleBundle.deleteEmpty(root.toFile(),folder));
   check(!Files.exists(dir));
   check(SubtitleBundle.deleteEmpty(root.toFile(),folder));
   Path sibling=Files.createDirectory(root.resolve("other"));
   check(!SubtitleBundle.deleteEmpty(root.toFile(),"other"));check(Files.isDirectory(sibling));
   Path target=Files.createDirectory(root.resolve("target"));
   Files.createSymbolicLink(dir,target);
   check(!SubtitleBundle.deleteEmpty(root.toFile(),folder));
   check(Files.isSymbolicLink(dir)&&Files.isDirectory(target));
   Files.delete(dir);
   Files.writeString(dir,"not a directory");
   check(!SubtitleBundle.deleteEmpty(root.toFile(),folder));
   check(Files.isRegularFile(dir));
  }finally{try(java.util.stream.Stream<Path> paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
  System.out.println("SubtitleBundleTest: "+count+" assertions passed");
 }
}
