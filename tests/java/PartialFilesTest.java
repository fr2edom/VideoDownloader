package ru.home.video;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class PartialFilesTest {
 private static int passed;
 private static void eq(String what,Object expected,Object actual){if(!Objects.equals(expected,actual))throw new AssertionError(what+": "+actual+" != "+expected);passed++;}
 private static Path directory(Path root,String value)throws Exception{
  return Files.createDirectory(root.resolve(UUID.nameUUIDFromBytes(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString()));
 }
 private static void file(Path path,int bytes)throws IOException{Files.write(path,new byte[bytes]);}
 public static void main(String[] args)throws Exception{
  Path base=Files.createTempDirectory("vidlode-partial-test");
  try{
   Path root=base.resolve("partial");PartialFiles p=new PartialFiles(root);
   eq("missing root total",0L,p.snapshot(Set.of()).total);
   eq("empty cleanup",0,p.delete(p.stage(true)).files);
   eq("empty and idle",true,PartialFiles.eligible(0,false,0));
   eq("waiting job blocked",false,PartialFiles.eligible(1,false,0));
   eq("active publishing worker blocked",false,PartialFiles.eligible(0,true,0));
   eq("search blocked",false,PartialFiles.eligible(0,false,1));
   Files.createDirectory(root);
   Path a=directory(root,"one"),b=directory(root,"two");
   file(a.resolve("video.part"),7);Path nested=Files.createDirectory(a.resolve("nested"));file(nested.resolve("audio.part"),11);
   file(b.resolve("merge.mp4"),13);
   Path complete=base.resolve("completed.mp4");file(complete,19);
   Path diag=base.resolve("queue_diagnostics.txt");file(diag,4);
   Path unknown=Files.createDirectory(root.resolve("unknown"));file(unknown.resolve("important"),23);
   Path outerLink=root.resolve(UUID.nameUUIDFromBytes("link".getBytes()).toString());
   Files.createSymbolicLink(outerLink,unknown);
   Files.createSymbolicLink(a.resolve("link"),complete);
   PartialFiles.Snapshot s=p.snapshot(Set.of(a.getFileName().toString()));
   eq("all staging size",31L,s.total);eq("only unreferenced bytes",13L,s.orphan);
   eq("owned regular file count",3,s.files);eq("classification known",true,s.orphanKnown);
   eq("busy estimate unknown",false,p.snapshot(null).orphanKnown);
   eq("empty queue stage size",31L,p.snapshot(Set.of()).orphan);
   for(boolean allowed:new boolean[]{PartialFiles.eligible(1,false,0),PartialFiles.eligible(0,true,0),PartialFiles.eligible(0,false,1)}){
    PartialFiles.Result blocked=p.delete(p.stage(allowed));eq("blocked",true,blocked.blocked);eq("nothing deleted",0L,blocked.freed);eq("staging retained",true,Files.exists(a)&&Files.exists(b));
   }
   PartialFiles.Stage stage=p.stage(true);
   eq("two detached roots",2,stage.paths.size());eq("no stage failures",0,stage.failed);
   eq("live staging detached",false,Files.exists(a)||Files.exists(b));
   eq("quarantined recorded after detach",31L,p.snapshot(Set.of()).orphan);
   // New identical job after queue unlock must be able to reuse original directory.
   Files.createDirectory(a);file(a.resolve("new.part"),29);
   PartialFiles.Result r=p.delete(stage);
   eq("actual freed logical bytes",31L,r.freed);eq("regular files removed",3,r.files);eq("directories removed",2,r.dirs);eq("no failure",0,r.failed);
   eq("new job survives",29L,Files.size(a.resolve("new.part")));
   eq("finished video survives",19L,Files.size(complete));eq("diagnostics survive",4L,Files.size(diag));
   eq("unknown directory survives",23L,Files.size(unknown.resolve("important")));eq("outer symlink untouched",true,Files.isSymbolicLink(outerLink));
   eq("live directory counted",29L,p.snapshot(Set.of(a.getFileName().toString())).total);
   PartialFiles.Stage interrupted=p.stage(true);eq("simulated crash quarantine",1,interrupted.paths.size());
   PartialFiles restart=new PartialFiles(root);eq("restart discovers quarantined data",29L,restart.snapshot(Set.of()).orphan);
   r=restart.delete(restart.stage(true));eq("restart cleans old quarantine",29L,r.freed);eq("all managed staging cleared",0L,restart.snapshot(Set.of()).total);
   eq("repeat no-op",0L,restart.delete(restart.stage(true)).freed);
   Path rootLink=base.resolve("malicious-root");Files.createSymbolicLink(rootLink,unknown);
   boolean refused=false;try{new PartialFiles(rootLink).stage(true);}catch(IOException expected){refused=true;}
   eq("symlink root rejected",true,refused);eq("symlink target preserved",23L,Files.size(unknown.resolve("important")));
   Path live=directory(root,"live");file(live.resolve("keep.part"),3);
   PartialFiles.Stage malicious=new PartialFiles.Stage();malicious.paths.add(live);r=p.delete(malicious);
   eq("refuses direct live delete",1,r.failed);eq("live file untouched",3L,Files.size(live.resolve("keep.part")));
   System.out.println("Partial staging cleanup: "+passed+" checks passed");
  }finally{try(java.util.stream.Stream<Path> paths=Files.walk(base)){for(Path d:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(d);}}
 }
}
