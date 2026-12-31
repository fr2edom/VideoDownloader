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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Launcher widget, updated only by queue events and the already running watchdog. */
public class QueueWidget extends AppWidgetProvider {
    // Separate launcher entries, one shared provider and one state snapshot.
    // Keep the original component name for installed widgets.
    public static final class Mini extends QueueWidget {}
    public static final class Speed extends QueueWidget {}
    public static final class Progress extends QueueWidget {}
    public static final class Controls extends QueueWidget {}

    private enum Kind {
        DETAIL(QueueWidget.class,R.layout.widget_queue,true,true,true,true,true,true),
        MINI(Mini.class,R.layout.widget_queue_mini,true,true,true,true,true,false),
        SPEED(Speed.class,R.layout.widget_queue_speed,false,false,true,false,true,false),
        PROGRESS(Progress.class,R.layout.widget_queue_progress,false,false,false,true,true,false),
        CONTROLS(Controls.class,R.layout.widget_queue_controls,false,false,false,false,false,true);

        final Class<? extends QueueWidget> receiver;
        final int layout;
        final boolean status,counts,speed,progress,updated,action;
        Kind(Class<? extends QueueWidget> receiver,int layout,boolean status,boolean counts,
             boolean speed,boolean progress,boolean updated,boolean action){
            this.receiver=receiver;this.layout=layout;this.status=status;this.counts=counts;
            this.speed=speed;this.progress=progress;this.updated=updated;this.action=action;
        }
    }
    private static final class Target {
        final int id; final Kind kind;
        Target(int id,Kind kind){this.id=id;this.kind=kind;}
    }
    private static final String PAUSE="ru.home.vidlode.widget.PAUSE";
    private static final String RESUME="ru.home.vidlode.widget.RESUME";
    static final String OPEN="ru.home.vidlode.widget.OPEN";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final AtomicBoolean POSTED=new AtomicBoolean();
    private static volatile Target[] targets;
    // Main looper only. Cache per instance so speed changes never redraw a
    // control-only widget, and deletion of one type cannot disable another.
    private static final Map<Integer,String> lastKeys=new HashMap<>();
    private static long lastSample=-1;

