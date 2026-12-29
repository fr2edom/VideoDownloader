package ru.home.video;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class ManagedCacheTest {
 private static int passed;
 private static void eq(String what,Object expected,Object actual){if(!Objects.equals(expected,actual))throw new AssertionError(what+": "+actual+" != "+expected);passed++;}
 private static File image(File root,int kind,String key,ManagedCache cache)throws Exception{
  Set<String> before=new HashSet<>(Arrays.asList(root.list()));
  eq("seed image",true,cache.write(kind,key,new byte[]{1,2,3},cache.generation()));
  for(File f:root.listFiles())if(!before.contains(f.getName())&&f.getName().endsWith(".jpg"))return f;
  throw new AssertionError("Missing new image");
 }
 private static void size(File f,long bytes)throws Exception{try(RandomAccessFile r=new RandomAccessFile(f,"rw")){r.setLength(bytes);}}
 public static void main(String[] args)throws Exception{
  Path base=Files.createTempDirectory("vidlode-cache-test");
  try{
   File root=base.resolve("cache").toFile();ManagedCache c=new ManagedCache(root,512);
   eq("default fallback",512,ManagedCache.validLimit(3));
   eq("unlimited",Long.MAX_VALUE,ManagedCache.limitBytes(0));
   eq("128 MiB",134217728L,ManagedCache.limitBytes(128));
   eq("2 GiB",2147483648L,ManagedCache.limitBytes(2048));
   eq("no eagerly created directory",false,root.exists());
   eq("empty cache",0L,c.snapshot().total());
   eq("missing read",null,c.read(ManagedCache.MEDIA,"missing",c.generation()));
   long token=c.generation();
   eq("write media",true,c.write(ManagedCache.MEDIA,"record|content://local/private",new byte[]{7,8,9},token));
   eq("write preview",true,c.write(ManagedCache.SEARCH,"https://safe.test/secret?token=private",new byte[]{5,6},token));
   ManagedCache.Snapshot s=c.snapshot();eq("media bytes",3L,s.media);eq("search bytes",2L,s.search);eq("disk total",5L,s.total());
   eq("read media",true,Arrays.equals(new byte[]{7,8,9},c.read(ManagedCache.MEDIA,"record|content://local/private",token)));
   eq("no names or tokens in filenames",true,Arrays.stream(root.list()).allMatch(n->n.matches("(media|search)-[0-9a-f]{64}\\.jpg")));
   eq("separate cache keys",null,c.read(ManagedCache.SEARCH,"record|content://local/private",token));
   eq("oversize rejected",false,c.write(ManagedCache.SEARCH,"bad",new byte[ManagedCache.MAX_ENTRY+1],token));
   eq("empty rejected",false,c.write(ManagedCache.MEDIA,"bad",new byte[0],token));
   File outside=base.resolve("partial.mp4").toFile();Files.write(outside.toPath(),new byte[]{1,2,3,4});
   File unowned=new File(root,"queue_diagnostics.txt");Files.write(unowned.toPath(),new byte[]{1,2,3});
   File nested=new File(root,"partial");nested.mkdir();File inner=new File(nested,"movie.part");Files.write(inner.toPath(),new byte[]{1,2});
   String evil="media-"+"e".repeat(64)+".jpg";
   Path link=root.toPath().resolve(evil);Files.createSymbolicLink(link,outside.toPath());
   File temp=new File(root,"search-"+"a".repeat(64)+".tmp");Files.write(temp.toPath(),new byte[]{1,2,3,4});
   eq("temporary bytes only",4L,c.snapshot().temp);
   ManagedCache.Result r=c.clear(ManagedCache.MEDIA);eq("selective media freed",3L,r.freed);eq("search remains",2L,r.remaining.search);eq("temp remains",4L,r.remaining.temp);
   eq("stale worker read rejected",null,c.read(ManagedCache.SEARCH,"https://safe.test/secret?token=private",token));
   eq("stale worker write rejected",false,c.write(ManagedCache.MEDIA,"late",new byte[]{9},token));
   eq("startup stale temp cleanup",4L,c.maintain().freed);
   r=c.clear(ManagedCache.ALL);eq("remaining cache freed",2L,r.freed);eq("managed total zero",0L,r.remaining.total());
   eq("unowned untouched",3L,unowned.length());eq("nested untouched",2L,inner.length());eq("symlink not removed",true,Files.isSymbolicLink(link));eq("symlink target untouched",4L,outside.length());
   File old=image(root,ManagedCache.MEDIA,"old",c),recent=image(root,ManagedCache.SEARCH,"recent",c);
   // Sparse fixtures simulate large previous caches without downloading or allocating them.
   size(old,90L*1024*1024);size(recent,60L*1024*1024);
   old.setLastModified(10000);recent.setLastModified(20000);
   r=c.setLimit(128);eq("evicts oldest",false,old.exists());eq("newer preserved",true,recent.exists());
   eq("actual freed",90L*1024*1024,r.freed);eq("under budget",true,r.remaining.total()<=ManagedCache.limitBytes(128));
   c.clear(ManagedCache.ALL);
   File almost=image(root,ManagedCache.MEDIA,"almost",c);size(almost,ManagedCache.limitBytes(128)-1);almost.setLastModified(10000);
   eq("makes room before insertion",true,c.write(ManagedCache.SEARCH,"new",new byte[]{1,2,3},c.generation()));
   eq("budget after insertion",3L,c.snapshot().total());eq("large oldest evicted",false,almost.exists());
   eq("unlimited preference",0,ManagedCache.validLimit(0));c.setLimit(0);
   eq("persisted cache readable from fresh instance",true,Arrays.equals(new byte[]{1,2,3},new ManagedCache(root,0).read(ManagedCache.SEARCH,"new",0)));
   // A bad root cannot redirect cleanup to an unrelated directory.
   Path badRoot=base.resolve("redirect");Files.createSymbolicLink(badRoot,root.toPath());boolean rejected=false;
   try{new ManagedCache(badRoot.toFile(),512).clear(ManagedCache.ALL);}catch(IOException expected){rejected=true;}
   eq("symlink root rejected",true,rejected);eq("real cache untouched",3L,c.snapshot().total());
   System.out.println("Managed cache: "+passed+" checks passed");
  }finally{try(java.util.stream.Stream<Path> paths=Files.walk(base)){for(Path p:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
