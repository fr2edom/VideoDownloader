package ru.home.video;
import android.content.*;
import org.json.*;
import java.util.*;
final class QueueStore {
 static class Job {final String url,format,label,title; String folder="",taskId=UUID.randomUUID().toString(),recordId=UUID.randomUUID().toString(),videoId="",categoryId="",sizeKind="unknown"; boolean held=false; int priority=QueuePriority.NORMAL; long estimatedBytes=0; int rateKiB=0; String failure=""; int recoveryAttempts=0; long retryAt=0; Job(String u,String f,String l,String t){url=u;format=f;label=l;title=t;} JSONObject json() throws JSONException{return new JSONObject().put("taskId",taskId).put("recordId",recordId).put("videoId",videoId).put("categoryId",categoryId).put("sizeKind",sizeKind).put("url",url).put("format",format).put("label",label).put("title",title).put("folder",folder).put("held",held).put("priority",priority).put("estimatedBytes",estimatedBytes).put("rateKiB",rateKiB).put("failure",failure).put("recoveryAttempts",recoveryAttempts).put("retryAt",retryAt);}}
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("queue",0);}
 static synchronized ArrayList<Job> jobs(Context c){ArrayList<Job> out=new ArrayList<>();try{JSONArray a=new JSONArray(prefs(c).getString("jobs","[]"));boolean changed=false;for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);Job job=new Job(j.getString("url"),j.getString("format"),j.getString("label"),j.getString("title"));if(j.optString("taskId").isEmpty()||j.optString("recordId").isEmpty())changed=true;job.taskId=j.optString("taskId",job.taskId);if(job.taskId.isEmpty())job.taskId=UUID.randomUUID().toString();job.recordId=j.optString("recordId",job.recordId);if(job.recordId.isEmpty())job.recordId=UUID.randomUUID().toString();job.videoId=j.optString("videoId");job.categoryId=j.optString("categoryId");job.folder=j.optString("folder");job.held=j.optBoolean("held");job.priority=QueuePriority.normalize(j.optInt("priority",QueuePriority.NORMAL));job.estimatedBytes=Math.max(0,j.optLong("estimatedBytes",0));job.sizeKind=ByteFormat.kind(j.optString("sizeKind",job.estimatedBytes>0?"estimate":"unknown"),job.estimatedBytes);job.rateKiB=QueueControls.rate(j.optInt("rateKiB",0));job.failure=j.optString("failure","");job.recoveryAttempts=Math.max(0,Math.min(3,j.optInt("recoveryAttempts",0)));job.retryAt=Math.max(0,j.optLong("retryAt",0));out.add(job);}if(changed)save(c,out);}catch(JSONException e){throw new IllegalStateException(e);}return out;}
 static void save(Context c,ArrayList<Job> a){try{JSONArray j=new JSONArray();for(Job x:a)j.put(x.json());if(!prefs(c).edit().putString("jobs",j.toString()).commit())throw new IllegalStateException("Не удалось сохранить очередь");}catch(JSONException e){throw new IllegalStateException(e);}}
 private static void trace(Context c,Job j,String state,boolean fresh){
  if(DownloadService.isRunning(j.taskId))return;
  DownloadMetrics m=MetricsStore.load(c,j.taskId);long now=System.currentTimeMillis();m.initializeTimeline(now,fresh,j.held||paused(c));m.recoverTimeline(now);if(state!=null)m.state(state,now);m.parameters(now,prefs(c).getInt("globalRateKiB",0),j.rateKiB,QueuePriority.label(j.priority),null);MetricsStore.save(c,j.taskId,m,android.os.SystemClock.elapsedRealtime(),true);
 }
 static synchronized boolean add(Context c,Job j){ArrayList<Job>a=jobs(c);for(Job x:a)if(x.recordId.equals(j.recordId)||QueueControls.duplicate(x.url,x.videoId,x.format,j.url,j.videoId,j.format))return false;j.folder=prefs(c).getString("folder","");a.add(j);save(c,a);trace(c,j,paused(c)?"paused":"queued",true);return true;}
 static synchronized void remove(Context c,int i){ArrayList<Job>a=jobs(c);if(i>=0&&i<a.size()&&!DownloadService.isRunning(a.get(i).taskId)){Job removed=a.remove(i);save(c,a);MetricsStore.remove(c,removed.taskId);if(a.isEmpty())resume(c);}}
 static synchronized void removeWithPartial(Context c,Job selected) throws java.io.IOException {int i=index(c,selected);if(i<0)return;if(DownloadService.isRunning(selected.taskId))throw new java.io.IOException("Загрузка активна");java.io.File dir=DownloadService.partialDir(c,selected.url,selected.format);for(Job other:jobs(c)){if(other.taskId.equals(selected.taskId))continue;if(DownloadService.partialDir(c,other.url,other.format).equals(dir)){remove(c,i);return;}}if(dir.exists())deletePartial(dir);remove(c,i);}
 static void deletePartial(java.io.File f) throws java.io.IOException {if(!f.exists())return;if(f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())){java.io.File[] children=f.listFiles();if(children==null)throw new java.io.IOException("Не удалось прочитать папку");for(java.io.File child:children)deletePartial(child);}if(!f.delete()&&f.exists())throw new java.io.IOException("Не удалось удалить файл");}
 static boolean blocked(Context c){return prefs(c).contains("blockedFolder");}
 static String blockedFolder(Context c){return prefs(c).getString("blockedFolder","");}
 static void block(Context c,String folder){prefs(c).edit().putString("blockedFolder",folder).commit();}
 static synchronized void recover(Context c,String old,String replacement){ArrayList<Job>a=jobs(c);try{JSONArray j=new JSONArray();for(Job x:a){if(x.folder.equals(old)){x.folder=replacement;if("Папка недоступна".equals(x.failure)){resetRetry(x);x.held=false;}}j.put(x.json());}if(!prefs(c).edit().putString("jobs",j.toString()).putString("folder",replacement).remove("blockedFolder").commit())throw new IllegalStateException("Не удалось сохранить папку");}catch(JSONException e){throw new IllegalStateException(e);}}
 static boolean paused(Context c){return prefs(c).getBoolean("paused",false);}
 static synchronized int index(Context c,Job selected){ArrayList<Job>a=jobs(c);for(int i=0;i<a.size();i++)if(a.get(i).taskId.equals(selected.taskId))return i;return -1;}
 private static int neighbor(ArrayList<Job> a,int index,int direction){if(index<0||index>=a.size()||DownloadService.isRunning(a.get(index).taskId))return -1;for(int i=index+direction;i>=0&&i<a.size();i+=direction)if(!DownloadService.isRunning(a.get(i).taskId))return i;return -1;}
 static synchronized boolean canMove(Context c,Job selected,int direction){ArrayList<Job>a=jobs(c);return neighbor(a,index(c,selected),direction)>=0;}
 static synchronized void move(Context c,Job selected,int delta){ArrayList<Job>a=jobs(c);int i=index(c,selected),j=neighbor(a,i,delta<0?-1:1);if(j>=0){Collections.swap(a,i,j);save(c,a);}}
 static synchronized void complete(Context c,String taskId){ArrayList<Job>a=jobs(c);for(int i=0;i<a.size();i++){if(a.get(i).taskId.equals(taskId)){Job removed=a.remove(i);save(c,a);MetricsStore.remove(c,removed.taskId);if(a.isEmpty())resume(c);return;}}QueueDiagnostics.log(c,"completion ignored: task identity not found");}
 static synchronized void pause(Context c){boolean was=paused(c);prefs(c).edit().putBoolean("paused",true).commit();if(!was)for(Job j:jobs(c))trace(c,j,"paused",false);}
 static synchronized void resume(Context c){boolean was=paused(c);prefs(c).edit().putBoolean("paused",false).commit();if(was)for(Job j:jobs(c))if(!j.held)trace(c,j,"queued",false);}
 static synchronized Job next(Context c,Set<String> excluded){if(paused(c)||blocked(c))return null;ArrayList<Job>a=jobs(c);int[] priorities=new int[a.size()];boolean[] held=new boolean[a.size()],reserved=new boolean[a.size()];for(int i=0;i<a.size();i++){Job j=a.get(i);priorities[i]=j.priority;held[i]=!RecoveryPolicy.eligible(j.held,false,false,true,j.retryAt,System.currentTimeMillis());reserved[i]=excluded.contains(j.taskId);}int i=ParallelPolicy.next(priorities,reserved,held);return i<0?null:a.get(i);}
 static synchronized boolean setPriority(Context c,Job selected,int priority){ArrayList<Job>a=jobs(c);for(int i=0;i<a.size();i++)if(a.get(i).taskId.equals(selected.taskId)){if(DownloadService.isRunning(selected.taskId))return false;a.get(i).priority=QueuePriority.normalize(priority);save(c,a);trace(c,a.get(i),null,false);QueueDiagnostics.log(c,"priority changed index="+i+" priority="+a.get(i).priority+" active="+DownloadService.active);return true;}return false;}
 static synchronized void hold(Context c,Job j,boolean held){ArrayList<Job>a=jobs(c);int i=index(c,j);if(i>=0){a.get(i).held=held;if(!held)resetRetry(a.get(i));save(c,a);trace(c,a.get(i),held||paused(c)?"paused":"queued",false);}}
 static synchronized boolean setRate(Context c,String taskId,int value){ArrayList<Job>a=jobs(c);for(int i=0;i<a.size();i++){Job j=a.get(i);if(j.taskId.equals(taskId)){j.rateKiB=QueueControls.rate(value);save(c,a);boolean current=DownloadService.setTaskRate(taskId,j.rateKiB);if(!current)trace(c,j,null,false);QueueDiagnostics.log(c,"task rate changed kib="+j.rateKiB+" active="+current);return true;}}return false;}
 static boolean setTransferSettings(Context c,int rate,int retries){int normalized=QueueControls.rate(rate);if(!prefs(c).edit().putInt("globalRateKiB",normalized).putInt("mediaRetries",QueueControls.retries(retries)).commit())return false;DownloadService.globalRateKiB=normalized;DownloadService.rateChanged();QueueDiagnostics.log(c,"global rate changed kib="+normalized);return true;}
 static synchronized int groupUpdate(Context c,Set<String> ids,int action,int priority){ArrayList<Job>a=jobs(c);int count=0;for(int i=0;i<a.size();i++){Job j=a.get(i);if(!ids.contains(j.taskId)||DownloadService.isRunning(j.taskId))continue;if(action==0)j.priority=QueuePriority.normalize(priority);else if(action==1)j.held=true;else if(action==2){j.held=false;resetRetry(j);}else continue;count++;}if(count>0){save(c,a);for(Job j:a)if(ids.contains(j.taskId))trace(c,j,action==0?null:j.held||paused(c)?"paused":"queued",false);QueueDiagnostics.log(c,"group update action="+action+" count="+count);}return count;}
 static synchronized void resumeAll(Context c){boolean wasPaused=paused(c);ArrayList<Job>a=jobs(c);for(Job j:a){j.held=false;resetRetry(j);}save(c,a);resume(c);if(!wasPaused)for(Job j:a)trace(c,j,"queued",false);}
 static synchronized void fail(Context c,String taskId,String reason){ArrayList<Job>a=jobs(c);for(Job j:a)if(j.taskId.equals(taskId)){j.held=true;j.failure=reason;j.retryAt=0;save(c,a);trace(c,j,"error",false);return;}}
 static void resetRetry(Job j){j.failure="";j.retryAt=0;j.recoveryAttempts=0;}
 // Only the main looper can schedule a replacement; never undo a manual hold.
 static synchronized int defer(Context c,String taskId,int retries,long now){
  ArrayList<Job>a=jobs(c);
  for(Job j:a)if(j.taskId.equals(taskId)){
   if(j.held)return -1;
   if(!RecoveryPolicy.canRetry(j.recoveryAttempts,retries))return 0;
   j.retryAt=now+RecoveryPolicy.delayMs(j.recoveryAttempts);
   j.recoveryAttempts++;j.failure="";save(c,a);return j.recoveryAttempts;
  }
  return -1;
 }
 static synchronized boolean hasRunnable(Context c,Set<String> excluded){
  for(Job j:jobs(c))if(!j.held&&!excluded.contains(j.taskId))return true;
  return false;
 }
 static synchronized long nextRetryDelay(Context c,Set<String> excluded,long now){
  long delay=Long.MAX_VALUE;
  for(Job j:jobs(c))if(!j.held&&!excluded.contains(j.taskId)){
   long remaining=RecoveryPolicy.remaining(j.retryAt,now);
   if(remaining>0)delay=Math.min(delay,remaining);
  }
  return delay;
 }
 static synchronized boolean setSlots(Context c,int slots){
  int prior=ParallelPolicy.slots(prefs(c).getInt("parallelSlots",1)),next=ParallelPolicy.slots(slots);
  if(!prefs(c).edit().putInt("parallelSlots",next).commit())return false;
  if(prior!=next)QueueDiagnostics.log(c,"parallel slots changed old="+prior+" new="+next);
  return true;
 }
 static synchronized void cleanup(Context c){if(DownloadService.active)return;java.io.File root=new java.io.File(c.getFilesDir(),"partial");java.io.File[] dirs=root.listFiles();if(dirs==null)return;java.util.HashSet<String> keep=new java.util.HashSet<>();for(Job j:jobs(c))keep.add(DownloadService.partialDir(c,j.url,j.format).getName());for(java.io.File d:dirs)if(d.isDirectory()&&!java.nio.file.Files.isSymbolicLink(d.toPath())&&d.getName().matches("[0-9a-f]{8}-[0-9a-f]{4}-3[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")&&!keep.contains(d.getName()))try{deletePartial(d);}catch(java.io.IOException e){android.util.Log.w("VideoDownloader","Cleanup failed",e);}}

}
