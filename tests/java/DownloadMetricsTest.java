package ru.home.video;

public final class DownloadMetricsTest {
    private static int passed;
    private static void eq(String name,long expected,long actual) {
        if(expected!=actual) throw new AssertionError(name+": "+expected+" != "+actual);
        passed++;
    }
    public static void main(String[] args) {
        DownloadMetrics m=new DownloadMetrics();
        m.start(1000);
        eq("unknown size initially",0,m.snapshot(1000).total);
        m.configure(true,1000,500);
        m.sample(0,200,1000,100,8,2000);
        m.sample(0,600,1000,400,1,3000);
        eq("video bytes",600,m.snapshot(3000).loaded);
        eq("paired total",1500,m.snapshot(3000).total);
        eq("peak",400,(long)m.snapshot(3000).peak);
        eq("first callback excluded from rate",400,m.snapshot(3000).observed);
        m.finished(0,1000,4000);
        m.sample(1,100,500,100,4,5000);
        eq("audio preserves video bytes",1100,m.snapshot(5000).loaded);
        eq("paired remaining",400,m.snapshot(5000).remaining());
        m.retry();
        m.stop(6000);
        eq("active duration",5000,m.snapshot(9000).elapsed);
        eq("paused current speed",0,(long)m.snapshot(9000).speed);
        DownloadMetrics restored=DownloadMetrics.decode(m.encode(9000));
        eq("saved bytes",1100,restored.snapshot(9000).loaded);
        eq("saved retry count",1,restored.snapshot(9000).retries);
        eq("saved peak",400,(long)restored.snapshot(9000).peak);
        eq("saved graph",m.snapshot(9000).samples.length,restored.snapshot(9000).samples.length);
        restored.start(10000);
        restored.sample(1,100,500,100,4,11000);
        eq("resume does not double count",800,restored.snapshot(11000).observed);
        restored.sample(1,200,500,100,3,12000);
        eq("resume new bytes",900,restored.snapshot(12000).observed);
        restored.stop(13000);
        eq("paused time excluded",8000,restored.snapshot(20000).elapsed);
        eq("effective average",(long)(900*1000.0/8000),(long)restored.snapshot(20000).average());
        DownloadMetrics unknown=new DownloadMetrics();
        unknown.start(0);unknown.configure(true,1000,0);
        unknown.sample(0,100,1000,10,5,1000);
        eq("unknown audio total",0,unknown.snapshot(1000).total);
        eq("unknown remaining",-1,unknown.snapshot(1000).remaining());
        unknown.configure(false,1000,0);
        eq("single stream total",1000,unknown.snapshot(1000).total);
        for(int i=1;i<=100;i++)unknown.sample(0,i,1000,i,1,i*1000L+2000);
        eq("bounded graph",60,unknown.snapshot(105000).samples.length);
        eq("invalid stored data safe",0,DownloadMetrics.decode("bad").snapshot(0).loaded);
        System.out.println("Download metrics tests: "+passed+"/22");
    }
}
