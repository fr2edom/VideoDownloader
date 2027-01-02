package ru.home.video;

import java.util.ArrayDeque;

/** Per-task measurements; no Android dependencies. All time arguments are monotonic milliseconds. */
final class DownloadMetrics {
    private final long[] loaded = new long[2], total = new long[2], previous = {-1,-1};
    private DownloadTimeline timeline=new DownloadTimeline();
    private EngineTrace engine=new EngineTrace();
    synchronized void restoreEngineTrace(String raw){engine=EngineTrace.decode(raw);}
    synchronized EngineTrace engineTrace(){return engine;}
    synchronized void markPriorEngineSessions(){if(!engine.selected&&(timeline.firstStart>0||elapsed>0))engine=engine.legacy();}
    synchronized void engineSelected(String id,String version,long wall){
        EngineTrace prior=engine;
        engine=engine.observe(id,version);
        if(engine.selected&&(!prior.selected||!prior.lastId.equals(engine.lastId)||!prior.last.equals(engine.last)))
            timeline.event(wall,"Движок: "+engine.lastId+" "+(engine.last.isEmpty()?"версия неизвестна":engine.last));
    }
    synchronized void initializeTimeline(long now,boolean fresh,boolean paused){timeline.initialize(now,fresh,paused);}
    synchronized void recoverTimeline(long now){timeline.recover(now);}
    synchronized void startTimeline(long now){timeline.startSession(now);}
    synchronized void endTimeline(String next,long now){timeline.endSession(next,now);}
    synchronized void state(String state,long now){timeline.transition(state,now);}
    synchronized void parameters(long now,int global,int individual,String priority,String transport){timeline.parameters(now,global,individual,priority,transport);}
    synchronized void event(long now,String text){timeline.event(now,text);}
    synchronized DownloadTimeline timeline(long now){return timeline.present()?DownloadTimeline.decode(timeline.encode(now)):new DownloadTimeline();}
    private final ArrayDeque<Long> graph = new ArrayDeque<>();
    private boolean split, configured, running;
    private long started, elapsed, observed, retries, lastSample = -1;
    private double speed, peak;
    private int eta = -1;

