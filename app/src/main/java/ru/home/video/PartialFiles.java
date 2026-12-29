package ru.home.video;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;

/** Owns only the UUID-v3 download staging directories created by partialDir.
 * Detach under the queue lock; recursive deletion happens outside that lock.
 */
final class PartialFiles {
 private static final String UUID3="[0-9a-f]{8}-[0-9a-f]{4}-3[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
 private static final String UUID4="[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
 private static final Pattern LIVE=Pattern.compile(UUID3), DETACHED=Pattern.compile("orphan-"+UUID3+"-"+UUID4);
 private final Path root;
 PartialFiles(Path root){this.root=root;}
 static boolean eligible(int jobs,boolean active,int searches){return jobs==0&&!active&&searches==0;}
 private int kind(Path p){
  if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))return 0;
  String n=p.getFileName().toString();
  return LIVE.matcher(n).matches()?1:DETACHED.matcher(n).matches()?2:0;
 }
 private List<Path> entries()throws IOException{
  if(Files.notExists(root,LinkOption.NOFOLLOW_LINKS))return Collections.emptyList();
  if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe partial root");
  ArrayList<Path> dirs=new ArrayList<>();
  try(DirectoryStream<Path> stream=Files.newDirectoryStream(root)){for(Path p:stream)if(kind(p)!=0)dirs.add(p);}
  return dirs;
 }
 static final class Snapshot{
  long total,orphan;int files,failed;
  boolean orphanKnown;
 }
 static final class Stage{
  final ArrayList<Path> paths=new ArrayList<>();
  int failed;boolean blocked;
 }
 static final class Result{
  long freed;int files,dirs,failed;
  boolean blocked;
 }
 Snapshot snapshot(Set<String> keep)throws IOException{
  Snapshot s=new Snapshot();s.orphanKnown=keep!=null;
  for(Path p:entries()){
   boolean orphan=kind(p)==2||(keep!=null&&!keep.contains(p.getFileName().toString()));
   try{Files.walkFileTree(p,new SimpleFileVisitor<Path>(){
    @Override public FileVisitResult visitFile(Path f,BasicFileAttributes a){
     if(a.isRegularFile()){s.total+=a.size();s.files++;if(orphan)s.orphan+=a.size();}
     return FileVisitResult.CONTINUE;
    }
    @Override public FileVisitResult visitFileFailed(Path f,IOException e){s.failed++;return FileVisitResult.CONTINUE;}
    @Override public FileVisitResult postVisitDirectory(Path d,IOException e){if(e!=null)s.failed++;return FileVisitResult.CONTINUE;}
   });}catch(IOException|SecurityException e){s.failed++;}
  }
  return s;
 }
 Stage stage(boolean allowed)throws IOException{
  Stage s=new Stage();if(!allowed){s.blocked=true;return s;}
  for(Path p:entries()){
   int k=kind(p);
   if(k==2){s.paths.add(p);continue;}
   if(k!=1)continue;
   Path to=root.resolve("orphan-"+p.getFileName()+"-"+UUID.randomUUID());
   try{
    // Same filesystem, atomic move: a newly queued identical URL will use
    // its original UUID directory, never the detached one.
    if(Files.exists(to,LinkOption.NOFOLLOW_LINKS))throw new IOException("Duplicate quarantine");
    Files.move(p,to,StandardCopyOption.ATOMIC_MOVE);s.paths.add(to);
   }catch(IOException|SecurityException e){s.failed++;}
  }
  return s;
 }
 Result delete(Stage stage){
  Result r=new Result();r.failed=stage.failed;r.blocked=stage.blocked;
  if(stage.blocked)return r;
  for(Path p:stage.paths){
   // A cleanup plan cannot be used to delete a live staging directory.
   if(!root.equals(p.getParent())||kind(p)!=2){r.failed++;continue;}
   try{
    if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe partial root");
    Files.walkFileTree(p,new SimpleFileVisitor<Path>(){
     @Override public FileVisitResult visitFile(Path f,BasicFileAttributes a){
      try{if(Files.deleteIfExists(f)&&a.isRegularFile()){r.freed+=a.size();r.files++;}}
      catch(IOException|SecurityException e){r.failed++;}
      return FileVisitResult.CONTINUE;
     }
     @Override public FileVisitResult visitFileFailed(Path f,IOException e){r.failed++;return FileVisitResult.CONTINUE;}
     @Override public FileVisitResult postVisitDirectory(Path d,IOException e){
      if(e!=null)r.failed++;
      try{if(Files.deleteIfExists(d)&&d.equals(p))r.dirs++;}catch(IOException|SecurityException x){r.failed++;}
      return FileVisitResult.CONTINUE;
     }
    });
   }catch(IOException|SecurityException e){r.failed++;}
  }
  return r;
 }
}
