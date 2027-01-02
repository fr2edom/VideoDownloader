package ru.home.video;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Bundle;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import java.util.ArrayDeque;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Launcher widget, updated only by queue events and the already running watchdog. */
public class QueueWidget extends AppWidgetProvider {
    // Separate launcher entries, one shared provider and one state snapshot.
    // Keep the original component name for installed widgets.
    public static final class Mini extends QueueWidget {}
    public static final class Speed extends QueueWidget {}
    public static final class Progress extends QueueWidget {}
    public static final class Controls extends QueueWidget {}
    public static final class Add extends QueueWidget {}
    public static final class Library extends QueueWidget {}

    enum Kind {
        DETAIL(QueueWidget.class,R.layout.widget_queue,true,true,true,true,false,true),
        MINI(Mini.class,R.layout.widget_queue_mini,true,true,true,true,false,false),
        SPEED(Speed.class,R.layout.widget_queue_speed,false,false,true,false,false,false),
        PROGRESS(Progress.class,R.layout.widget_queue_progress,false,false,false,true,false,false),
        CONTROLS(Controls.class,R.layout.widget_queue_controls,false,false,false,false,false,true),
        ADD(Add.class,R.layout.widget_home_add,false,false,false,false,false,false),
        LIBRARY(Library.class,R.layout.widget_home_library,false,false,false,false,false,false);

