package ru.home.video;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Locale;

/** One user-requested alarm, no repeating polling or wake lock while deferred. */
final class ScheduleController {
    static final String ENABLED="scheduleEnabled",START="scheduleStart",END="scheduleEnd",DAYS="scheduleDays";
    static final String WAKE="ru.home.vidlode.SCHEDULE_WAKE",PAUSE="ru.home.vidlode.SCHEDULE_PAUSE";
    private static final String AT="scheduleAlarmAt",DEFERRED="scheduleDeferred";
    private static final int NOTICE=103,REQUEST=103;
    private static android.content.SharedPreferences prefs(Context c){return QueueStore.prefs(c);}
    static SchedulePolicy.Window window(Context c){
        android.content.SharedPreferences p=prefs(c);
        return SchedulePolicy.evaluate(p.getBoolean(ENABLED,false),p.getInt(START,SchedulePolicy.DEFAULT_START),p.getInt(END,SchedulePolicy.DEFAULT_END),p.getInt(DAYS,SchedulePolicy.ALL_DAYS),ZonedDateTime.now());
    }
    static boolean permitted(Context c){
        try{
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            return manager!=null&&(Build.VERSION.SDK_INT<31||manager.canScheduleExactAlarms());
        }catch(RuntimeException e){return false;}
    }
    private static PendingIntent alarm(Context c,boolean create){
        return PendingIntent.getBroadcast(c,REQUEST,new Intent(c,ScheduleReceiver.class).setAction(WAKE),
                PendingIntent.FLAG_IMMUTABLE|(create?PendingIntent.FLAG_UPDATE_CURRENT:PendingIntent.FLAG_NO_CREATE));
    }
    static boolean pendingDeferred(Context c){
        return prefs(c).getBoolean(DEFERRED,false)&&prefs(c).getLong(AT,0)>0&&alarm(c,false)!=null;
    }
    static boolean deferred(Context c){
        return prefs(c).getBoolean(ENABLED,false)&&!QueueStore.paused(c)&&!QueueStore.blocked(c)&&permitted(c)&&pendingDeferred(c);
    }
    static String label(long at){
        if(at==SchedulePolicy.NONE)return "";
        return DateTimeFormatter.ofPattern("EEE, dd.MM HH:mm",new Locale("ru")).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }
    static boolean runnable(Context c){
        return !QueueStore.paused(c)&&!QueueStore.blocked(c)&&QueueStore.hasRunnable(c,Collections.emptySet());
    }
    static boolean arm(Context c,long at,boolean deferred){
        if(at==SchedulePolicy.NONE||(deferred&&!permitted(c))){cancel(c);return false;}
        long target=Math.max(System.currentTimeMillis()+250,at);
        boolean prior=prefs(c).getBoolean(DEFERRED,false);
        if(prefs(c).getLong(AT,0)==target&&prior==deferred&&alarm(c,false)!=null)return true;
        PendingIntent pi=null;
        try{
            pi=alarm(c,true);
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            if(permitted(c))manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,target,pi);
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,target,pi);
            if(!prefs(c).edit().putLong(AT,target).putBoolean(DEFERRED,deferred).commit())throw new IllegalStateException("schedule preference write failed");
            if(deferred)showWaiting(c,target);
            else if(prior)removeNotice(c);
            QueueDiagnostics.log(c,"schedule alarm armed deferred="+deferred+" at="+target);
            return true;
        }catch(RuntimeException e){
            if(pi!=null)try{c.getSystemService(AlarmManager.class).cancel(pi);pi.cancel();}catch(RuntimeException ignored){}
            cancel(c);QueueDiagnostics.log(c,"schedule alarm unavailable "+e.getClass().getSimpleName());return false;
        }
    }
    static boolean deferIfClosed(Context c,SchedulePolicy.Window w){
        return !w.allowed&&permitted(c)&&runnable(c)&&arm(c,w.next,true);
    }
    static void cancel(Context c){
        boolean changed=prefs(c).contains(AT)||prefs(c).contains(DEFERRED);
        if(!changed)return;
        PendingIntent pi=alarm(c,false);
        if(pi!=null)try{c.getSystemService(AlarmManager.class).cancel(pi);pi.cancel();}catch(RuntimeException ignored){}
        if(changed){
            prefs(c).edit().remove(AT).remove(DEFERRED).commit();
            removeNotice(c);
            QueueDiagnostics.log(c,"schedule alarm cancelled");
        }
    }
    private static void removeNotice(Context c){
        try{c.getSystemService(NotificationManager.class).cancel(NOTICE);}catch(RuntimeException ignored){}
    }
    private static void showWaiting(Context c,long at){
        try{
            NotificationManager nm=c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("downloads","Загрузки",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(c,103,new Intent(c,MainActivity.class).setAction(QueueWidget.OPEN).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent pause=PendingIntent.getBroadcast(c,104,new Intent(c,ScheduleReceiver.class).setAction(PAUSE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            nm.notify(NOTICE,new Notification.Builder(c,"downloads").setSmallIcon(R.drawable.ic_vidlode_notification).setContentTitle("VidLode")
                .setContentText(SchedulePolicy.WAIT+" · "+label(at)).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null,"Приостановить все",pause).build()).build());
        }catch(RuntimeException e){QueueDiagnostics.log(c,"schedule notification unavailable");}
    }
    private ScheduleController(){}
}
