package ru.home.video;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Launcher widget, updated only by queue events and the already running watchdog. */
public final class QueueWidget extends AppWidgetProvider {
    private static final String PAUSE="ru.home.vidlode.widget.PAUSE";
    private static final String RESUME="ru.home.vidlode.widget.RESUME";
    static final String OPEN="ru.home.vidlode.widget.OPEN";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final AtomicBoolean POSTED=new AtomicBoolean();
    private static volatile int[] ids;
    // Main looper only.
    private static String lastKey="";
    private static long lastSample=-1;

    private static int[] installed(Context c){
        if(ids==null)ids=AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,QueueWidget.class));
        return ids;
    }
    static void request(Context context){
        // No repeated work when no widgets are installed.
        int[] known=ids;
        if(known!=null&&known.length==0)return;
        Context c=context.getApplicationContext();
        if(POSTED.compareAndSet(false,true))MAIN.post(()->{
            POSTED.set(false);
            renderSafely(c,false);
        });
    }
    static void tick(Context context){
        try{
            int count=installed(context).length;
            if(count==0)return;
            PowerManager power=context.getSystemService(PowerManager.class);
            long now=SystemClock.elapsedRealtime();
            if(QueueWidgetPolicy.sampleDue(lastSample,now,power!=null&&power.isInteractive(),count)){
                lastSample=now;
                request(context);
            }
        }catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Sample unavailable",e);}
    }

    private static final class State {
        final QueueWidgetPolicy model=new QueueWidgetPolicy();
        final boolean paused,engaged,blocked,searching,saving;
        final int slots,draining;
        final String recovery;
        final double speed;
        State(Context c){
            paused=QueueStore.paused(c);blocked=QueueStore.blocked(c);
            searching=DownloadService.searches>0&&DownloadService.resumeAfterSearch;
            engaged=DownloadService.engaged()||searching;
            saving=DownloadService.anyPublishing();slots=DownloadService.slots(c);
            draining=DownloadService.slotDrainCount();recovery=DownloadService.waitingReason();
            speed=DownloadService.aggregateSpeed();
            for(QueueStore.Job j:QueueStore.jobs(c)){
                DownloadMetrics.Snapshot m=DownloadService.statsFor(c,j);
                model.add(DownloadService.isRunning(j.taskId),j.held,m.loaded,m.total,j.estimatedBytes);
            }
        }
        QueueWidgetPolicy.Action action(){return model.action(paused,engaged,blocked);}
        String status(){return model.status(paused,engaged,blocked,saving,searching,recovery,draining);}
    }
    private static PendingIntent open(Context c){
        Intent i=new Intent(c,MainActivity.class).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c,91,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static PendingIntent command(Context c,int id,String action,int flags){
        Intent i=new Intent(c,QueueWidget.class).setAction(action)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        return PendingIntent.getBroadcast(c,id,i,PendingIntent.FLAG_IMMUTABLE|flags);
    }
    private static String time(){return new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date());}
    private static void renderSafely(Context c,boolean force){
        try{render(c,force);}
        catch(RuntimeException e){lastKey="";android.util.Log.w("VidLodeWidget","Update unavailable",e);}
    }
    private static void render(Context c,boolean force){
        int[] targets=installed(c);
        if(targets.length==0){lastKey="";return;}
        State state=null;
        try{state=new State(c);}catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Queue snapshot unavailable",e);}
        String status=state==null?"Очередь недоступна":state.status();
        String counts=state==null?"Активно: — · Ожидают: — · Пауза: —":"Активно: "+state.model.active+"/"+state.slots+" · Ожидают: "+state.model.waiting+" · Пауза: "+state.model.held;
        String speed=state==null?"—":ByteFormat.rate(state.speed);
        int percent=state==null?-1:state.model.percent();
        String progress=percent<0?"Прогресс: —":"Прогресс: ≈ "+percent+"%";
        QueueWidgetPolicy.Action action=state==null?QueueWidgetPolicy.Action.OPEN:state.action();
        String button=action==QueueWidgetPolicy.Action.PAUSE?"Пауза":action==QueueWidgetPolicy.Action.RESUME?"Продолжить":"Очередь";
        String buttonDescription=action==QueueWidgetPolicy.Action.PAUSE?"Приостановить очередь":action==QueueWidgetPolicy.Action.RESUME?"Возобновить очередь":"Открыть очередь";
        String key=status+"|"+counts+"|"+speed+"|"+progress+"|"+action;
        if(!force&&key.equals(lastKey))return;
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        String updated=time();
        for(int id:targets){
            RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_queue);
            v.setTextViewText(R.id.widget_status,status);
            v.setTextViewText(R.id.widget_counts,counts);
            v.setTextViewText(R.id.widget_speed,speed);
            v.setContentDescription(R.id.widget_speed,"Суммарная скорость: "+speed);
            v.setTextViewText(R.id.widget_progress_text,progress);
            v.setTextViewText(R.id.widget_updated,updated);
            v.setContentDescription(R.id.widget_updated,"Обновлено в "+updated);
            v.setProgressBar(R.id.widget_progress,100,Math.max(0,percent),false);
            v.setViewVisibility(R.id.widget_progress,percent<0?View.INVISIBLE:View.VISIBLE);
            v.setTextViewText(R.id.widget_action,button);
            v.setContentDescription(R.id.widget_action,buttonDescription);
            v.setOnClickPendingIntent(R.id.widget_root,open(c));
            v.setOnClickPendingIntent(R.id.widget_action,action==QueueWidgetPolicy.Action.OPEN?open(c):
                command(c,id,action==QueueWidgetPolicy.Action.PAUSE?PAUSE:RESUME,PendingIntent.FLAG_UPDATE_CURRENT));
            manager.updateAppWidget(id,v);
        }
        lastKey=key;lastSample=SystemClock.elapsedRealtime();
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] added){
        ids=null;renderSafely(c,true);
    }
    @Override public void onDeleted(Context c,int[] deleted){
        for(int id:deleted)for(String action:new String[]{PAUSE,RESUME}){
            PendingIntent p=command(c,id,action,PendingIntent.FLAG_NO_CREATE);if(p!=null)p.cancel();
        }
        ids=null;renderSafely(c,true);
    }
    @Override public void onDisabled(Context c){ids=new int[0];lastKey="";lastSample=-1;}
    @Override public void onReceive(Context c,Intent intent){
        String action=intent.getAction();
        if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){ids=null;renderSafely(c,true);return;}
        if(!PAUSE.equals(action)&&!RESUME.equals(action)){super.onReceive(c,intent);return;}
        try{
            // The receiver is non-exported. Even an old pending intent must refer
            // to a currently installed widget and the CURRENT queue decision.
            int id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
            ids=null;
            if(id==AppWidgetManager.INVALID_APPWIDGET_ID||Arrays.stream(installed(c)).noneMatch(x->x==id))return;
            State state=new State(c);
            if(PAUSE.equals(action)&&state.action()==QueueWidgetPolicy.Action.PAUSE){
                DownloadService.requestPause(c);
            }else if(RESUME.equals(action)&&state.action()==QueueWidgetPolicy.Action.RESUME){
                // Resume global pause ONLY. No retry reset or unhold of tasks.
                QueueStore.resume(c);
                DownloadService.requestStart(c);
                if(QueueStore.paused(c))Toast.makeText(c,"Не удалось возобновить. Откройте VidLode.",Toast.LENGTH_LONG).show();
            }
        }catch(RuntimeException e){
            android.util.Log.w("VidLodeWidget","Action unavailable",e);
            Toast.makeText(c,"Не удалось выполнить действие. Откройте VidLode.",Toast.LENGTH_LONG).show();
        }finally{renderSafely(c,true);}
    }
}
