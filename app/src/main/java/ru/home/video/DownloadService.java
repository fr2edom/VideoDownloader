package ru.home.video;

import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.MediaStore;
import com.chaquo.python.Python;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

public class DownloadService extends Service {
 private static final String CHANNEL="downloads";
 private static final String SLOT_REDUCTION="slot_reduction";
 private static final long RESERVE=64L*1024*1024;
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final ParallelRegistry<Worker> workers=new ParallelRegistry<>();
 static final java.util.concurrent.locks.ReentrantLock PUBLICATION_LOCK=new java.util.concurrent.locks.ReentrantLock(true);
 static volatile DownloadService instance;
 static volatile boolean active=false;
 static volatile int searches=0,globalRateKiB=0;
 static boolean resumeAfterSearch=false;
 private static boolean launchPending=false;
 static volatile long generation=0;
 static volatile String errorLog="";
 private PowerManager.WakeLock lock;
 private boolean stopping=false;
 private long lastNotification=0;
 private String session="",stopCause="system_destroy",waitingReason="";
 private ConnectivityManager connectivity;
 private boolean networkRegistered=false,foregroundReady=false;
 private boolean batteryRegistered=false,powered=false,wifiConfirmed=false;
 private int batteryPercent=AutomationPolicy.UNKNOWN_BATTERY;
 private final BroadcastReceiver batteryReceiver=new BroadcastReceiver(){
  @Override public void onReceive(Context c,Intent intent){
   boolean beforePower=powered;int beforePercent=batteryPercent;
   readBattery(intent);
   android.content.SharedPreferences prefs=QueueStore.prefs(DownloadService.this);
   boolean gateChanged=AutomationPolicy.batteryGateChanged(prefs.getBoolean(BATTERY_MIN_ENABLED,false),
       prefs.getInt(BATTERY_MIN,AutomationPolicy.DEFAULT_MIN_BATTERY),beforePercent,batteryPercent);
   if((beforePower!=powered||gateChanged)&&foregroundReady&&!stopping)pump();
  }
 };
 static final String WIFI_ONLY="automationWifiOnly",POWER_ONLY="automationPowerOnly",
     BATTERY_MIN_ENABLED="automationBatteryMinimumEnabled",BATTERY_MIN="automationBatteryMinimum";
 private void readBattery(Intent battery){
  powered=battery!=null&&battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0;
  batteryPercent=battery==null?AutomationPolicy.UNKNOWN_BATTERY:AutomationPolicy.batteryPercent(
      battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1));
 }
 private boolean wifiAvailable(){
  try{
   if(connectivity==null||!wifiConfirmed)return false;
   Network n=connectivity.getActiveNetwork();
   NetworkCapabilities caps=n==null?null:connectivity.getNetworkCapabilities(n);
   return Objects.equals(n,lastNetwork)&&wifiTransport(caps);
  }catch(RuntimeException e){return false;}
 }
 private static boolean wifiTransport(NetworkCapabilities caps){
  return caps!=null&&AutomationPolicy.wifiAllowed(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
 }
 private String automationWait(SchedulePolicy.Window schedule){
  if(!schedule.allowed)return SchedulePolicy.WAIT;
  android.content.SharedPreferences prefs=QueueStore.prefs(this);
  boolean wifiOnly=prefs.getBoolean(WIFI_ONLY,false),powerOnly=prefs.getBoolean(POWER_ONLY,false);
  return AutomationPolicy.waiting(wifiOnly,powerOnly,prefs.getBoolean(BATTERY_MIN_ENABLED,false),
      prefs.getInt(BATTERY_MIN,AutomationPolicy.DEFAULT_MIN_BATTERY),!wifiOnly||wifiAvailable(),!powerOnly||powered,batteryPercent);
 }
 private volatile boolean networkReady=true;
 private Network lastNetwork;
 private final Runnable retryWake=()->pump();
 private final Runnable scheduleWake=()->pump();
 private final ConnectivityManager.NetworkCallback networkCallback=new ConnectivityManager.NetworkCallback(){
  @Override public void onAvailable(Network n){
   if(stopping||!foregroundReady)return;
   // Android delivers capabilities after availability. Retain the previous
   // readiness until they arrive; don't tear down a working transfer on handover.
   if(!Objects.equals(lastNetwork,n)){wifiConfirmed=false;logState(DownloadService.this,"default network changed session="+session);}
   lastNetwork=n;
   if(QueueStore.prefs(DownloadService.this).getBoolean(WIFI_ONLY,false))pump();
  }
  @Override public void onLost(Network n){
   if(stopping||!foregroundReady||!Objects.equals(n,lastNetwork))return;
   lastNetwork=null;wifiConfirmed=false;setNetworkReady(false);
  }
  @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c){
   if(!stopping&&foregroundReady&&Objects.equals(n,lastNetwork)){wifiConfirmed=wifiTransport(c);setNetworkReady(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));}
  }
 };

 // Scheduler and queue mutations belong to the main looper. Workers own
 // their own cancellation, media state and metrics; no global task identity.
 static final class Worker {
  final DownloadService owner;
  final QueueStore.Job job;
  final File dir;
  final DownloadMetrics stats;
  final int retries;
  final long serial;
  volatile int rateKiB,percent=0;
  volatile boolean cancelled=false,publishing=false,finishing=false,unknown=true;
  volatile long lastActivity=SystemClock.elapsedRealtime();
  volatile String phase="formats",detail="Подготовка загрузки",failure="",stopReason="",recoveryKind="",failureKind="unknown",directRecord="";
  Worker(DownloadService service,QueueStore.Job j,File dir,int retries,long serial){
   owner=service;job=j;this.dir=dir;this.retries=retries;this.serial=serial;
   rateKiB=j.rateKiB;stats=MetricsStore.load(service,j.taskId);long wall=System.currentTimeMillis();stats.initializeTimeline(wall,false,false);stats.recoverTimeline(wall);stats.markPriorEngineSessions();stats.startTimeline(wall);stats.parameters(wall,globalRateKiB,rateKiB,QueuePriority.label(j.priority),service.connectionType());
   DownloadMetrics.Snapshot saved=stats.snapshot(SystemClock.elapsedRealtime());percent=Math.min(99,Math.max(0,saved.percent()));unknown=saved.total<=0;
  }
  synchronized boolean cancel(String reason){
   if(publishing||cancelled||finishing)return false;
   stopReason=reason;detail=SLOT_REDUCTION.equals(reason)||AutomationPolicy.STOP.equals(reason)?"Переход в ожидание…":"Приостановка…";cancelled=true;return true;
  }
  synchronized boolean cancelForRecovery(String kind){
   if(publishing||cancelled||finishing)return false;
   recoveryKind=kind;stopReason=kind;detail="Остановка перед восстановлением";cancelled=true;return true;
  }
  boolean slotReduction(){return cancelled&&SLOT_REDUCTION.equals(stopReason);}
  boolean canPause(){return !publishing&&(!cancelled&&!finishing||cancelled&&(slotReduction()||AutomationPolicy.STOP.equals(stopReason)||!recoveryKind.isEmpty()));}
  synchronized void beginPublishing() throws IOException {
   if(cancelled)throw new IOException("Загрузка отменена");
   publishing=true;beat("publish");detail="Сохранение файла";
  }
  long rateBytes(){return ParallelPolicy.share(globalRateKiB,rateKiB,workers.size());}
  void beat(String phase){
   if(!this.phase.equals(phase)){
    String state=phase.equals("rate_wait")?"transfer":phase.equals("merge_wait")?"processing":phase.equals("verify")||phase.equals("publish_wait")?"processing":phase;
    stats.state(state,System.currentTimeMillis());
   }
   this.phase=phase;lastActivity=SystemClock.elapsedRealtime();
  }
 }
 static Worker worker(String id){return workers.get(id);}
 static boolean isRunning(String id){return workers.get(id)!=null;}
 static int runningCount(){return workers.size();}
 static int slotDrainCount(){int count=0;for(Worker w:workers.snapshot())if(w.slotReduction())count++;return count;}
 static String waitingReason(){DownloadService s=instance;return s==null||s.stopping?"":s.waitingReason;}
 static String waitingReason(Context c){String reason=waitingReason();return reason.isEmpty()&&ScheduleController.deferred(c)?SchedulePolicy.WAIT:reason;}
 static boolean waitingRecovery(){return !waitingReason().isEmpty();}
 static boolean waitingRecovery(Context c){return !waitingReason(c).isEmpty();}
 static boolean engaged(){return active||waitingRecovery();}
 static boolean engaged(Context c){return active||waitingRecovery(c);}
 boolean isStopping(){return stopping;}
 static String scheduleWaitLabel(Context c){
  if(!SchedulePolicy.WAIT.equals(waitingReason(c)))return "";
  SchedulePolicy.Window w=ScheduleController.window(c);return w.allowed?"":ScheduleController.label(w.next);
 }
 static String queuedState(Context c,QueueStore.Job j,boolean paused){
  if(j.held||paused)return "Приостановлено";
  String reason=waitingReason(c);
  if("Ожидание сети".equals(reason)||AutomationPolicy.isWait(reason))return reason;
  if(RecoveryPolicy.remaining(j.retryAt,System.currentTimeMillis())>0)return "Повторная попытка "+j.recoveryAttempts+" запланирована";
  return "Ожидает";
 }
 static int slots(Context c){return ParallelPolicy.slots(QueueStore.prefs(c).getInt("parallelSlots",1));}
 static boolean setTaskRate(String id,int rate){Worker w=worker(id);if(w==null)return false;w.rateKiB=rate;w.stats.parameters(System.currentTimeMillis(),globalRateKiB,rate,null,null);MetricsStore.save(w.owner,w.job.taskId,w.stats,SystemClock.elapsedRealtime(),false);return true;}
 static void rateChanged(){for(Worker w:workers.snapshot()){w.stats.parameters(System.currentTimeMillis(),globalRateKiB,w.rateKiB,null,null);MetricsStore.save(w.owner,w.job.taskId,w.stats,SystemClock.elapsedRealtime(),false);}}
 static DownloadMetrics metricsFor(Context context,QueueStore.Job job){Worker w=worker(job.taskId);return w==null?MetricsStore.load(context,job.taskId):w.stats;}
 private String connectionType(){
  try{ConnectivityManager manager=getSystemService(ConnectivityManager.class);android.net.NetworkCapabilities n=manager.getNetworkCapabilities(manager.getActiveNetwork());if(n==null)return "Нет данных";if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))return "Wi-Fi";if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR))return "Мобильная сеть";if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))return "Ethernet";if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return "VPN";}catch(Exception ignored){}return "Нет данных";
 }
 static DownloadMetrics.Snapshot statsFor(Context context,QueueStore.Job job){
  Worker w=worker(job.taskId);
  return (w==null?MetricsStore.load(context,job.taskId):w.stats).snapshot(SystemClock.elapsedRealtime());
 }
 static double aggregateSpeed(){double n=0;long now=SystemClock.elapsedRealtime();for(Worker w:workers.snapshot())if(!w.cancelled&&!w.publishing)n+=w.stats.snapshot(now).speed;return n;}
 static boolean anyPublishing(){for(Worker w:workers.snapshot())if(w.publishing)return true;return false;}
 static void logState(Context context,String event){QueueDiagnostics.log(context,event+" running="+workers.size()+" searches="+searches+" paused="+QueueStore.paused(context));}
 private static void logWorker(Worker w,String event){QueueDiagnostics.log(w.owner,event+" session="+w.owner.session+" worker="+w.serial+" phase="+w.phase+" cancelled="+w.cancelled+" publishing="+w.publishing+" stop="+w.stopReason+" category="+w.failureKind+" recovery="+w.recoveryKind+" running="+workers.size());}
 private static void refreshActive(){active=launchPending||workers.size()>0;generation++;}
 static void requestPause(Context context){
  ScheduleController.cancel(context);QueueStore.pause(context);resumeAfterSearch=false;
  for(Worker w:workers.snapshot())if(w.cancel("manual_global"))logWorker(w,"global pause worker");
  logState(context,"global pause");
  DownloadService service=instance;if(service!=null)MAIN.post(service::pump);
 }
 static boolean pauseTask(Context c,String id){
  Worker w=worker(id);if(w==null||w.publishing)return false;
  synchronized(w){
   if(!w.canPause())return false;
   QueueStore.hold(c,w.job,true);
   boolean ok=w.cancel("manual_task")||w.cancelled;if(ok)logWorker(w,"individual pause");return ok;
  }
 }
 static void requestStart(Context context){
  if(QueueStore.paused(context)||QueueStore.blocked(context))return;
  if(searches>0){resumeAfterSearch=true;QueueWidget.request(context);return;}
  DownloadService service=instance;
  if(service!=null&&!service.stopping){service.pump();return;}
  if(launchPending)return;
  // Do not admit replacement workers while an old service is draining.
  if(workers.size()>0)return;
  // Defer without launching a foreground service outside a user-selected window.
  if(ScheduleController.deferIfClosed(context,ScheduleController.window(context))){
   generation++;QueueWidget.request(context);return;
  }
  ScheduleController.cancel(context);
  launchPending=true;refreshActive();QueueWidget.request(context);
  try{context.startForegroundService(new Intent(context,DownloadService.class).setAction("start"));}
  catch(Exception e){launchPending=false;refreshActive();QueueStore.pause(context);errorLog=android.util.Log.getStackTraceString(e);PartialCleanup.request(context);}
 }
 static void settingsChanged(Context c){
  if(instance!=null&&!instance.stopping)instance.pump();
  else if(ScheduleController.pendingDeferred(c)){
   if(ScheduleController.runnable(c))requestStart(c);
   else ScheduleController.cancel(c);
   generation++;QueueWidget.request(c);
  }
 }
 // Preserve the existing search gate; all current transfers drain before inspection.
 static void beginSearch(){
  searches++;
  if(engaged()){resumeAfterSearch=true;for(Worker w:workers.snapshot())if(w.cancel("search"))logWorker(w,"search pause");}
  if(instance!=null)instance.pump();
 }
 static void endSearch(Context context){
  if(searches>0)searches--;
  if(searches!=0)return;
  boolean resume=resumeAfterSearch;resumeAfterSearch=false;
  if(resume&&!QueueStore.paused(context)&&!QueueStore.blocked(context))requestStart(context);
  else if(instance!=null)instance.pump();
  PartialCleanup.request(context);QueueWidget.request(context);
 }
 private final Runnable watchdog=new Runnable(){public void run(){
  long now=SystemClock.elapsedRealtime();
  for(Worker w:workers.snapshot()){
   if(w.owner!=DownloadService.this)continue;
   if(QueueRunPolicy.stalled(true,w.cancelled,w.publishing,now-w.lastActivity)){
    try{if(w.cancelForRecovery("watchdog"))logWorker(w,"watchdog: no progress for 120s idleMs="+(now-w.lastActivity));}
    catch(Exception e){errorLog=android.util.Log.getStackTraceString(e);requestPause(DownloadService.this);}
   }
  }
  notification();QueueWidget.tick(DownloadService.this);if(!stopping&&workers.size()>0)monitor.postDelayed(this,1000);
 }};
 private final Handler monitor=new Handler(Looper.getMainLooper());
 @Override public void onCreate(){
  CrashDiagnostics.install(this);super.onCreate();instance=this;
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Загрузки",NotificationManager.IMPORTANCE_LOW));
  session=QueueDiagnostics.openSession(this);logState(this,"service created session="+session);
 }
 private Notification.Builder builder(String message){
  return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_vidlode_notification).setContentTitle("VidLode").setContentText(message)
   .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).setOnlyAlertOnce(true);
 }
 private Notification ongoing(String message){
  return builder(message).setOngoing(true).setProgress(100,0,true)
   .addAction(new Notification.Action.Builder(null,"Приостановить все",PendingIntent.getService(this,1,new Intent(this,DownloadService.class).setAction("cancel"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).build()).build();
 }
 private void notification(){
  if(stopping||instance!=this)return;
  long now=SystemClock.elapsedRealtime();if(now-lastNotification<1000)return;lastNotification=now;
  String s=searches>0?"Ожидание поиска":QueueStore.paused(this)?"Приостановка очереди":!waitingReason.isEmpty()?waitingReason:slotDrainCount()>0?"Освобождаются слоты: "+slotDrainCount():"Загрузок: "+workers.size()+" / "+slots(this)+" · "+ByteFormat.rate(aggregateSpeed());
  getSystemService(NotificationManager.class).notify(101,ongoing(s));
 }
 private void finishMessage(String message){if(instance==this)getSystemService(NotificationManager.class).notify(102,builder(message).setAutoCancel(true).build());}
 @Override public int onStartCommand(Intent intent,int flags,int id){
  stopping=false;stopCause="system_destroy";
  if(intent!=null&&"cancel".equals(intent.getAction())){requestPause(this);if(foregroundReady)pump();else{stopCause="manual_pause";stopping=true;stopSelf();}return START_NOT_STICKY;}
  startForeground(101,ongoing("Подготовка загрузок"));
  foregroundReady=true;launchPending=false;refreshActive();globalRateKiB=QueueControls.rate(QueueStore.prefs(this).getInt("globalRateKiB",0));
  if(!networkRegistered){
   connectivity=getSystemService(ConnectivityManager.class);
   try{if(connectivity!=null){connectivity.registerDefaultNetworkCallback(networkCallback,monitor);networkRegistered=true;readNetwork();}}
   catch(RuntimeException e){networkReady=true;logState(this,"network monitor unavailable");}
  }
  if(!batteryRegistered){
   try{
    IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
    Intent battery=Build.VERSION.SDK_INT>=33?registerReceiver(batteryReceiver,filter,Context.RECEIVER_NOT_EXPORTED):registerReceiver(batteryReceiver,filter);
    batteryRegistered=true;readBattery(battery);
   }catch(RuntimeException e){readBattery(null);logState(this,"battery monitor unavailable");}
  }
  pump();return START_NOT_STICKY;
 }
 private void readNetwork(){
  if(connectivity==null)return;
  try{
   Network n=connectivity.getActiveNetwork();
   NetworkCapabilities caps=n==null?null:connectivity.getNetworkCapabilities(n);
   wifiConfirmed=wifiTransport(caps);
   boolean ready=caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
   if(ready!=networkReady||!Objects.equals(n,lastNetwork)){
    networkReady=ready;lastNetwork=n;logState(this,"network "+(ready?"available":"unavailable")+" session="+session);
   }
  }catch(RuntimeException e){networkReady=true;wifiConfirmed=false;}
 }
 private void setNetworkReady(boolean ready){
  if(networkReady!=ready){
   networkReady=ready;logState(this,"network "+(ready?"available":"unavailable")+" session="+session);
  }
  pump();
 }
 private void updatePower(){
  if(workers.size()>0){
   if(lock==null){PowerManager pm=getSystemService(PowerManager.class);lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VidLode:download");}
   if(!lock.isHeld())lock.acquire(6*60*60*1000L);
   if(!monitor.hasCallbacks(watchdog))monitor.postDelayed(watchdog,1000);
  }else{
   if(lock!=null&&lock.isHeld())lock.release();
   monitor.removeCallbacks(watchdog);
  }
 }
 private void waitState(String reason){
  if(!reason.equals(waitingReason)){waitingReason=reason;generation++;lastNotification=0;logState(this,"scheduler wait="+(reason.isEmpty()?"none":reason)+" session="+session);}
 }
 private void stopIdle(){
  if(workers.size()==0&&!launchPending){
   stopCause=QueueStore.paused(this)?"manual_pause":QueueStore.blocked(this)?"folder_blocked":"queue_idle";
   stopping=true;stopSelf();
  }
 }
 @Override public void onTimeout(int startId,int fgsType){requestPause(this);stopCause="foreground_timeout";logState(this,"foreground service timeout");stopping=true;stopSelf();}
 @Override public void onDestroy(){
  stopping=true;monitor.removeCallbacks(watchdog);monitor.removeCallbacks(retryWake);monitor.removeCallbacks(scheduleWake);
  if(!ScheduleController.deferred(this))ScheduleController.cancel(this);
  if(batteryRegistered){try{unregisterReceiver(batteryReceiver);}catch(RuntimeException ignored){}batteryRegistered=false;}
  if(networkRegistered){try{connectivity.unregisterNetworkCallback(networkCallback);}catch(RuntimeException ignored){}networkRegistered=false;}
  for(Worker w:workers.snapshot())if(w.owner==this)w.cancel("service_destroy");
  if(instance==this){instance=null;launchPending=false;refreshActive();}
  if(lock!=null&&lock.isHeld())lock.release();stopForeground(STOP_FOREGROUND_REMOVE);
  logState(this,"service destroyed session="+session+" reason="+stopCause);QueueDiagnostics.closeSession(this,session);PartialCleanup.request(this);QueueWidget.request(this);super.onDestroy();
 }
 private void acquirePublication(Worker w,String phase) throws IOException {
  try{while(!w.cancelled){w.beat(phase);if(PUBLICATION_LOCK.tryLock(1,java.util.concurrent.TimeUnit.SECONDS)){if(w.cancelled){PUBLICATION_LOCK.unlock();break;}return;}}}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Ожидание прервано",e);}throw new IOException("Загрузка отменена");
 }
 private boolean memoryLow(){
  ActivityManager manager=getSystemService(ActivityManager.class);if(manager==null)return false;
  ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();manager.getMemoryInfo(info);
  Runtime runtime=Runtime.getRuntime();long headroom=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory());return info.lowMemory||(workers.size()>0&&headroom<32L*1024*1024);
 }
 private long remaining(Worker w){
  DownloadMetrics.Snapshot m=w.stats.snapshot(SystemClock.elapsedRealtime());
  return ParallelPolicy.remaining(m.total>0?m.total:w.job.estimatedBytes,m.loaded);
 }
 private boolean spaceFor(QueueStore.Job j){
  long available=new StatFs(getFilesDir().getAbsolutePath()).getAvailableBytes(),reserved=0;
  for(Worker w:workers.snapshot()){long n=remaining(w);if(n>Long.MAX_VALUE-reserved)return false;reserved+=n;}
  long loaded=MetricsStore.load(this,j.taskId).snapshot(SystemClock.elapsedRealtime()).loaded;
  return ParallelPolicy.enoughSpace(available,RESERVE,reserved,ParallelPolicy.remaining(j.estimatedBytes,loaded));
 }
 // The main looper owns the registry. Re-evaluate after each cancellation:
 // a worker can cross the publication boundary on its own thread at any time.
 private void applySlotLimit(int limit){
  if(workers.size()<=limit)return;
  ArrayList<Worker> ordered=new ArrayList<>();
  for(QueueStore.Job j:QueueStore.jobs(this)){
   Worker w=workers.get(j.taskId);
   if(w!=null&&w.owner==this&&!ordered.contains(w))ordered.add(w);
  }
  // Defensive fallback: never leave an owned worker outside the policy.
  for(Worker w:workers.snapshot())if(w.owner==this&&!ordered.contains(w))ordered.add(w);
  int n=ordered.size();int[] priorities=new int[n];
  for(int i=0;i<n;i++)priorities[i]=ordered.get(i).job.priority;
  boolean[] draining=new boolean[n],publishing=new boolean[n];
  for(int attempt=0;attempt<n;attempt++){
   for(int i=0;i<n;i++){
    Worker w=ordered.get(i);draining[i]=w.cancelled||w.finishing;publishing[i]=w.publishing;
   }
   int victim=ParallelPolicy.reductionVictim(limit,priorities,draining,publishing);
   if(victim<0)break;
   Worker w=ordered.get(victim);
   // cancel() and beginPublishing() synchronize on the same worker.
   // If publication won the race, the next iteration chooses another victim.
   if(w.cancel(SLOT_REDUCTION)){
    generation++;lastNotification=0;logWorker(w,"slot reduction requested limit="+limit);
   }
  }
 }
 private void pump(){
  if(instance!=this||stopping||!foregroundReady)return;
  try{
   String connection=connectionType();for(Worker w:workers.snapshot())w.stats.parameters(System.currentTimeMillis(),globalRateKiB,w.rateKiB,null,connection);
   monitor.removeCallbacks(retryWake);monitor.removeCallbacks(scheduleWake);
   SchedulePolicy.Window schedule=ScheduleController.window(this);
   String automation=automationWait(schedule);
   if(!automation.isEmpty())for(Worker w:workers.snapshot())if(w.owner==this&&w.cancel(AutomationPolicy.STOP))logWorker(w,"automation pause");
   if(!networkReady)for(Worker w:workers.snapshot())if(w.owner==this&&RecoveryPolicy.networkPhase(w.phase)&&w.cancelForRecovery("network"))logWorker(w,"network pause");
   applySlotLimit(slots(this));
   boolean allow=searches==0&&!QueueStore.paused(this)&&!QueueStore.blocked(this);
   if(AutomationPolicy.canAdmit(allow,networkReady,automation)){
    Set<String> excluded=workers.ids();
    while(workers.size()<slots(this)){
     // Recheck the active transport before admitting each new worker.
     schedule=ScheduleController.window(this);automation=automationWait(schedule);
     if(!AutomationPolicy.canAdmit(allow,networkReady,automation))break;
     if(!ParallelPolicy.canStart(slots(this),workers.size(),memoryLow())){logState(this,"admission deferred: low memory");break;}
     QueueStore.Job j=QueueStore.next(this,excluded);if(j==null)break;
     excluded.add(j.taskId);
     if(HistoryStore.hasTask(this,j.taskId)){QueueStore.complete(this,j.taskId);logState(this,"already published task recovered");continue;}
     File dir;
     try{dir=partialDir(this,j.url,j.format);}catch(Exception e){QueueStore.fail(this,j.taskId,"Не удалось определить каталог загрузки");continue;}
     if(workers.hasPath(dir.getAbsolutePath()))continue;
     if(!spaceFor(j)){QueueStore.fail(this,j.taskId,"Недостаточно свободного места (оценка)");logState(this,"admission rejected: storage");continue;}
     Worker w=new Worker(this,j,dir,QueueControls.retries(QueueStore.prefs(this).getInt("mediaRetries",10)),++generation);
     if(!workers.reserve(j.taskId,dir.getAbsolutePath(),w))continue;
     refreshActive();w.stats.start(SystemClock.elapsedRealtime());MetricsStore.save(this,j.taskId,w.stats,SystemClock.elapsedRealtime(),false);logWorker(w,"worker start priority="+j.priority+" recoveryAttempt="+j.recoveryAttempts);
     try{updatePower();new Thread(()->work(w),"VidLode-"+w.serial).start();}
     catch(RuntimeException e){w.stats.stop(SystemClock.elapsedRealtime());workers.release(j.taskId,w);refreshActive();logWorker(w,"worker start failed");QueueStore.fail(this,j.taskId,"Не удалось запустить поток");}
    }
   }
   Set<String> excluded=workers.ids();long delay=Long.MAX_VALUE;String reason="";
   if(allow&&QueueStore.hasRunnable(this,excluded)){
    if(!automation.isEmpty())reason=automation;
    else if(!networkReady)reason="Ожидание сети";
    else if(workers.size()<slots(this)){
     delay=QueueStore.nextRetryDelay(this,excluded,System.currentTimeMillis());
     if(workers.size()==0){
      if(delay==Long.MAX_VALUE){reason="Ожидание ресурсов";delay=30_000;}
      else reason="Ожидание повторной попытки";
     }
    }
   }
   if(workers.size()>0&&allow){
    if(!automation.isEmpty())reason=automation;
    else if(!networkReady)reason="Ожидание сети";
   }
   waitState(reason);updatePower();
   boolean hasWork=allow&&(workers.size()>0||QueueStore.hasRunnable(this,excluded));
   if(hasWork&&QueueStore.prefs(this).getBoolean(ScheduleController.ENABLED,false)){
    // Re-read wall time after scheduler admission; a boundary can occur during it.
    schedule=ScheduleController.window(this);
    if(!schedule.allowed&&workers.size()==0&&ScheduleController.deferIfClosed(this,schedule)){
     waitState(SchedulePolicy.WAIT);stopCause="schedule_deferred";stopping=true;stopSelf();return;
    }
    if(schedule.next!=SchedulePolicy.NONE){
     monitor.postDelayed(scheduleWake,Math.max(1,schedule.next-System.currentTimeMillis()));
     ScheduleController.arm(this,schedule.next,false);
    }else ScheduleController.cancel(this);
    // If admission crossed a boundary, drain any workers admitted before it.
    if(!schedule.allowed){
     for(Worker w:workers.snapshot())if(w.owner==this&&w.cancel(AutomationPolicy.STOP))logWorker(w,"schedule boundary pause");
     waitState(SchedulePolicy.WAIT);
    }else if(SchedulePolicy.WAIT.equals(reason))monitor.post(scheduleWake);
   }else ScheduleController.cancel(this);
   if(delay!=Long.MAX_VALUE)monitor.postDelayed(retryWake,Math.max(1,delay));
   if(workers.size()==0&&reason.isEmpty()&&(searches==0||!resumeAfterSearch))stopIdle();
   notification();
  }catch(Exception e){errorLog=android.util.Log.getStackTraceString(e);requestPause(this);if(workers.size()==0)stopIdle();}
  finally{QueueWidget.request(this);}
 }
 public final class Callback {
  private final Worker w;private long lastCheckpoint;private boolean paired;
  Callback(Worker w){this.w=w;}
  public String javascriptRuntime(){return new File(getApplicationInfo().nativeLibraryDir,"libvidlode_qjs.so").getAbsolutePath();}
  private void checkpoint(boolean force){long now=SystemClock.elapsedRealtime();if(force||now-lastCheckpoint>=5000){lastCheckpoint=now;MetricsStore.save(DownloadService.this,w.job.taskId,w.stats,now,false);}}
  public void engineSelected(String id,String version){
   w.stats.engineSelected(id,version,System.currentTimeMillis());checkpoint(true);
  }
  public void configure(boolean paired,long video,long audio){this.paired=paired;w.stats.configure(paired,video,audio);checkpoint(true);}
  public void beginStream(int index){w.stats.beginStream(index);w.beat("transfer");}
  public void directStart(long offset,long size){paired=false;w.stats.directStart(offset,size);checkpoint(true);}
  public void directBytes(long bytes){w.stats.directBytes(bytes);checkpoint(true);}
  public void directDiagnostic(String value){
   DirectHttpDiagnostics d=DirectHttpDiagnostics.parse(value);
   if(d!=null&&SearchDiagnostics.directUrl(w.job.url)){w.directRecord=d.encode();logWorker(w,"direct-http download "+d.log());}
  }
  public void streamFinished(int index,long bytes){w.stats.finished(index,bytes,SystemClock.elapsedRealtime());w.beat("transfer");checkpoint(true);}
  public void retry(){if(w.cancelled)return;w.stats.retry();w.stats.event(System.currentTimeMillis(),"Повторная попытка скачивания");w.beat("retry");checkpoint(true);}
  public void failureKind(String kind){if(w.cancelled)w.failureKind="cancelled";else if("source_deferred".equals(kind)||"source_removed".equals(kind)){w.failureKind="permanent";w.failure=SearchDiagnostics.message(kind);}else if("transient".equals(kind)||"permanent".equals(kind))w.failureKind=kind;}
  public long rateBytes(){return w.rateBytes();}
  public void rateHeartbeat(){if(!w.cancelled){w.beat("rate_wait");checkpoint(false);}}
  public boolean cancelled(){return w.cancelled;}
  public void attempt(int n){if(w.cancelled)return;w.beat("formats");w.detail=SearchDiagnostics.directUrl(w.job.url)?"Проверка прямого файла":"Получение форматов: попытка "+n+" из 6";logWorker(w,"extract attempt "+n);}
  public void report(int n,double speed,int eta,long bytes,long total,String stage){
   if(w.cancelled)return;long now=SystemClock.elapsedRealtime();w.beat("transfer");
   w.stats.sample(paired&&"Звук".equals(stage)?1:0,bytes,total,speed,eta,now);checkpoint(false);
   DownloadMetrics.Snapshot m=w.stats.snapshot(now);w.percent=Math.min(99,Math.max(0,m.percent()));w.unknown=m.total<=0;
   int remaining=m.remaining()>=0&&m.speed>0?(int)Math.min(Integer.MAX_VALUE,m.remaining()/m.speed):-1;
   w.detail=(m.total>0?w.percent+"% · ":"")+ByteFormat.size(m.loaded)+" / "+(m.total>0?ByteFormat.size(m.total):"?")+" · "+ByteFormat.rate(m.speed)+(remaining>=0?" · осталось: "+remaining+" с":"");
  }
  public void subtitlePhase(){w.beat("transfer");w.detail="Загрузка субтитров";w.unknown=true;w.stats.event(System.currentTimeMillis(),"Загрузка субтитров");}
  public void subtitleHeartbeat(){if(!w.cancelled)w.beat("transfer");}
  public void subtitleFailure(){if(!w.cancelled)w.failure="Не удалось получить выбранные субтитры; медиа сохранено во временной папке";}
  public void merge(String v,String a,String out) throws IOException {mergeTracks(v,a,out,false);}
  public void mergeWebm(String v,String a,String out) throws IOException {
   try{mergeTracks(v,a,out,true);}
   catch(IOException|RuntimeException e){if(!w.cancelled)w.failure="Не удалось объединить дорожки WebM; исходные потоки сохранены";throw e;}
  }
  // A native HLS download may contain MPEG-TS or fragmented MP4 bytes even
  // if its extractor advertised .mp4. Write a real MP4/M4A, never just rename.
  public void remuxHls(String source,String out,String kind) throws IOException {
   w.beat("merge");w.detail="Переупаковка HLS";w.unknown=true;
   acquirePublication(w,"merge_wait");try{
    if(w.cancelled)throw new IOException("Загрузка отменена");
    w.beat("merge");
    File input=new File(source),output=new File(out),root=w.dir.getCanonicalFile();
    if(!input.isFile()||input.length()<=0||Files.isSymbolicLink(input.toPath())
       ||!root.equals(input.getCanonicalFile().getParentFile())||!root.equals(output.getCanonicalFile().getParentFile())
       ||input.getCanonicalFile().equals(output.getCanonicalFile())||output.exists()
       ||!MediaSpec.hlsOutput("audio".equals(kind)?"m4a":"mp4",kind))
     throw new IOException("Некорректные временные файлы HLS");
    long free=new StatFs(root.getAbsolutePath()).getAvailableBytes();
    if(free<RESERVE||input.length()>free-RESERVE){w.failure="Недостаточно места для переупаковки HLS; исходный поток сохранён";throw new IOException(w.failure);}
    android.media.MediaExtractor e=new android.media.MediaExtractor();android.media.MediaMuxer mux=null;
    try{
     e.setDataSource(source);
     int count=e.getTrackCount(),videos=0,audios=0;
     int[] mapped=new int[count];java.util.Arrays.fill(mapped,-1);
     boolean[] written=new boolean[count];
     mux=new android.media.MediaMuxer(out,android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
     for(int i=0;i<count;i++){
      android.media.MediaFormat f=e.getTrackFormat(i);String mime=f.getString(android.media.MediaFormat.KEY_MIME);
      if(mime==null||(!mime.startsWith("video/")&&!mime.startsWith("audio/")))continue;
      if(!MediaSpec.hlsMime(mime))throw new IOException("Несовместимый кодек HLS");
      if(mime.startsWith("video/"))videos++;else audios++;
      mapped[i]=mux.addTrack(f);e.selectTrack(i);
     }
     if(!MediaSpec.hlsTrackCounts(kind,videos,audios))throw new IOException("Дорожки HLS не соответствуют выбору");
     mux.start();
     java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);
     android.media.MediaCodec.BufferInfo bi=new android.media.MediaCodec.BufferInfo();
     // Keep the source timestamps and sample order across audio/video.
     while(e.getSampleTrackIndex()>=0){
      if(w.cancelled)throw new IOException("Загрузка отменена");w.beat("merge");
      int i=e.getSampleTrackIndex(),flags=e.getSampleFlags();long pts=e.getSampleTime(),size=e.getSampleSize();
      if(i>=count||mapped[i]<0||pts<0||size<=0||size>32L*1024*1024
         ||(flags&(android.media.MediaExtractor.SAMPLE_FLAG_ENCRYPTED|android.media.MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME))!=0)
       throw new IOException("Некорректный медиасэмпл HLS");
      if(size>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)size);
      buf.clear();int n=e.readSampleData(buf,0);
      if(n!=size)throw new IOException("Неполный медиасэмпл HLS");
      bi.set(0,n,pts,(flags&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
      mux.writeSampleData(mapped[i],buf,bi);written[i]=true;e.advance();
     }
     for(int i=0;i<count;i++)if(mapped[i]>=0&&!written[i])throw new IOException("Пустая дорожка HLS");
     if(w.cancelled)throw new IOException("Загрузка отменена");
     mux.stop();
    }finally{try{if(mux!=null)mux.release();}finally{e.release();}}
   }catch(IOException|RuntimeException e){if(!w.cancelled&&w.failure.isEmpty())w.failure="Не удалось переупаковать HLS; исходный поток сохранён";throw e;}
   finally{PUBLICATION_LOCK.unlock();}
  }
  private void mergeTracks(String v,String a,String out,boolean webm) throws IOException {
   w.beat("merge");w.detail="Объединение видео и звука";w.unknown=true;
   // Serialize muxers and final publication to bound storage and memory load.
   acquirePublication(w,"merge_wait");try{
    w.beat("merge");if(w.cancelled)throw new IOException("Загрузка отменена");
    android.media.MediaExtractor ve=new android.media.MediaExtractor(),ae=new android.media.MediaExtractor();android.media.MediaMuxer mux=null;
    try{ve.setDataSource(v);ae.setDataSource(a);int vi=track(ve,"video/"),ai=track(ae,"audio/");ve.selectTrack(vi);ae.selectTrack(ai);
     long need=new File(v).length()+new File(a).length();if(new StatFs(w.dir.getAbsolutePath()).getAvailableBytes()<need)throw new IOException("Недостаточно места для объединения");
     android.media.MediaFormat vf=ve.getTrackFormat(vi),af=ae.getTrackFormat(ai);
     if(webm&&(!MediaSpec.webmPair(vf.getString(android.media.MediaFormat.KEY_MIME),af.getString(android.media.MediaFormat.KEY_MIME))||ve.getTrackCount()!=1||ae.getTrackCount()!=1))throw new IOException("Несовместимые дорожки WebM");
     mux=new android.media.MediaMuxer(out,webm?android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM:android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
     int vt=mux.addTrack(vf),at=mux.addTrack(af);mux.start();
     if(webm)copyWebmTracks(ve,ae,mux,vt,at);else{copyTrack(ve,mux,vt);copyTrack(ae,mux,at);}
     mux.stop();
    }finally{try{if(mux!=null)mux.release();}finally{ve.release();ae.release();}}
   }finally{PUBLICATION_LOCK.unlock();}
  }
  private int track(android.media.MediaExtractor e,String prefix) throws IOException {for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith(prefix))return i;}throw new IOException("Поток не найден: "+prefix);}
  // Interleave encoded WebM samples by their original timestamps. No decode or encode.
  private void copyWebmTracks(android.media.MediaExtractor v,android.media.MediaExtractor a,android.media.MediaMuxer m,int vt,int at) throws IOException {
   java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);
   android.media.MediaCodec.BufferInfo bi=new android.media.MediaCodec.BufferInfo();
   long lastV=-1,lastA=-1;boolean videoWritten=false,audioWritten=false;
   while(v.getSampleTime()>=0||a.getSampleTime()>=0){
    if(w.cancelled)throw new IOException("Загрузка отменена");w.beat("merge");
    long vp=v.getSampleTime(),ap=a.getSampleTime();boolean video=vp>=0&&(ap<0||vp<=ap);
    android.media.MediaExtractor e=video?v:a;long pts=e.getSampleTime(),size=e.getSampleSize();
    if(pts<(video?lastV:lastA)||size<=0||size>32L*1024*1024||(e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException("Некорректный медиасэмпл WebM");
    if(size>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)size);
    buf.clear();int n=e.readSampleData(buf,0);if(n<=0||n!=size)throw new IOException("Неполный медиасэмпл WebM");
    bi.set(0,n,pts,(e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
    m.writeSampleData(video?vt:at,buf,bi);
    if(video){lastV=pts;videoWritten=true;}else{lastA=pts;audioWritten=true;}
    e.advance();
   }
   if(!videoWritten||!audioWritten)throw new IOException("Пустая дорожка WebM");
  }
  private void copyTrack(android.media.MediaExtractor e,android.media.MediaMuxer m,int track) throws IOException {
   java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);android.media.MediaCodec.BufferInfo bi=new android.media.MediaCodec.BufferInfo();
   while(e.getSampleTime()>=0){if(w.cancelled)throw new IOException("Загрузка отменена");w.beat("merge");long size=e.getSampleSize();if(size>32L*1024*1024)throw new IOException("Слишком большой медиасэмпл");if(size>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)size);buf.clear();int n=e.readSampleData(buf,0);if(n<0)break;bi.set(0,n,e.getSampleTime(),(e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);m.writeSampleData(track,buf,bi);e.advance();}
  }
 }
 private void verifyTracks(File f,MediaSpec spec,boolean webmPair) throws IOException{
  android.media.MediaExtractor e=new android.media.MediaExtractor();
  try{e.setDataSource(f.getAbsolutePath());boolean video=false,audio=false;String vm=null,am=null;
   for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null){if(mime.startsWith("video/")){video=true;vm=mime;}if(mime.startsWith("audio/")){audio=true;am=mime;}}}
   if("direct".equals(spec.kind)){
    if(e.getDrmInitData()!=null)throw new IOException("Прямой файл содержит DRM-метаданные");
    for(int i=0;i<e.getTrackCount();i++){
     e.selectTrack(i);
     if((e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0&&e.getSampleTrackIndex()>=0)throw new IOException("Защищённая дорожка");
     e.unselectTrack(i);
    }
   }
   if(!spec.accepts(video,audio)||(webmPair&&(e.getTrackCount()!=2||!MediaSpec.webmPair(vm,am))))throw new IOException("Дорожки не соответствуют выбранному формату");
  }finally{e.release();}
 }
 private String displayName(Uri uri,String fallback){
  try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
   if(c!=null&&c.moveToFirst()){String value=c.getString(0);if(value!=null&&!value.isEmpty()&&!value.contains("/")&&value.indexOf((char)92)<0)return value;}
  }catch(Exception ignored){}
  return fallback;
 }
 private void checkDestinationSpace(String folder,long bytes) throws IOException {
  if(!folder.isEmpty())return;
  File destination=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
  File root=destination.exists()?destination:Environment.getExternalStorageDirectory();
  if(new StatFs(root.getAbsolutePath()).getAvailableBytes()<bytes)throw new IOException("Недостаточно места для сохранения готового файла");
 }
 static File partialDir(Context c,String u,String fmt){
  String key=UUID.nameUUIDFromBytes((Python.getInstance().getModule("engine_dispatcher").callAttr("normalize",u).toString()+"\n"+fmt).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
  return new File(new File(c.getFilesDir(),"partial"),key);
 }
 private void work(Worker w){
  QueueStore.Job j=w.job;String folder=j.folder;
  Uri dest=null,subtitleDest=null;BundleStorage bundle=null;boolean published=false,folderFailure=false;
  try{
   if(w.cancelled)throw new IOException("Загрузка отменена");
   org.json.JSONArray selection=new org.json.JSONArray(j.format);
   MediaSpec spec;
   boolean webmPair=selection.length()==4&&!selection.isNull(1)&&"webm".equals(selection.optString(2))&&"av".equals(selection.optString(3));
   if("direct".equals(selection.optString(3))){
    if(selection.length()!=4||!"http-direct".equals(selection.optString(0))||!selection.isNull(1)||!"mp4".equals(selection.optString(2))||!SearchDiagnostics.directUrl(j.url)||!j.subtitle.isEmpty())throw new IOException("Некорректный прямой MP4");
    spec=new MediaSpec("mp4","direct");
   }else if(selection.length()==2)spec=MediaSpec.legacy();
   else if(selection.length()==4&&(selection.isNull(1)||webmPair))spec=new MediaSpec(selection.getString(2),selection.getString(3));
   else if(selection.length()==5&&selection.isNull(1)&&"hls-remux".equals(selection.optString(4))&&MediaSpec.hlsOutput(selection.optString(2),selection.optString(3)))spec=new MediaSpec(selection.getString(2),selection.getString(3));
   else throw new IOException("Некорректный формат задания");
   final String outputName=spec.outputName(j.title);
   SubtitleSpec subs=SubtitleSpec.parse(j.subtitle);if(!j.subtitle.isEmpty()&&subs==null)throw new IOException("Некорректный выбор субтитров");
   try{FolderAccess.verify(this,folder);}catch(Exception e){folderFailure=true;throw e;}
   if(w.cancelled)throw new IOException("Загрузка отменена");
   if(!w.dir.isDirectory()&&!w.dir.mkdirs())throw new IOException("Не удалось создать папку загрузки");
   if(new StatFs(w.dir.getAbsolutePath()).getAvailableBytes()<RESERVE)throw new IOException("Мало места во внутренней памяти");
   File f=new File(Python.getInstance().getModule("engine_dispatcher").callAttr("download",j.url,j.format,w.dir.getAbsolutePath(),new Callback(w),w.rateBytes(),w.retries,true,j.subtitle).toString());
   if(w.cancelled)throw new IOException("Загрузка отменена");
   w.beat("verify");
   try{
    if(!f.isFile()||f.length()==0||Files.isSymbolicLink(f.toPath())||!f.getCanonicalFile().getParentFile().equals(w.dir.getCanonicalFile())||!spec.matchesName(f.getName()))throw new IOException("Неверный выходной файл");
    verifyTracks(f,spec,webmPair);
   }catch(Exception e){w.failure="Не удалось подтвердить дорожки или контейнер "+spec.extension.toUpperCase(Locale.ROOT)+" на этом устройстве; временный файл сохранён";throw e;}
   File sidecar=subs==null?null:new File(w.dir,subs.stagedName());
   if(sidecar!=null&&(!sidecar.isFile()||sidecar.length()<=0||sidecar.length()>4L*1024*1024||Files.isSymbolicLink(sidecar.toPath())||!sidecar.getCanonicalFile().getParentFile().equals(w.dir.getCanonicalFile())))throw new IOException("Нет готового файла субтитров");
   org.json.JSONObject fileMetadata=FileMetadata.read(this,Uri.fromFile(f));w.beat("publish_wait");w.detail="Ожидание сохранения";
   acquirePublication(w,"publish_wait");try{
    if(w.cancelled)throw new IOException("Загрузка отменена");
    checkDestinationSpace(folder,f.length()+(sidecar==null?0:sidecar.length()));w.beginPublishing();
    try{FolderAccess.verify(this,folder);}catch(Exception e){folderFailure=true;throw e;}
    String requested=outputName;
    if(sidecar!=null){
     requested=SubtitleBundle.stem(outputName)+"."+spec.extension;
     bundle=BundleStorage.create(this,folder,outputName);
     bundle.prepare(folder);
     dest=bundle.createFile(requested,spec.mime);
    }else{
     ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.DISPLAY_NAME,outputName);cv.put(MediaStore.Downloads.MIME_TYPE,spec.mime);cv.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode");cv.put(MediaStore.Downloads.IS_PENDING,1);
     dest=folder.isEmpty()?getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv):android.provider.DocumentsContract.createDocument(getContentResolver(),FolderAccess.document(folder),spec.mime,outputName);
    }
    if(dest==null)throw new IOException("Не удалось создать файл");
    if(bundle!=null)bundle.verifyFile(dest,requested);
    try(OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Нет доступа к файлу");Files.copy(f.toPath(),out);}
    String actualName=bundle==null?displayName(dest,outputName):requested,subtitleName="";
    if(sidecar!=null){
     String desired=subs.outputName(actualName);
     subtitleDest=bundle.createFile(desired,subs.mime);
     if(subtitleDest==null||subtitleDest.equals(dest))throw new IOException("Не удалось создать отдельный файл субтитров");
     bundle.verifyFile(subtitleDest,desired);
     try(OutputStream out=getContentResolver().openOutputStream(subtitleDest)){if(out==null)throw new IOException("Нет доступа к файлу субтитров");Files.copy(sidecar.toPath(),out);}
     bundle.verifyFile(dest,actualName);bundle.verifyFile(subtitleDest,desired);
     subtitleName=desired;
    }
    if(folder.isEmpty()){ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.IS_PENDING,0);if(subtitleDest!=null&&getContentResolver().update(subtitleDest,cv,null,null)<=0)throw new IOException("Не удалось опубликовать субтитры");if(getContentResolver().update(dest,cv,null,null)<=0&&subtitleDest!=null)throw new IOException("Не удалось опубликовать медиа");}
    if(bundle!=null){bundle.verifyFile(dest,actualName);bundle.verifyFile(subtitleDest,subtitleName);}
    long now=SystemClock.elapsedRealtime();w.stats.stop(now);w.stats.endTimeline("done",System.currentTimeMillis());HistoryStore.add(this,dest,actualName,f.length(),w.stats.snapshot(now).elapsed,j.url,j.recordId,j.taskId,j.videoId,w.stats.encode(now),fileMetadata,j.categoryId,spec,j.format,j.subtitle,subtitleDest,subtitleName,bundle==null?"":bundle.name,bundle==null?"":bundle.directoryUri(),w.stats.engineTrace().encode());
    published=true;w.detail="Сохранено";w.percent=100;finishMessage("Сохранено: "+outputName);
   }finally{PUBLICATION_LOCK.unlock();}
  }catch(Exception e){
   w.finishing=true;
   if(!w.cancelled&&!folder.isEmpty()&&!FolderAccess.available(this,folder))folderFailure=true;
   if(!published&&bundle!=null){
    boolean sideOk=subtitleDest!=null&&subtitleDest.equals(dest)||bundle.rollbackFile(subtitleDest);
    boolean mediaOk=bundle.rollbackFile(dest);
    boolean dirOk=bundle.cleanupEmpty();
    if(!sideOk||!mediaOk||!dirOk)logWorker(w,"bundle rollback incomplete");
   }else if(!published&&dest!=null)try{if(folder.isEmpty())getContentResolver().delete(dest,null,null);else android.provider.DocumentsContract.deleteDocument(getContentResolver(),dest);}catch(Exception ignored){}
   if(!w.cancelled){
    errorLog=android.util.Log.getStackTraceString(e);
    if(!folderFailure&&RecoveryPolicy.networkPhase(w.phase)&&"transient".equals(w.failureKind))w.recoveryKind=networkReady?"transient":"network";
    else{if(folderFailure)w.failure="Папка недоступна";else if(w.failure.isEmpty()){
     DirectHttpDiagnostics direct=DirectHttpDiagnostics.parse(w.directRecord);
     w.failure=direct!=null&&direct.failed()?direct.summary():"permanent".equals(w.failureKind)?"Загрузка недоступна или отклонена сервером":"Ошибка загрузки; повторите задание";
    }finishMessage(w.failure);}
   }
   logWorker(w,(w.cancelled?"worker cancelled ":"worker exception ")+e.getClass().getSimpleName());
  }finally{
   w.finishing=true;
   long now=SystemClock.elapsedRealtime();w.stats.stop(now);
   if(!published){
    String next=!w.failure.isEmpty()?"error":"network".equals(w.recoveryKind)?"network":!w.recoveryKind.isEmpty()?"retry":w.stopReason.startsWith("manual")?"paused":"queued";
    w.stats.endTimeline(next,System.currentTimeMillis());MetricsStore.save(this,j.taskId,w.stats,now,true);
   }
   if(published)try{QueueStore.deletePartial(w.dir);}catch(Exception e){logWorker(w,"partial cleanup failed");}
   final boolean success=published,blocked=folderFailure&&!w.cancelled;
   MAIN.post(()->completeWorker(w,success,blocked));
  }
 }
 private void completeWorker(Worker w,boolean success,boolean folderFailure){
  try{
   if(workers.get(w.job.taskId)!=w)return;
   if(success)QueueStore.complete(this,w.job.taskId);
   else if(!w.failure.isEmpty())QueueStore.fail(this,w.job.taskId,w.failure);
   else if(!w.recoveryKind.isEmpty()){
    if("network".equals(w.recoveryKind))logWorker(w,"queued for network recovery");
    else if(!QueueStore.paused(this)){
     int attempt=QueueStore.defer(this,w.job.taskId,w.retries,System.currentTimeMillis());
     if(attempt>0){
      w.stats.retry();w.stats.event(System.currentTimeMillis(),"Запланировано восстановление");MetricsStore.save(this,w.job.taskId,w.stats,SystemClock.elapsedRealtime(),true);
      logWorker(w,"recovery scheduled attempt="+attempt);
     }else if(attempt==0){
      String reason="watchdog".equals(w.recoveryKind)?"Нет активности; лимит восстановления исчерпан":"Временная ошибка; лимит восстановления исчерпан";
      QueueStore.fail(this,w.job.taskId,reason);finishMessage(reason);logWorker(w,"recovery exhausted");
     }
    }
   }
   if(!success){
    for(QueueStore.Job current:QueueStore.jobs(this))if(current.taskId.equals(w.job.taskId)){
     String state=!current.failure.isEmpty()?"error":current.held||QueueStore.paused(this)?"paused":!networkReady?"network":RecoveryPolicy.remaining(current.retryAt,System.currentTimeMillis())>0?"retry":"queued";
     w.stats.endTimeline(state,System.currentTimeMillis());MetricsStore.save(this,w.job.taskId,w.stats,SystemClock.elapsedRealtime(),true);break;
    }
   }
   if(w.slotReduction()&&!success&&w.failure.isEmpty()&&w.recoveryKind.isEmpty())logWorker(w,"slot reduction returned to queue");
   if(AutomationPolicy.STOP.equals(w.stopReason)&&!success)logWorker(w,"automation returned to queue");
   if(folderFailure){QueueStore.block(this,w.job.folder);logWorker(w,"folder blocked");}
   logWorker(w,"worker end success="+success);
  }catch(Exception e){errorLog=android.util.Log.getStackTraceString(e);QueueStore.pause(this);resumeAfterSearch=false;}
  finally{
   workers.release(w.job.taskId,w);refreshActive();
   QueueWidget.request(this);PartialCleanup.request(this);
   DownloadService current=instance;if(current!=null&&!current.stopping)current.pump();
  }
 }
 @Override public IBinder onBind(Intent intent){return null;}
}

