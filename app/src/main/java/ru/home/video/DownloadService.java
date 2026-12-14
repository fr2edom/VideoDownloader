package ru.home.video;
import android.app.*;
import android.content.*;
import android.os.*;
public class DownloadService extends Service {
 static volatile boolean active=false,cancelled=false;
 static volatile DownloadService instance;
 private PowerManager.WakeLock lock;
 private long last;
 private static final String CHANNEL="downloads";
 @Override public void onCreate(){super.onCreate();instance=this;getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Загрузки",NotificationManager.IMPORTANCE_LOW));}
 private Notification.Builder builder(String message){return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Video Downloader").setContentText(message).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).setOnlyAlertOnce(true);}
 private Notification ongoing(String message,int n,boolean unknown){return builder(message).setOngoing(true).setProgress(100,n,unknown).addAction(new Notification.Action.Builder(null,"Отменить",PendingIntent.getService(this,1,new Intent(this,DownloadService.class).setAction("cancel"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).build()).build();}
 @Override public int onStartCommand(Intent intent,int flags,int id){if(intent!=null&&"cancel".equals(intent.getAction())){cancelled=true;return START_NOT_STICKY;}startForeground(101,ongoing("Подготовка загрузки",0,true));if(!active){stopSelf();return START_NOT_STICKY;}PowerManager pm=getSystemService(PowerManager.class);if(lock==null){lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VideoDownloader:download");lock.acquire(6*60*60*1000L);}return START_NOT_STICKY;}
 public static void report(int n,double speed,int eta,long total,String stage){DownloadService s=instance;if(s==null)return;long now=SystemClock.elapsedRealtime();if(now-s.last<1000)return;s.last=now;String msg=stage+" · "+n+"% · "+String.format(java.util.Locale.US,"%.2f МБ/с",speed/1048576)+(eta>=0?" · "+eta+" с":"");s.getSystemService(NotificationManager.class).notify(101,s.ongoing(msg,Math.min(99,Math.max(0,n)),total<=0));}
 public static void finish(String msg){DownloadService s=instance;if(s!=null)s.getSystemService(NotificationManager.class).notify(102,s.builder(msg).setSmallIcon(android.R.drawable.stat_sys_download_done).setAutoCancel(true).build());}
 @Override public void onTimeout(int startId,int fgsType){cancelled=true;stopSelf();}
 @Override public void onDestroy(){instance=null;if(lock!=null&&lock.isHeld())lock.release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
 @Override public IBinder onBind(Intent intent){return null;}
}
