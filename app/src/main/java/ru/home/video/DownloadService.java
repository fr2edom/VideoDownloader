package ru.home.video;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.provider.MediaStore;
import com.chaquo.python.Python;
import java.io.*;
import java.nio.file.Files;
public class DownloadService extends Service {
 static volatile boolean active=false,cancelled=false,individual=false; static volatile String folder="";
 static volatile DownloadService instance;
 static volatile DownloadMetrics metrics;
 static volatile int jobRateKiB,globalRateKiB;
 static volatile long jobEstimate;
 static DownloadMetrics.Snapshot statsFor(Context context,QueueStore.Job job){
  DownloadMetrics live=metrics;
  if(active&&live!=null&&job.taskId.equals(taskId))return live.snapshot(SystemClock.elapsedRealtime());
  return MetricsStore.load(context,job.taskId).snapshot(SystemClock.elapsedRealtime());
 }
 private PowerManager.WakeLock lock;
 private long last;
 private static volatile long lastActivity;
 private final Handler monitor = new Handler(Looper.getMainLooper());
 private final Runnable watchdog = new Runnable(){public void run(){if(QueueRunPolicy.stalled(active,cancelled,publishing,SystemClock.elapsedRealtime()-lastActivity)){QueueDiagnostics.log(DownloadService.this,"watchdog: no progress for 120s");requestPause(DownloadService.this);errorLog="Нет активности загрузки более 120 секунд. Очередь приостановлена; ожидание завершения сетевой операции."; }monitor.postDelayed(this,1000);}};
 static synchronized void requestPause(Context context){QueueStore.pause(context);individual=false;searchPause=false;resumeAfterSearch=false;if(active&&!publishing){cancelled=true;message="Приостановка загрузки…";detail="Ожидание завершения текущей операции";}QueueDiagnostics.log(context,"global pause active="+active+" publishing="+publishing+" searches="+searches);}
 private static synchronized void beginPublishing() throws IOException {if(cancelled)throw new IOException("Загрузка отменена");publishing=true;}
 static void logState(Context context,String event){QueueDiagnostics.log(context,event+" generation="+generation+" active="+active+" cancelled="+cancelled+" publishing="+publishing+" searches="+searches+" paused="+QueueStore.paused(context));}
 static volatile String link="", format="", label="", title="", message="", detail="", errorLog="";
 static volatile int percent=0; static volatile boolean unknown=true,publishing=false;
 static volatile Uri resultUri; static volatile long generation=0;
 static void update(int n,double speed,int eta,long bytes,long total,String stage){if(cancelled)return;lastActivity=SystemClock.elapsedRealtime();percent=Math.min(99,Math.max(0,n));unknown=total<=0;message="Загрузка: "+stage;detail=(total>0?percent+"% · ":"")+String.format(java.util.Locale.US,"%.1f / %s МБ · %.2f МБ/с",bytes/1048576.0,total>0?String.format(java.util.Locale.US,"%.1f",total/1048576.0):"?",speed/1048576)+(eta>=0?" · осталось: "+eta+" с":"");report(n,speed,eta,total,stage);}

