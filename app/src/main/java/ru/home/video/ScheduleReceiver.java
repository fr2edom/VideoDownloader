package ru.home.video;

import android.content.*;

/** Non-exported receiver. Only an armed user-requested alarm may start downloads. */
public final class ScheduleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        String action=intent.getAction();
        if(ScheduleController.PAUSE.equals(action)){
            if(ScheduleController.deferred(c))DownloadService.requestPause(c);
            return;
        }
        if(ScheduleController.WAKE.equals(action)){
            // Capture intent before cancel: cancellation also invalidates stale
            // pending intents. The scheduler always rechecks current settings.
            boolean deferred=ScheduleController.deferred(c);
            ScheduleController.cancel(c);
            if(DownloadService.instance!=null&&!DownloadService.instance.isStopping()){
                DownloadService.settingsChanged(c);
            }else if(deferred&&ScheduleController.runnable(c)){
                DownloadService.requestStart(c);
            }
            QueueWidget.request(c);
        }else if(Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                ||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(action)){
            if(DownloadService.instance!=null&&!DownloadService.instance.isStopping()){
                DownloadService.settingsChanged(c);
            }else if(ScheduleController.deferred(c)&&ScheduleController.runnable(c)){
                SchedulePolicy.Window w=ScheduleController.window(c);
                // Clock change broadcasts are not necessarily FGS exemptions.
                // Re-arm the user-requested exact alarm instead of starting one here.
                if(w.allowed)ScheduleController.arm(c,System.currentTimeMillis()+1000,true);
                else ScheduleController.deferIfClosed(c,w);
            }
            QueueWidget.request(c);
        }
    }
}