    private static Target[] installed(Context c){
        if(targets==null){
            AppWidgetManager manager=AppWidgetManager.getInstance(c);
            ArrayList<Target> found=new ArrayList<>();
            Set<Integer> live=new HashSet<>();
            for(Kind kind:Kind.values()){
                for(int id:manager.getAppWidgetIds(new ComponentName(c,kind.receiver))){
                    if(live.add(id))found.add(new Target(id,kind));
                }
            }
            lastKeys.keySet().retainAll(live);
            targets=found.toArray(new Target[0]);
        }
        return targets;
    }
    private static boolean canCommand(Context c,int id){
        for(Target target:installed(c))if(target.id==id&&target.kind.action)return true;
        return false;
    }
    static void request(Context context){
        // No repeated work when no widgets are installed.
        Target[] known=targets;
        if(known!=null&&known.length==0)return;
        Context c=context.getApplicationContext();
        if(POSTED.compareAndSet(false,true))MAIN.post(()->{
            POSTED.set(false);
            renderSafely(c,false);
        });
    }
    static void tick(Context context){
        try{
            int count=0;
            for(Target target:installed(context))if(target.kind.speed||target.kind.progress)count++;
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
        catch(RuntimeException e){lastKeys.clear();android.util.Log.w("VidLodeWidget","Update unavailable",e);}
    }
    private static void render(Context c,boolean force){
        Target[] installed=installed(c);
        if(installed.length==0){lastKeys.clear();lastSample=-1;return;}
        State state=null;
        try{state=new State(c);}catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Queue snapshot unavailable",e);}
        String status=state==null?"Очередь недоступна":state.status();
        String counts=state==null?"Активно: — · Ожидают: — · Пауза: —":"Активно: "+state.model.active+"/"+state.slots+" · Ожидают: "+state.model.waiting+" · Пауза: "+state.model.held;
        String miniCounts=state==null?"Активно — · Ждут —\nПауза —":state.model.active+"/"+state.slots+" активн. · "+state.model.waiting+" ждут\nНа паузе: "+state.model.held;
        String speed=state==null?"—":ByteFormat.rate(state.speed);
        int percent=state==null?-1:state.model.percent();
        String progress=percent<0?"Прогресс: —":"Прогресс: ≈ "+percent+"%";
        String shortProgress=percent>=0?"≈ "+percent+"%":state==null?"Нет данных":state.model.count()==0?"Очередь пуста":"Размер неизвестен";
        QueueWidgetPolicy.Action action=state==null?QueueWidgetPolicy.Action.OPEN:state.action();
        String button=action==QueueWidgetPolicy.Action.PAUSE?"Пауза":action==QueueWidgetPolicy.Action.RESUME?"Продолжить":"Очередь";
        String buttonDescription=action==QueueWidgetPolicy.Action.PAUSE?"Приостановить очередь":action==QueueWidgetPolicy.Action.RESUME?"Возобновить очередь":"Открыть очередь";
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        String updated=time();
        PendingIntent open=open(c);
        for(Target target:installed){
            Kind kind=target.kind;
            int id=target.id;
            String shownCounts=kind==Kind.MINI?miniCounts:counts;
            String shownProgress=kind==Kind.PROGRESS||kind==Kind.MINI?shortProgress:progress;
            String key=kind.name()+"|"+(kind.status?status:"")+"|"+(kind.counts?shownCounts:"")+"|"
                +(kind.speed?speed:"")+"|"+(kind.progress?shownProgress:"")+"|"+(kind.action?action:"");
            if(!force&&key.equals(lastKeys.get(id)))continue;
            try{
                RemoteViews v=new RemoteViews(c.getPackageName(),kind.layout);
                v.setOnClickPendingIntent(R.id.widget_root,open);
                if(kind.status)v.setTextViewText(R.id.widget_status,status);
                if(kind.counts)v.setTextViewText(R.id.widget_counts,shownCounts);
                if(kind.speed){
                    v.setTextViewText(R.id.widget_speed,speed);
                    v.setContentDescription(R.id.widget_speed,"Суммарная скорость: "+speed);
                }
                if(kind.progress){
                    v.setTextViewText(R.id.widget_progress_text,shownProgress);
                    v.setContentDescription(R.id.widget_progress_text,percent<0?shownProgress:"Прогресс: приблизительно "+percent+"%");
                    v.setProgressBar(R.id.widget_progress,100,Math.max(0,percent),false);
                    v.setViewVisibility(R.id.widget_progress,percent<0?View.INVISIBLE:View.VISIBLE);
                }
                if(kind.updated){
                    v.setTextViewText(R.id.widget_updated,updated);
                    v.setContentDescription(R.id.widget_updated,"Обновлено в "+updated);
                }
                if(kind.action){
                    v.setTextViewText(R.id.widget_action,kind==Kind.CONTROLS?"VidLode\n"+button:button);
                    v.setContentDescription(R.id.widget_action,buttonDescription);
                    v.setOnClickPendingIntent(R.id.widget_action,action==QueueWidgetPolicy.Action.OPEN?open:
                        command(c,id,action==QueueWidgetPolicy.Action.PAUSE?PAUSE:RESUME,PendingIntent.FLAG_UPDATE_CURRENT));
                }
                manager.updateAppWidget(id,v);
                lastKeys.put(id,key);
            }catch(RuntimeException e){
                lastKeys.remove(id);
                android.util.Log.w("VidLodeWidget","Instance update unavailable",e);
            }
        }
        lastSample=SystemClock.elapsedRealtime();
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] added){
        targets=null;renderSafely(c,true);
    }
    @Override public void onDeleted(Context c,int[] deleted){
        for(int id:deleted)for(String action:new String[]{PAUSE,RESUME}){
            PendingIntent p=command(c,id,action,PendingIntent.FLAG_NO_CREATE);if(p!=null)p.cancel();
        }
        targets=null;renderSafely(c,true);
    }
    @Override public void onDisabled(Context c){
        // This callback means the last widget of THIS component was removed,
        // not necessarily the last widget of VidLode.
        targets=null;renderSafely(c,false);
    }
    @Override public void onReceive(Context c,Intent intent){
        String action=intent.getAction();
        if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){targets=null;renderSafely(c,true);return;}
        if(!PAUSE.equals(action)&&!RESUME.equals(action)){super.onReceive(c,intent);return;}
        try{
            // The receiver is non-exported. Even an old pending intent must refer
            // to a currently installed widget and the CURRENT queue decision.
            int id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
            targets=null;
            if(id==AppWidgetManager.INVALID_APPWIDGET_ID||!canCommand(c,id))return;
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