    synchronized void start(long now) {
        if(running) return;
        running=true; started=now; previous[0]=previous[1]=-1;
        speed=0; eta=-1; lastSample=-1;
    }
    synchronized void configure(boolean paired,long video,long audio) {
        configured=true; split=paired;
        if(video>0) total[0]=Math.max(loaded[0],video);
        if(paired) { if(audio>0) total[1]=Math.max(loaded[1],audio); }
        else { loaded[1]=total[1]=0; previous[1]=-1; }
    }
    synchronized void beginStream(int index) {
        if(index<0||index>1)return;
        previous[index]=-1; speed=0; eta=-1;
    }
    synchronized void directStart(long offset,long size) {
        if(!running||offset<0||size<=0||offset>size)return;
        // Reconcile a verified staged prefix with the last persisted checkpoint.
        observed=Math.max(offset,observed+Math.max(0,offset-loaded[0]));
        configured=true;split=false;loaded[0]=previous[0]=offset;total[0]=size;
        loaded[1]=total[1]=0;previous[1]=-1;speed=0;eta=-1;
    }
    synchronized void directBytes(long bytes) {
        if(running&&previous[0]>=0&&bytes>=previous[0]&&bytes<=total[0])updateBytes(0,bytes);
    }
    private void updateBytes(int index,long bytes) {
        bytes=Math.max(0,bytes);
        if(previous[index]>=0 && bytes>previous[index]) observed+=bytes-previous[index];
        previous[index]=bytes; loaded[index]=bytes;
        if(total[index]>0)total[index]=Math.max(total[index],bytes);
    }
    synchronized void sample(int index,long bytes,long size,double rate,int seconds,long now) {
        if(!running||index<0||index>1)return;
        updateBytes(index,bytes);
        if(size>0)total[index]=Math.max(loaded[index],size);
        speed=Double.isFinite(rate)?Math.max(0,rate):0;
        timeline.point(System.currentTimeMillis(),speed,false);
        peak=Math.max(peak,speed); eta=seconds>=0?seconds:-1;
        if(lastSample<0||now-lastSample>=1000){
            if(graph.size()==60)graph.removeFirst();
            graph.addLast((long)speed); lastSample=now;
        }
    }
    synchronized void finished(int index,long bytes,long now) {
        if(!running||index<0||index>1)return;
        if(bytes>0){updateBytes(index,bytes);total[index]=bytes;}
        speed=0;eta=-1;
    }
    synchronized void retry(){retries++;speed=0;eta=-1;}
    synchronized void stop(long now){
        if(running){elapsed+=Math.max(0,now-started);running=false;}
        speed=0;eta=-1;
    }
    synchronized Snapshot snapshot(long now){
        long size=configured&&total[0]>0&&(!split||total[1]>0)?total[0]+(split?total[1]:0):0;
        long bytes=loaded[0]+(split?loaded[1]:0);
        long[] samples=new long[graph.size()];int i=0;for(long x:graph)samples[i++]=x;
        double current=running&&lastSample>=0&&now-lastSample<=5000?speed:0;
        return new Snapshot(bytes,size,observed,elapsed+(running?Math.max(0,now-started):0),current,peak,retries,current>0?eta:-1,samples);
    }
    synchronized String encode(long now){
        Snapshot s=snapshot(now);
        StringBuilder b=new StringBuilder("1").append('|').append(configured?1:0).append('|').append(split?1:0)
            .append('|').append(loaded[0]).append('|').append(loaded[1]).append('|').append(total[0]).append('|').append(total[1])
            .append('|').append(s.elapsed).append('|').append(observed).append('|').append(peak).append('|').append(retries);
        for(long point:graph)b.append('|').append(point);
        if(timeline.present())b.append("|T:").append(timeline.encode(System.currentTimeMillis()));
        return b.toString();
    }
    static DownloadMetrics decode(String raw){
        DownloadMetrics m=new DownloadMetrics();
        if(raw==null||raw.isEmpty())return m;
        try{
            String[] p=raw.split("\\|",-1);
            if(p.length<11||p.length>72||!"1".equals(p[0]))return new DownloadMetrics();
            m.configured="1".equals(p[1]);m.split="1".equals(p[2]);
            m.loaded[0]=Math.max(0,Long.parseLong(p[3]));m.loaded[1]=Math.max(0,Long.parseLong(p[4]));
            m.total[0]=Math.max(0,Long.parseLong(p[5]));m.total[1]=Math.max(0,Long.parseLong(p[6]));
            m.elapsed=Math.max(0,Long.parseLong(p[7]));m.observed=Math.max(0,Long.parseLong(p[8]));
            m.peak=Double.parseDouble(p[9]);if(!Double.isFinite(m.peak)||m.peak<0)m.peak=0;
            m.retries=Math.max(0,Long.parseLong(p[10]));
            for(int i=11;i<p.length;i++){if(p[i].startsWith("T:")&&i==p.length-1)m.timeline=DownloadTimeline.decode(p[i].substring(2));else if(m.graph.size()<60)m.graph.addLast(Math.max(0,Long.parseLong(p[i])));}
            return m;
        }catch(RuntimeException e){return new DownloadMetrics();}
    }
    static final class Snapshot {
        final long loaded,total,observed,elapsed,retries; final double speed,peak;final int eta;final long[] samples;
        Snapshot(long loaded,long total,long observed,long elapsed,double speed,double peak,long retries,int eta,long[] samples){
            this.loaded=loaded;this.total=total;this.observed=observed;this.elapsed=elapsed;this.speed=speed;this.peak=peak;this.retries=retries;this.eta=eta;this.samples=samples;
        }
        long remaining(){return total>0?Math.max(0,total-loaded):-1;}
        double average(){return elapsed>0?observed*1000.0/elapsed:0;}
        int percent(){return total>0?(int)Math.min(100,loaded*100.0/total):-1;}
    }
}
