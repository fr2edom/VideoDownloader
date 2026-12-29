package ru.home.video;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Only owns explicitly named, flat image entries. Never traverses directories. */
final class ManagedCache {
 static final int MEDIA=1, SEARCH=2, TEMP=4, ALL=7;
 static final int[] LIMITS={128,256,512,1024,2048,0};
 static final int DEFAULT_MIB=512, MAX_ENTRY=1024*1024;
 private static final java.util.regex.Pattern ENTRY=java.util.regex.Pattern.compile("(media|search)-[0-9a-f]{64}\\.(jpg|tmp)");
 private final File root;
 private volatile long generation;
 private long limit;
 ManagedCache(File root,int mib){this.root=root;limit=limitBytes(mib);}
 static int validLimit(int mib){for(int n:LIMITS)if(n==mib)return mib;return DEFAULT_MIB;}
 static long limitBytes(int mib){return validLimit(mib)==0?Long.MAX_VALUE:validLimit(mib)*1024L*1024;}
 long generation(){return generation;}
 private static String key(int kind,String value){
  if(kind!=MEDIA&&kind!=SEARCH)throw new IllegalArgumentException("Invalid cache kind");
  try{
   byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   StringBuilder b=new StringBuilder(kind==MEDIA?"media-":"search-");
   for(byte n:digest)b.append(Character.forDigit((n>>4)&15,16)).append(Character.forDigit(n&15,16));
   return b.toString();
  }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 private boolean ready(boolean create)throws IOException{
  if(!root.exists()&&!Files.isSymbolicLink(root.toPath())){
   if(!create)return false;
   if(!root.mkdir()&&!root.isDirectory())throw new IOException("Cache directory unavailable");
  }
  if(!Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe cache directory");
  return true;
 }
 private static int kind(File f){
  if(!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS))return 0;
  String s=f.getName();
  if(!ENTRY.matcher(s).matches())return 0;
  return s.endsWith(".tmp")?TEMP:s.startsWith("media-")?MEDIA:SEARCH;
 }
 private File[] entries()throws IOException{
  if(!ready(false))return new File[0];
  File[] files=root.listFiles();if(files==null)throw new IOException("Cannot list cache");
  return files;
 }
 static final class Snapshot{
  long media,search,temp;int entries;
  long total(){return media+search+temp;}
 }
 static final class Result{
  long freed;int failed;Snapshot remaining;
 }
 synchronized Snapshot snapshot()throws IOException{
  Snapshot s=new Snapshot();
  for(File f:entries()){long n=f.length();switch(kind(f)){case MEDIA:s.media+=n;s.entries++;break;case SEARCH:s.search+=n;s.entries++;break;case TEMP:s.temp+=n;s.entries++;break;default:break;}}
  return s;
 }
 private void remove(File f,Result r){
  if(kind(f)==0)return;
  long n=f.length();
  try{if(Files.deleteIfExists(f.toPath()))r.freed+=n;}catch(IOException|SecurityException e){r.failed++;}
 }
 private Result trimTo(long target)throws IOException{
  Result r=new Result();ArrayList<File> images=new ArrayList<>();long bytes=0;
  for(File f:entries()){
   int k=kind(f);
   if(k==TEMP){remove(f,r);if(kind(f)==TEMP)bytes+=f.length();}
   else if(k!=0){images.add(f);bytes+=f.length();}
  }
  images.sort(Comparator.comparingLong(File::lastModified).thenComparing(File::getName));
  for(File f:images){if(bytes<=target)break;long old=r.freed;remove(f,r);bytes-=r.freed-old;}
  r.remaining=snapshot();return r;
 }
 synchronized Result maintain()throws IOException{return trimTo(limit);}
 synchronized Result setLimit(int mib)throws IOException{limit=limitBytes(mib);return trimTo(limit);}
 synchronized Result clear(int mask)throws IOException{
  generation++;Result r=new Result();
  for(File f:entries())if((kind(f)&mask)!=0)remove(f,r);
  r.remaining=snapshot();return r;
 }
 synchronized byte[] read(int kind,String value,long token)throws IOException{
  if(token!=generation||!ready(false))return null;
  File f=new File(root,key(kind,value)+".jpg");
  if(kind(f)!=kind)return null;
  long len=f.length();
  if(len<=0||len>MAX_ENTRY){remove(f,new Result());return null;}
  byte[] data=new byte[(int)len];
  try(DataInputStream in=new DataInputStream(new FileInputStream(f))){in.readFully(data);if(in.read()!=-1)return null;}
  // Access ordering is persistent across app restarts.
  f.setLastModified(System.currentTimeMillis());return data;
 }
 synchronized boolean write(int kind,String value,byte[] data,long token)throws IOException{
  if(token!=generation||data==null||data.length==0||data.length>MAX_ENTRY||data.length>limit)return false;
  ready(true);
  String key=key(kind,value);File dest=new File(root,key+".jpg"),tmp=new File(root,key+".tmp");
  if(Files.exists(dest.toPath(),LinkOption.NOFOLLOW_LINKS)&&kind(dest)!=kind)return false;
  if(Files.exists(tmp.toPath(),LinkOption.NOFOLLOW_LINKS)&&kind(tmp)!=TEMP)return false;
  // Make room before writing, so even a failed replacement cannot grow beyond the limit.
  Result room=trimTo(limit-data.length);
  if(room.remaining.total()>limit-data.length)return false;
  try{
   Files.write(tmp.toPath(),data,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
   Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   return true;
  }finally{if(kind(tmp)==TEMP)remove(tmp,new Result());}
 }
}