 private static final String CHANNEL="downloads";
 @Override public void onCreate(){super.onCreate();instance=this;getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Загрузки",NotificationManager.IMPORTANCE_LOW));monitor.post(watchdog);logState(this,"service created");}
 private Notification.Builder builder(String message){return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_download).setContentTitle("VidLode").setContentText(message).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).setOnlyAlertOnce(true);}
 private Notification ongoing(String message,int n,boolean unknown){return builder(message).setOngoing(true).setProgress(100,n,unknown).addAction(new Notification.Action.Builder(null,"Отменить",PendingIntent.getService(this,1,new Intent(this,DownloadService.class).setAction("cancel"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).build()).build();}
 @Override public int onStartCommand(Intent intent,int flags,int id){if(intent!=null&&"cancel".equals(intent.getAction())){if(searches>0||active)requestPause(this);return START_NOT_STICKY;}startForeground(101,ongoing("Подготовка загрузки",0,true));if(!active){stopSelf();return START_NOT_STICKY;}PowerManager pm=getSystemService(PowerManager.class);if(lock==null){lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VidLode:download");lock.acquire(6*60*60*1000L);}if(intent!=null && "start".equals(intent.getAction()) && !started){started=true; work(link,format,title);}return START_NOT_STICKY;}
 public static void report(int n,double speed,int eta,long total,String stage){DownloadService s=instance;if(s==null)return;long now=SystemClock.elapsedRealtime();if(now-s.last<1000)return;s.last=now;String msg=stage+" · "+n+"% · "+String.format(java.util.Locale.US,"%.2f МБ/с",speed/1048576)+(eta>=0?" · "+eta+" с":"");s.getSystemService(NotificationManager.class).notify(101,s.ongoing(msg,Math.min(99,Math.max(0,n)),total<=0));}
 public static void finish(String msg){DownloadService s=instance;if(s!=null)s.getSystemService(NotificationManager.class).notify(102,s.builder(msg).setSmallIcon(android.R.drawable.stat_sys_download_done).setAutoCancel(true).build());}
 @Override public void onTimeout(int startId,int fgsType){requestPause(this);logState(this,"foreground service timeout");stopSelf();}
 @Override public void onDestroy(){monitor.removeCallbacks(watchdog);logState(this,"service destroyed");if(instance==this)instance=null;if(lock!=null&&lock.isHeld())lock.release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
 private boolean started=false;
 // Search gate: all transitions run on the main looper; worker reads volatile state.
 static volatile int searches=0;
 static boolean searchPause=false, resumeAfterSearch=false;
 static void beginSearch(){
  searches++;
  if(active){resumeAfterSearch=true;if(!cancelled&&!publishing){searchPause=true;cancelled=true;}}
 }
 static void endSearch(Context context){
  if(searches>0)searches--;
  if(searches!=0)return;
  boolean resume=resumeAfterSearch;resumeAfterSearch=false;
  if(active)return;
  DownloadService s=instance;
  QueueStore.Job next=resume?QueueStore.next(context):null;
  if(next==null){if(s!=null)s.stopSelf();return;}
  prepare(next);
  if(s!=null){s.started=true;s.work(link,format,title);}
  else try{context.startForegroundService(new Intent(context,DownloadService.class).setAction("start"));}
  catch(Exception e){active=false;QueueStore.pause(context);errorLog=android.util.Log.getStackTraceString(e);message="Не удалось возобновить загрузку";}
 }

 static volatile String recordId="",taskId="",videoId="";
 static void prepare(QueueStore.Job j){metrics=null;jobRateKiB=j.rateKiB;jobEstimate=j.estimatedBytes;lastActivity=SystemClock.elapsedRealtime();recordId=j.recordId;taskId=j.taskId;videoId=j.videoId;searchPause=false;individual=false;folder=j.folder;link=j.url;format=j.format;label=j.label;title=j.title;message="Подготовка загрузки";detail="";errorLog="";resultUri=null;percent=0;unknown=true;publishing=false;cancelled=false;generation++;active=true;}

 public class Callback {
  private final DownloadMetrics stats;
  private final String statsTaskId;
  private long lastCheckpoint;
  Callback(DownloadMetrics stats,String id){this.stats=stats;statsTaskId=id;}
  private void checkpoint(boolean force){long now=SystemClock.elapsedRealtime();if(force||now-lastCheckpoint>=5000){lastCheckpoint=now;MetricsStore.save(DownloadService.this,statsTaskId,stats,now,false);}}
  public void configure(boolean paired,long video,long audio){stats.configure(paired,video,audio);checkpoint(true);}
  public void beginStream(int index){stats.beginStream(index);}
  public void streamFinished(int index,long bytes){stats.finished(index,bytes,SystemClock.elapsedRealtime());checkpoint(true);}
  public void retry(){stats.retry();checkpoint(true);}
  public long rateBytes(){return ((long)QueueControls.effectiveRate(globalRateKiB,jobRateKiB))*1024L;}
  public void rateHeartbeat(){if(!cancelled&&statsTaskId.equals(taskId)){lastActivity=SystemClock.elapsedRealtime();checkpoint(false);}}
  public boolean cancelled(){return cancelled;}
  public void attempt(int n){if(cancelled)return;lastActivity=SystemClock.elapsedRealtime();message="Подготовка загрузки";detail="Получение форматов: попытка "+n+" из 6";logState(DownloadService.this,"extract attempt "+n);}
  public void report(int n,double speed,int eta,long bytes,long total,String stage){if(cancelled)return;long now=SystemClock.elapsedRealtime();stats.sample("Звук".equals(stage)?1:0,bytes,total,speed,eta,now);checkpoint(false);DownloadMetrics.Snapshot m=stats.snapshot(now);int remainingSeconds=m.remaining()>=0&&m.speed>0?(int)Math.min(Integer.MAX_VALUE,m.remaining()/m.speed):-1;update(Math.max(0,m.percent()),m.speed,remainingSeconds,m.loaded,m.total,stage);}

  public void merge(String v,String a,String out) throws IOException {
   update(99,0,-1,0,0,"Объединение");
   android.media.MediaExtractor ve=new android.media.MediaExtractor(), ae=new android.media.MediaExtractor(); android.media.MediaMuxer mux=null;
   try {ve.setDataSource(v);ae.setDataSource(a);int vi=track(ve,"video/"), ai=track(ae,"audio/");ve.selectTrack(vi);ae.selectTrack(ai);
    mux=new android.media.MediaMuxer(out,android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    int vt=mux.addTrack(ve.getTrackFormat(vi)),at=mux.addTrack(ae.getTrackFormat(ai));mux.start();copyTrack(ve,mux,vt);copyTrack(ae,mux,at);mux.stop();
   } finally {try {if(mux!=null)mux.release();} finally {ve.release();ae.release();}}
  }
  private int track(android.media.MediaExtractor e,String prefix) throws IOException {for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith(prefix))return i;}throw new IOException("Поток не найден: "+prefix);}
  private void copyTrack(android.media.MediaExtractor e,android.media.MediaMuxer m,int track) throws IOException {java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);android.media.MediaCodec.BufferInfo bi=new android.media.MediaCodec.BufferInfo();while(e.getSampleTime()>=0){if(cancelled)throw new IOException("Загрузка отменена");long size=e.getSampleSize();if(size>32L*1024*1024)throw new IOException("Слишком большой медиасэмпл");if(size>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)size);buf.clear();int n=e.readSampleData(buf,0);if(n<0)break;bi.set(0,n,e.getSampleTime(),(e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);m.writeSampleData(track,buf,bi);e.advance();}}
 }
 void verifyTracks(File f) throws IOException {
  android.media.MediaExtractor e=new android.media.MediaExtractor();
  try {e.setDataSource(f.getAbsolutePath()); boolean video=false,audio=false;
   for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null){video|=mime.startsWith("video/");audio|=mime.startsWith("audio/");}}
   if(!video||!audio)throw new IOException("В скачанном файле отсутствует видео или звук");
  } finally {e.release();}
 }
 private void checkTemporarySpace(File dir,long estimate,long recordedBytes) throws IOException {
  long available=new StatFs(dir.getAbsolutePath()).getAvailableBytes();
  long reserve=64L*1024*1024;
  // Only a conservative floor is enforced; metadata and old checkpoints may be approximate.
  if(available<reserve)throw new IOException("Мало места во внутренней памяти: требуется минимум 64 МБ свободного места");
  if(estimate>0&&estimate>recordedBytes&&estimate-recordedBytes>available-reserve)throw new IOException("Недостаточно места для оставшегося объёма загрузки (оценка)");
 }
 private void checkDestinationSpace(File source) throws IOException {
  if(!folder.isEmpty())return; // SAF provider may not expose reliable free capacity.
  File destination=android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
  File root=destination.exists()?destination:android.os.Environment.getExternalStorageDirectory();
  if(new StatFs(root.getAbsolutePath()).getAvailableBytes()<source.length())throw new IOException("Недостаточно места для сохранения готового файла");
 }
 static File partialDir(Context c,String u,String fmt){ String key=java.util.UUID.nameUUIDFromBytes((Python.getInstance().getModule("downloader").callAttr("normalize",u).toString()+"\n"+fmt).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();return new File(new File(c.getFilesDir(),"partial"),key);}
 void work(String u,String fmt,String videoTitle){String displayName=videoTitle.replaceAll("[\\p{Cntrl}/]", "_").replace((char)92, '_');displayName=displayName.replaceFirst("(?i)(\\.mp4)+$", "");if(displayName.isEmpty())displayName="Видео";if(displayName.length()>100)displayName=displayName.substring(0,100);final String outputName=displayName+".mp4";final long startedAt=SystemClock.elapsedRealtime();final String completedTaskId=taskId;globalRateKiB=QueueControls.rate(QueueStore.prefs(this).getInt("globalRateKiB",0));final int effectiveRate=QueueControls.effectiveRate(globalRateKiB,jobRateKiB);final int retries=QueueControls.retries(QueueStore.prefs(this).getInt("mediaRetries",10));final long estimate=jobEstimate;final DownloadMetrics taskStats=MetricsStore.load(this,completedTaskId);taskStats.start(startedAt);metrics=taskStats;logState(this,"worker start");new Thread(()->{File dir=null;Uri dest=null;boolean published=false;boolean folderFailure=false;try{
 if(cancelled)throw new IOException("Загрузка отменена");try{FolderAccess.verify(this,folder);}catch(Exception e){folderFailure=true;throw e;}
 if(cancelled)throw new IOException("Загрузка отменена");dir=partialDir(this,u,fmt);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Не удалось создать папку загрузки");checkTemporarySpace(dir,estimate,taskStats.snapshot(SystemClock.elapsedRealtime()).loaded);File f=new File(Python.getInstance().getModule("downloader").callAttr("download",u,fmt,dir.getAbsolutePath(),new Callback(taskStats,completedTaskId),((long)effectiveRate)*1024L,retries,true).toString());
 if(cancelled)throw new IOException("Загрузка отменена");verifyTracks(f);checkDestinationSpace(f);beginPublishing();try{FolderAccess.verify(this,folder);}catch(Exception e){folderFailure=true;throw e;}ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.DISPLAY_NAME,outputName);cv.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");cv.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode");cv.put(MediaStore.Downloads.IS_PENDING,1);dest=folder.isEmpty()?getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv):android.provider.DocumentsContract.createDocument(getContentResolver(),android.provider.DocumentsContract.buildDocumentUriUsingTree(Uri.parse(folder),android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(folder))),"video/mp4",outputName);if(dest==null)throw new IOException("Не удалось создать файл");try(OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Нет доступа к файлу");Files.copy(f.toPath(),out);}cv.clear();cv.put(MediaStore.Downloads.IS_PENDING,0);if(folder.isEmpty())getContentResolver().update(dest,cv,null,null);taskStats.stop(SystemClock.elapsedRealtime());HistoryStore.add(this,dest,outputName,f.length(),taskStats.snapshot(SystemClock.elapsedRealtime()).elapsed,u,recordId,taskId,videoId,taskStats.encode(SystemClock.elapsedRealtime()));published=true;resultUri=dest; message="Сохранено: "+outputName; percent=100; detail="100%"; finish(message);
 }catch(Exception e){if(!cancelled&&!folder.isEmpty()&&(publishing||!FolderAccess.available(this,folder)))folderFailure=true;if(dest!=null&&!published)try{if(folder.isEmpty())getContentResolver().delete(dest,null,null);else android.provider.DocumentsContract.deleteDocument(getContentResolver(),dest);}catch(Exception ignored){}if(!cancelled)errorLog=android.util.Log.getStackTraceString(e);logState(this,"worker exception "+e.getClass().getSimpleName());message=cancelled?"Загрузка отменена":"Ошибка загрузки. Сообщить об ошибке можно в настройках.";if(folderFailure&&!cancelled){QueueStore.block(this,folder);message="Папка недоступна. Выберите новую папку в приложении.";}if(!cancelled)finish(message);}finally{taskStats.stop(SystemClock.elapsedRealtime());if(!published)MetricsStore.save(this,completedTaskId,taskStats,SystemClock.elapsedRealtime(),true);if(dir!=null&&published){File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}final boolean success=published,blocked=folderFailure&&!cancelled;new Handler(Looper.getMainLooper()).post(()->{try{boolean temporary=searchPause;searchPause=false;
 if(success)QueueStore.complete(this,completedTaskId);else if(!blocked&&!individual&&!temporary)QueueStore.pause(this);
 boolean advance=instance==this&&QueueRunPolicy.advance(success,individual,temporary,blocked,QueueStore.paused(this));logState(this,"worker end success="+success+" advance="+advance);
 if(searches>0&&instance==this){resumeAfterSearch=!QueueStore.paused(this)&&(resumeAfterSearch||advance);active=false;started=false;getSystemService(NotificationManager.class).notify(101,ongoing("Ожидание завершения поиска",0,true));return;}
 QueueStore.Job next=advance?QueueStore.next(this):null;if(next!=null){prepare(next);work(link,format,title);}else{active=false;started=false;stopSelf();}}catch(Exception transitionError){active=false;started=false;QueueStore.pause(this);errorLog=android.util.Log.getStackTraceString(transitionError);message="Ошибка состояния очереди";logState(this,"queue transition failed");stopSelf();}});}}).start();}

 @Override public IBinder onBind(Intent intent){return null;}
}
