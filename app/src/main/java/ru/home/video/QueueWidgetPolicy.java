package ru.home.video;

/** The widget reads the real queue; no shadow state or toggle commands. */
final class QueueWidgetPolicy {
    static final long SAMPLE_MS=5000, PROGRESS_SAMPLE_MS=10000;
    enum Action { PAUSE, RESUME, OPEN }
    int active, waiting, held, unknown;
    private double loaded, total;

    void add(boolean running, boolean individuallyHeld, long bytes, long size, long estimate) {
        if(running) active++;
        else if(individuallyHeld) held++;
        else waiting++;
        long received=Math.max(0,bytes);
        long expected=size>0?size:estimate;
        loaded+=received;
        if(expected<=0) unknown++;
        else total+=Math.max(received,expected);
    }
    double received(){return loaded;}
    double expected(){return count()==0||unknown>0||total<=0?-1:total;}
    long eta(double rate, boolean transferring){
        if(!transferring||active==0||held>0||expected()<0||!Double.isFinite(rate)||rate<=0||total<=loaded)return -1;
        double seconds=Math.ceil((total-loaded)/rate);
        return seconds>Long.MAX_VALUE?-1:Math.max(1,(long)seconds);
    }
    enum Tone { ACTIVE, PAUSED, COMPLETE, ERROR, WAITING, EMPTY }
    Tone tone(boolean paused, boolean blocked, boolean failed, boolean transferring, boolean complete){
        if(blocked)return Tone.ERROR;
        if(count()==0)return complete?Tone.COMPLETE:Tone.EMPTY;
        if(paused)return Tone.PAUSED;
        if(transferring&&active>0)return Tone.ACTIVE;
        if(failed)return Tone.ERROR;
        if(held>0&&waiting==0&&active==0)return Tone.PAUSED;
        return Tone.WAITING;
    }
    int count(){return active+waiting+held;}
    int percent(){return count()==0||unknown>0||total<=0?-1:(int)Math.min(100,loaded*100.0/total);}
    Action action(boolean paused, boolean engaged, boolean blocked) {
        if(!paused&&engaged&&(active>0||waiting>0))return Action.PAUSE;
        // Never start replacements while the global pause is still draining.
        // Individually held/failed tasks require an explicit action in the app.
        if(active==0&&!engaged&&!blocked&&waiting>0)return Action.RESUME;
        return Action.OPEN;
    }
    String status(boolean paused,boolean engaged,boolean blocked,boolean saving,boolean searching,String recovery,int draining) {
        if(paused&&active>0)return saving?"Сохранение на паузе":"Приостановка…";
        if(blocked)return "Папка недоступна";
        if(count()==0)return "Очередь пуста";
        if(paused)return "Очередь на паузе";
        if(searching&&engaged)return "Ожидание поиска";
        if(recovery!=null&&!recovery.isEmpty())return recovery;
        if(draining>0)return "Освобождаются слоты";
        if(active>0)return "Загрузка";
        if(engaged)return "Подготовка";
        if(waiting==0)return "Задания на паузе";
        return "Готово к запуску";
    }
    static boolean sampleDue(long last,long now,boolean interactive,int widgetCount){
        return sampleDue(last,now,interactive,widgetCount,true);
    }
    static boolean sampleDue(long last,long now,boolean interactive,int widgetCount,boolean hasSpeed){
        return interactive&&widgetCount>0&&(last<0||now-last>=(hasSpeed?SAMPLE_MS:PROGRESS_SAMPLE_MS));
    }
}