        final Class<? extends QueueWidget> receiver;
        final int layout;
        final boolean status,counts,speed,progress,updated,action;
        Kind(Class<? extends QueueWidget> receiver,int layout,boolean status,boolean counts,
             boolean speed,boolean progress,boolean updated,boolean action){
            this.receiver=receiver;this.layout=layout;this.status=status;this.counts=counts;
            this.speed=speed;this.progress=progress;this.updated=updated;this.action=action;
        }
        boolean home(){return this==ADD||this==LIBRARY;}
        String title(){
            switch(this){
                case DETAIL:return "VidLode — Очередь";
                case MINI:return "VidLode — Мини-очередь";
                case SPEED:return "VidLode — Скорость";
                case PROGRESS:return "VidLode — Прогресс";
                case ADD:return "VidLode — Добавить ссылку";
                case LIBRARY:return "VidLode — Медиатека";
                default:return "VidLode — Управление";
            }
        }
    }
    static final class Target {
        final int id; final Kind kind; final int width,height;
        Target(int id,Kind kind,Bundle options){
            this.id=id;this.kind=kind;
            int w=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,0);
            int h=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0);
            width=w>0?w:kind==Kind.DETAIL||kind==Kind.PROGRESS||kind==Kind.ADD?250:110;
            height=h>0?h:kind==Kind.DETAIL||kind==Kind.MINI?140:kind.home()?56:52;
        }
    }
    private static final String PAUSE="ru.home.vidlode.widget.PAUSE";
    private static final String RESUME="ru.home.vidlode.widget.RESUME";
    static final String OPEN="ru.home.vidlode.widget.OPEN";
    static final String OPEN_ADD="ru.home.vidlode.widget.ADD";
    static final String OPEN_PASTE="ru.home.vidlode.widget.PASTE";
    static final String OPEN_LIBRARY="ru.home.vidlode.widget.LIBRARY";
    private static volatile boolean libraryDirty=true;
    private static int libraryCount=-1;
    static void historyChanged(Context c){
        libraryDirty=true;
        Target[] known=targets;
        if(known!=null){
            boolean present=false;for(Target t:known)if(t.kind==Kind.LIBRARY){present=true;break;}
            if(!present)return;
        }
        enqueue(c,HOME);
    }
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final AtomicBoolean POSTED=new AtomicBoolean();
    private static final int QUEUE=1,HOME=2,ALL=QUEUE|HOME;
    private static final AtomicInteger DIRTY=new AtomicInteger();
    // In-memory counters only, appended to the diagnostic export on demand.
    private static final AtomicLong queueSnapshots=new AtomicLong(),homeBatches=new AtomicLong(),
        historyReads=new AtomicLong(),sent=new AtomicLong(),unchanged=new AtomicLong(),samples=new AtomicLong();
    static String diagnostics(){
        return "widget counters (since process start): queueSnapshots="+queueSnapshots.get()
            +" homeBatches="+homeBatches.get()+" historyReads="+historyReads.get()
            +" hostUpdates="+sent.get()+" unchangedSkipped="+unchanged.get()+" watchdogSamples="+samples.get();
    }
    private static volatile Target[] targets;
    // Main looper only. Cache per instance so speed changes never redraw a
    // control-only widget, and deletion of one type cannot disable another.
    private static final Map<Integer,String> lastKeys=new HashMap<>();
    private static long lastSample=-1,graphSample=-1;
    private static final ArrayDeque<Double> speedHistory=new ArrayDeque<>();
    private static volatile boolean queueFinished;
    // Completion is a transient UI event, never inferred from deletion or empty queue.
    static void queueChanged(){queueFinished=false;}
    static void queueCompleted(){queueFinished=true;}
    private static WidgetLayoutPolicy fit(Target t,float scale){return WidgetLayoutPolicy.of(t.kind.name(),t.width,t.height,scale);}
    private static boolean graphFits(Target t,float scale){return t.kind==Kind.SPEED&&fit(t,scale).graph;}
    private static void collectGraph(boolean enabled,boolean transferring,boolean interactive,double speed,long now){
        if(!enabled||!transferring||!interactive){speedHistory.clear();graphSample=-1;return;}
        if(graphSample>=0&&now-graphSample<QueueWidgetPolicy.SAMPLE_MS)return;
        if(graphSample>=0&&now-graphSample>15000)speedHistory.clear();
        if(speedHistory.size()>=12)speedHistory.removeFirst();
        speedHistory.addLast(Double.isFinite(speed)?Math.max(0,speed):0);
        graphSample=now;
    }
    private static Bitmap drawGraph(int color){
        Bitmap b=Bitmap.createBitmap(240,28,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f);
        double max=1;for(double n:speedHistory)max=Math.max(max,n);
        Path line=new Path();int i=0;
        for(double n:speedHistory){
            float x=2+236f*i/Math.max(1,speedHistory.size()-1),y=26-(float)(n/max*24);
            if(i++==0)line.moveTo(x,y);else line.lineTo(x,y);
        }
        canvas.drawPath(line,paint);return b;
    }
    private static String etaText(long seconds){
        if(seconds<0)return "—";
        if(seconds<60)return "≈ "+seconds+" с";
        if(seconds<3600)return "≈ "+((seconds+59)/60)+" мин";
        if(seconds<86400)return "≈ "+(seconds/3600)+" ч "+(seconds%3600/60)+" мин";
        return "≈ "+(seconds/86400)+" д "+(seconds%86400/3600)+" ч";
    }

    private static Target[] installed(Context c){
        if(targets==null){
            AppWidgetManager manager=AppWidgetManager.getInstance(c);
            ArrayList<Target> found=new ArrayList<>();
            Set<Integer> live=new HashSet<>();
            for(Kind kind:Kind.values()){
                for(int id:manager.getAppWidgetIds(new ComponentName(c,kind.receiver))){
                    if(live.add(id))found.add(new Target(id,kind,manager.getAppWidgetOptions(id)));
                }
            }
            lastKeys.keySet().retainAll(live);
            targets=found.toArray(new Target[0]);
        }
        return targets;
    }
    static Kind kindForId(Context c,int id){
        if(id<=0)return null;
        try{
            android.appwidget.AppWidgetProviderInfo info=AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
            if(info==null)return null;
            for(Kind kind:Kind.values())if(new ComponentName(c,kind.receiver).equals(info.provider))return kind;
        }catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Configuration target unavailable",e);}
        return null;
    }
    static Target[] configurationTargets(Context c){targets=null;return installed(c);}
    static void configurationChanged(Context c,int id){
        // Activity is on the main looper. Refresh synchronously before returning RESULT_OK.
        targets=null;lastKeys.remove(id);renderSafely(c,false);
    }
    private static boolean canCommand(Context c,int id){
        for(Target target:installed(c))if(target.id==id&&target.kind.action)return true;
        return false;
    }
    static void request(Context context){
        Target[] known=targets;
        if(known!=null){
            boolean queue=false;for(Target t:known)if(!t.kind.home()){queue=true;break;}
            if(!queue)return;
        }
        enqueue(context,QUEUE);
    }
    private static void enqueue(Context context,int mask){
        Context c=context.getApplicationContext();
        DIRTY.getAndUpdate(value->value|mask);
        if(POSTED.compareAndSet(false,true))MAIN.post(()->{
            POSTED.set(false);
            int work=DIRTY.getAndSet(0);
            if(work!=0)renderSafely(c,false,work);
        });
    }
    static void tick(Context context){
        try{
            PowerManager power=context.getSystemService(PowerManager.class);
            if(power==null||!power.isInteractive())return;
            int count=0;boolean speed=false;
            for(Target target:installed(context)){
                if(target.kind.speed||target.kind.progress)count++;
                speed|=target.kind.speed;
            }
            if(count==0)return;
            long now=SystemClock.elapsedRealtime();
            if(QueueWidgetPolicy.sampleDue(lastSample,now,true,count,speed)){
                lastSample=now;samples.incrementAndGet();
                request(context);
            }
        }catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Sample unavailable",e);}
    }

    private static final class State {
        final QueueWidgetPolicy model=new QueueWidgetPolicy();
        final boolean paused,engaged,blocked,searching,saving,failed;
        final int slots,draining;
        final String recovery;
        final double speed;
        State(Context c,boolean metrics){
            paused=QueueStore.paused(c);blocked=QueueStore.blocked(c);
            searching=DownloadService.searches>0&&DownloadService.resumeAfterSearch;
            engaged=DownloadService.engaged(c)||searching;
            saving=DownloadService.anyPublishing();slots=DownloadService.slots(c);
            draining=DownloadService.slotDrainCount();recovery=DownloadService.waitingReason(c);
            speed=metrics?DownloadService.aggregateSpeed():0;
            boolean errors=false;
            for(QueueStore.Job j:QueueStore.jobs(c)){
                errors|=j.held&&!j.failure.isEmpty();
                boolean running=DownloadService.isRunning(j.taskId);
                if(metrics){
                    DownloadMetrics.Snapshot m=DownloadService.statsFor(c,j);
                    model.add(running,j.held,m.loaded,m.total,j.estimatedBytes);
                }else model.add(running,j.held,0,0,0);
            }
            failed=errors;
        }
        QueueWidgetPolicy.Action action(){return model.action(paused,engaged,blocked);}
        boolean transferring(){return !paused&&!blocked&&!searching&&!saving&&recovery.isEmpty()&&model.active>0;}
        QueueWidgetPolicy.Tone tone(){return model.tone(paused,blocked,failed,transferring(),queueFinished);}
        String status(){
            if(model.count()==0&&!blocked&&queueFinished)return "Завершено";
            if(failed&&model.active==0&&!paused&&!blocked&&model.waiting==0)return "Ошибка загрузки";
            return model.status(paused,engaged,blocked,saving,searching,recovery,draining);
        }
    }
    private static PendingIntent open(Context c){return open(c,OPEN,91);}
    private static PendingIntent open(Context c,String action,int requestCode){
        Intent i=new Intent(c,MainActivity.class).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c,requestCode,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static PendingIntent command(Context c,int id,String action,int flags){
        Intent i=new Intent(c,QueueWidget.class).setAction(action)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        return PendingIntent.getBroadcast(c,id,i,PendingIntent.FLAG_IMMUTABLE|flags);
    }
    private static void renderSafely(Context c,boolean force){renderSafely(c,force,ALL);}
    private static void renderSafely(Context c,boolean force,int mask){
        try{render(c,force,mask);}
        catch(RuntimeException e){lastKeys.clear();android.util.Log.w("VidLodeWidget","Update unavailable",e);}
    }
    // Home shortcuts never read the clipboard, start a transfer, or probe media files.
    // Count is the number of history records (including unavailable files), not a disk scan.
    private static void renderHome(Context c,Target[] all,boolean force){
        boolean hasHome=false;for(Target t:all)if(t.kind.home()){hasHome=true;break;}
        if(!hasHome)return;
        homeBatches.incrementAndGet();
        float scale=Math.max(1,c.getResources().getConfiguration().fontScale);
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        boolean needCount=false;
        for(Target t:all)if(t.kind==Kind.LIBRARY&&fit(t,scale).libraryCount&&WidgetAppearance.read(c,t.id).counts){needCount=true;break;}
        if(needCount&&(force||libraryDirty)){
            libraryDirty=false;historyReads.incrementAndGet();
            try{libraryCount=HistoryStore.widgetCount(c);}catch(RuntimeException e){libraryCount=-1;}
        }
        for(Target t:all){
            if(!t.kind.home())continue;
            try{
                WidgetAppearance style=WidgetAppearance.read(c,t.id);
                WidgetLayoutPolicy layout=fit(t,scale);
                boolean showCount=t.kind==Kind.LIBRARY&&style.counts&&layout.libraryCount;
                String count=libraryCount<0?"Нет данных":"Записей: "+libraryCount;
                String key=t.kind.name()+"|"+style.key()+"|"+layout.key()+"|"+(showCount?count:"");
                if(!force&&key.equals(lastKeys.get(t.id))){unchanged.incrementAndGet();continue;}
                RemoteViews v=new RemoteViews(c.getPackageName(),t.kind.layout);
                v.setInt(R.id.widget_root,"setBackgroundResource",style.background());
                if(t.kind==Kind.ADD){
                    PendingIntent manual=open(c,OPEN_ADD,92);
                    v.setOnClickPendingIntent(R.id.widget_root,manual);
                    v.setOnClickPendingIntent(R.id.widget_manual,manual);
                    v.setOnClickPendingIntent(R.id.widget_paste,open(c,OPEN_PASTE,93));
                    v.setTextColor(R.id.widget_manual,style.primary());
                    v.setTextViewText(R.id.widget_paste,layout.compact?"Вставить":"Вставить ссылку");
                    v.setInt(R.id.widget_paste,"setBackgroundResource",style.actionBackground());
                    v.setTextColor(R.id.widget_paste,style.actionText());
                }else{
                    v.setOnClickPendingIntent(R.id.widget_root,open(c,OPEN_LIBRARY,94));
                    v.setTextColor(R.id.widget_title,style.primary());
                    v.setViewVisibility(R.id.widget_library_mark,layout.compact?View.GONE:View.VISIBLE);
                    v.setTextViewText(R.id.widget_library_count,count);
                    v.setTextColor(R.id.widget_library_count,style.secondary());
                    v.setViewVisibility(R.id.widget_library_count,showCount?View.VISIBLE:View.GONE);
                }
                manager.updateAppWidget(t.id,v);sent.incrementAndGet();
                lastKeys.put(t.id,key);
            }catch(RuntimeException e){
                lastKeys.remove(t.id);
                android.util.Log.w("VidLodeWidget","Home widget update unavailable",e);
            }
        }
    }
    private static void render(Context c,boolean force,int mask){
        boolean discover=targets==null;
        Target[] installed=installed(c);
        if(discover)mask|=ALL;
        if((mask&HOME)!=0)renderHome(c,installed,force);
        if((mask&QUEUE)==0)return;
        ArrayList<Target> queueTargets=new ArrayList<>();
        for(Target t:installed)if(!t.kind.home())queueTargets.add(t);
        installed=queueTargets.toArray(new Target[0]);
        if(installed.length==0){lastSample=-1;speedHistory.clear();graphSample=-1;return;}
        boolean metrics=false;for(Target t:installed)metrics|=t.kind.speed||t.kind.progress;
        State state=null;queueSnapshots.incrementAndGet();
        try{state=new State(c,metrics);}catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Queue snapshot unavailable",e);}
        String status=state==null?"Очередь недоступна":state.status();
        String counts=state==null?"Активно: — · Ожидают: — · Пауза: —":"Активно: "+state.model.active+"/"+state.slots+" · Ждут: "+state.model.waiting+" · Пауза: "+state.model.held;
        String miniCounts=state==null?"Активно — · Ждут —":state.model.active+"/"+state.slots+" активн. · "+state.model.waiting+" ждут"+(state.model.held>0?" · "+state.model.held+" пауза":"");
        String speed=state==null?"—":ByteFormat.rate(state.speed);
        int percent=state==null?-1:state.model.percent();
        String shownProgress=percent>=0?"≈ "+percent+"%":state==null?"Нет данных":state.model.count()==0?status:"Размер неизвестен";
        String volume=state==null?"—":state.model.count()==0?"0 Б":ByteFormat.size(state.model.received())+" / "+(state.model.expected()<0?"—":"≈ "+ByteFormat.size(state.model.expected()));
        String eta=state==null?"—":etaText(state.model.eta(state.speed,state.transferring()));
        QueueWidgetPolicy.Tone tone=state==null?QueueWidgetPolicy.Tone.ERROR:state.tone();
        QueueWidgetPolicy.Action action=state==null?QueueWidgetPolicy.Action.OPEN:state.action();
        String button=action==QueueWidgetPolicy.Action.PAUSE?"Ⅱ Пауза":action==QueueWidgetPolicy.Action.RESUME?"▶ Продолжить":"Очередь";
        String buttonDescription=action==QueueWidgetPolicy.Action.PAUSE?"Приостановить очередь":action==QueueWidgetPolicy.Action.RESUME?"Возобновить очередь":"Открыть очередь";
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        float scale=Math.max(1,c.getResources().getConfiguration().fontScale);
        boolean hasGraph=false;
        Map<Integer,WidgetAppearance> styles=new HashMap<>();
        for(Target t:installed){
            WidgetAppearance style=WidgetAppearance.read(c,t.id);
            styles.put(t.id,style);
            if(style.graph&&graphFits(t,scale))hasGraph=true;
        }
        PowerManager power=c.getSystemService(PowerManager.class);
        collectGraph(hasGraph,state!=null&&state.transferring(),power!=null&&power.isInteractive(),state==null?0:state.speed,SystemClock.elapsedRealtime());
        String graphKey=speedHistory.toString();
        Map<Integer,Bitmap> graphs=new HashMap<>();
        PendingIntent open=open(c);
        for(Target target:installed){
            Kind kind=target.kind;
            int id=target.id;
            WidgetAppearance appearance=styles.get(id);
            int accent=appearance.accent(tone);
            WidgetLayoutPolicy layout=fit(target,scale);
            String shownCounts=kind==Kind.MINI||layout.compact?miniCounts:counts;
            boolean showVolume=appearance.volume&&kind.progress&&layout.volume;
            boolean showEta=appearance.eta&&kind.progress&&layout.eta;
            boolean showCounts=kind.counts&&appearance.counts&&layout.counts;
            boolean showGraph=appearance.graph&&layout.graph&&speedHistory.size()>=2;
            String progressText=layout.compact&&percent<0&&state!=null&&state.model.count()>0?"Нет размера":shownProgress;
            // Queue cards already show the status; give the freed row to useful metrics.
            boolean showProgressText=!kind.status||!progressText.equals(status);
            String controlText=layout.compact?(action==QueueWidgetPolicy.Action.PAUSE?"Пауза":action==QueueWidgetPolicy.Action.RESUME?"Продолжить":"Очередь"):button;
            String key=kind.name()+"|"+appearance.key()+"|"+(kind==Kind.CONTROLS?"":tone)+"|"+layout.key()
                +"|"+(kind.status?status:"")+"|"+(showCounts?shownCounts:"")
                +"|"+(kind.speed?speed:"")+"|"+(kind.progress&&showProgressText?progressText:"")
                +"|"+(showVolume?volume:"")+"|"+(showEta?eta:"")+"|"+(showGraph?graphKey:"")+"|"+(kind.action?action:"");
            if(!force&&key.equals(lastKeys.get(id))){unchanged.incrementAndGet();continue;}
            try{
                RemoteViews v=new RemoteViews(c.getPackageName(),kind.layout);
                v.setOnClickPendingIntent(R.id.widget_root,open);
                if(kind!=Kind.CONTROLS){
                    v.setInt(R.id.widget_root,"setBackgroundResource",appearance.background());
                    v.setTextColor(R.id.widget_title,appearance.primary());
                    v.setViewVisibility(R.id.widget_title,layout.title?View.VISIBLE:View.GONE);
                    v.setViewVisibility(R.id.widget_mark,layout.title?View.VISIBLE:View.GONE);
                    if(kind!=Kind.PROGRESS)v.setViewVisibility(R.id.widget_header,layout.title?View.VISIBLE:View.GONE);
                }
                if(kind.status){
                    v.setTextViewText(R.id.widget_status,status);
                    v.setTextColor(R.id.widget_status,accent);
                }
                if(kind.counts){
                    v.setTextViewText(R.id.widget_counts,shownCounts);
                    v.setTextColor(R.id.widget_counts,appearance.secondary());
                    v.setViewVisibility(R.id.widget_counts,showCounts?View.VISIBLE:View.GONE);
                }
                if(kind.speed){
                    v.setTextViewText(R.id.widget_speed,speed);
                    v.setTextColor(R.id.widget_speed,kind==Kind.SPEED?accent:appearance.primary());
                    v.setContentDescription(R.id.widget_speed,"Суммарная скорость: "+speed);
                }
                if(kind.progress){
                    v.setTextViewText(R.id.widget_progress_text,progressText);
                    v.setViewVisibility(R.id.widget_progress_text,showProgressText?View.VISIBLE:View.GONE);
                    v.setTextColor(R.id.widget_progress_text,kind==Kind.PROGRESS?accent:appearance.primary());
                    v.setContentDescription(R.id.widget_progress_text,percent<0?shownProgress:"Прогресс: приблизительно "+percent+"%");
                    v.setProgressBar(R.id.widget_progress,100,Math.max(0,percent),false);
                    v.setViewVisibility(R.id.widget_progress,percent<0?View.GONE:View.VISIBLE);
                    v.setTextViewText(R.id.widget_volume,volume);
                    v.setTextColor(R.id.widget_volume,appearance.secondary());
                    v.setViewVisibility(R.id.widget_volume,showVolume?View.VISIBLE:View.GONE);
                    v.setTextViewText(R.id.widget_eta,kind==Kind.PROGRESS?eta:"Осталось: "+eta);
                    v.setTextColor(R.id.widget_eta,appearance.secondary());
                    v.setViewVisibility(R.id.widget_eta,showEta?View.VISIBLE:View.GONE);
                    if(kind==Kind.PROGRESS)v.setViewVisibility(R.id.widget_details,showVolume||showEta?View.VISIBLE:View.GONE);
                }
                if(kind==Kind.SPEED){
                    v.setViewVisibility(R.id.widget_graph,showGraph?View.VISIBLE:View.GONE);
                    if(showGraph){Bitmap graph=graphs.get(accent);if(graph==null){graph=drawGraph(accent);graphs.put(accent,graph);}v.setImageViewBitmap(R.id.widget_graph,graph);}
                }
                if(kind.action){
                    v.setInt(R.id.widget_action,"setBackgroundResource",appearance.actionBackground());
                    v.setTextColor(R.id.widget_action,appearance.actionText());
                    v.setTextViewText(R.id.widget_action,kind==Kind.CONTROLS&&layout.twoLineControl?"VidLode\n"+controlText:controlText);
                    v.setContentDescription(R.id.widget_action,buttonDescription);
                    v.setOnClickPendingIntent(R.id.widget_action,action==QueueWidgetPolicy.Action.OPEN?open:
                        command(c,id,action==QueueWidgetPolicy.Action.PAUSE?PAUSE:RESUME,PendingIntent.FLAG_UPDATE_CURRENT));
                }
                manager.updateAppWidget(id,v);sent.incrementAndGet();
                lastKeys.put(id,key);
            }catch(RuntimeException e){
                lastKeys.remove(id);
                android.util.Log.w("VidLodeWidget","Instance update unavailable",e);
            }
        }
        lastSample=SystemClock.elapsedRealtime();
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager manager,int id,Bundle options){
        targets=null;lastKeys.remove(id);renderSafely(c,false);
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] added){
        targets=null;for(int id:added)lastKeys.remove(id);renderSafely(c,false);
    }
    @Override public void onDeleted(Context c,int[] deleted){
        for(int id:deleted){
            WidgetAppearance.remove(c,id);
            lastKeys.remove(id);
            for(String action:new String[]{PAUSE,RESUME}){
                PendingIntent p=command(c,id,action,PendingIntent.FLAG_NO_CREATE);if(p!=null)p.cancel();
            }
        }
        targets=null;renderSafely(c,false);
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
            State state=new State(c,false);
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
        }finally{renderSafely(c,false,QUEUE);}
    }
}




