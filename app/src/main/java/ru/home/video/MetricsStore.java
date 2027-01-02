package ru.home.video;

import android.content.Context;
import android.content.SharedPreferences;

final class MetricsStore {
    private MetricsStore(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("download_metrics",0);}
    static DownloadMetrics load(Context c,String taskId){
        try{
            SharedPreferences p=prefs(c);DownloadMetrics m=DownloadMetrics.decode(p.getString(taskId,""));
            try{m.restoreEngineTrace(p.getString("engine:"+taskId,""));}catch(RuntimeException ignored){}return m;
        }
        catch(RuntimeException e){return new DownloadMetrics();}
    }
    static void save(Context c,String taskId,DownloadMetrics metrics,long now,boolean durable){
        try{
            synchronized(metrics){SharedPreferences.Editor e=prefs(c).edit().putString(taskId,metrics.encode(now)).putString("engine:"+taskId,metrics.engineTrace().encode());
            if(durable){if(!e.commit())android.util.Log.w("VidLodeMetrics","Checkpoint failed");}
            else e.apply();}
        }catch(RuntimeException e){android.util.Log.w("VidLodeMetrics","Checkpoint failed",e);}
    }
    static void remove(Context c,String taskId){
        try{prefs(c).edit().remove(taskId).remove("engine:"+taskId).apply();}
        catch(RuntimeException e){android.util.Log.w("VidLodeMetrics","Cleanup failed",e);}
    }
}
