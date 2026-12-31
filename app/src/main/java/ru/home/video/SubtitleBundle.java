package ru.home.video;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Naming and non-recursive removal policy for one media/sidecar bundle. */
final class SubtitleBundle {
 private static final String SUFFIX=" \\[[0-9a-f]{12}\\]";
 static String stem(String mediaName){
  String name=mediaName==null?"":mediaName;
  int dot=name.lastIndexOf('.');
  if(dot>0)name=name.substring(0,dot);
  name=name.replaceAll("[\\p{Cntrl}/:*?\\\"<>|]","_").replace((char)92,'_').trim();
  name=name.replaceAll("^[. ]+|[. ]+$","");
  if(name.isEmpty())name="Медиа";
  // A byte limit also protects UTF-8 filenames with Cyrillic/emoji.
  StringBuilder out=new StringBuilder();int bytes=0;
  for(int i=0;i<name.length();){int cp=name.codePointAt(i);String piece=new String(Character.toChars(cp));
   int n=piece.getBytes(StandardCharsets.UTF_8).length;if(bytes+n>150)break;
   out.append(piece);bytes+=n;i+=Character.charCount(cp);
  }
  String result=out.toString().replaceAll("[. ]+$","");
  return result.isEmpty()?"Медиа":result;
 }
 static String folderName(String mediaName,String token){
  if(token==null||!token.matches("[0-9a-f]{12}"))throw new IllegalArgumentException("Некорректный идентификатор папки");
  return stem(mediaName)+" ["+token+"]";
 }
 static boolean safeName(String name){
  return name!=null&&!name.isEmpty()&&!name.equals(".")&&!name.equals("..")&&!name.startsWith(".")
   &&name.indexOf('/')<0&&name.indexOf((char)92)<0&&!name.matches("(?s).*[\\p{Cntrl}:*?\\\"<>|].*")
   &&name.equals(name.trim())&&!name.endsWith(".");
 }
 static boolean ownedName(String name){return safeName(name)&&name.matches("(?s).+"+SUFFIX);}
 static String relativePath(String name){if(!ownedName(name))throw new IllegalArgumentException("Некорректная папка комплекта");return "Download/VidLode/"+name+"/";}
 static boolean pairedNames(String media,String sidecar,SubtitleSpec subs){
  return subs!=null&&safeName(media)&&safeName(sidecar)&&!media.equals(sidecar)&&subs.outputName(media).equals(sidecar);
 }
 // Never enumerate/delete children. The filesystem itself must reject nonempty directories.
 static boolean deleteEmpty(File parent,String name){
  if(!ownedName(name))return false;
  try{
   Path base=parent.getCanonicalFile().toPath();
   if(!Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS))return false;
   Path child=base.resolve(name);
   if(Files.notExists(child,LinkOption.NOFOLLOW_LINKS))return true;
   if(!Files.isDirectory(child,LinkOption.NOFOLLOW_LINKS)||!child.toFile().getCanonicalFile().toPath().equals(child))return false;
   Files.delete(child);
   return true;
  }catch(IOException|RuntimeException e){return false;}
 }
 private SubtitleBundle(){}
}
