package ru.home.video;

import android.content.Context;
import java.io.*;
import java.util.*;

/** One-shot cleanup, serialized with other cache settings operations. */
final class PartialCleanup {
 private static final String AUTO="autoOrphanCleanup";
 static boolean enabled(Context c){return QueueStore.prefs(c).getBoolean(AUTO,true);}
 static boolean setEnabled(Context c,boolean value){return QueueStore.prefs(c).edit().putBoolean(AUTO,value).commit();}
 private static boolean busy(){return DownloadService.active||DownloadService.runningCount()>0;}
 private static PartialFiles files(Context c){return new PartialFiles(new File(c.getFilesDir(),"partial").toPath());}
 static void request(Context c){
  Context app=c.getApplicationContext();
  try{
   if(!enabled(app)||!PartialFiles.eligible(QueueStore.jobs(app).size(),busy(),DownloadService.searches))return;
   CacheManager.get(app).settingsWorker.execute(()->{
    try{clean(app,true);}catch(Exception e){QueueDiagnostics.log(app,"partial cleanup error kind="+e.getClass().getSimpleName());}
   });
  }catch(RuntimeException e){QueueDiagnostics.log(app,"partial cleanup scheduling error kind="+e.getClass().getSimpleName());}
 }
 static PartialFiles.Result clean(Context c,boolean automatic)throws IOException{
  PartialFiles f=files(c);PartialFiles.Stage staged;
  synchronized(QueueStore.class){
   // Recheck the latest persisted queue, reservations and search state just
   // before detaching. If parsing fails, the exception aborts before deletion.
   boolean allowed=(!automatic||enabled(c))&&PartialFiles.eligible(QueueStore.jobs(c).size(),busy(),DownloadService.searches);
   staged=f.stage(allowed);
  }
  PartialFiles.Result result=f.delete(staged);
  if(!result.blocked&&(result.files>0||result.dirs>0||result.failed>0||!automatic))
   QueueDiagnostics.log(c,"partial cleanup mode="+(automatic?"auto":"manual")+" freed="+result.freed+" files="+result.files+" dirs="+result.dirs+" failed="+result.failed);
  return result;
 }
 static PartialFiles.Snapshot snapshot(Context c)throws IOException{
  Set<String> keep=null;
  try{
   // Classification is a snapshot, not an authorization to delete.
   if(!busy()&&DownloadService.searches==0){
    ArrayList<QueueStore.Job> jobs=QueueStore.jobs(c);
    Set<String> paths=new HashSet<>();
    for(QueueStore.Job j:jobs)paths.add(DownloadService.partialDir(c,j.url,j.format).getName());
    if(!busy()&&DownloadService.searches==0)keep=paths;
   }
  }catch(RuntimeException e){keep=null;}
  return files(c).snapshot(keep);
 }
}
