package ru.home.video;
import java.util.Arrays;
public final class MediaStatsFixTest {
 static int passed;
 static void check(String n,boolean ok){if(!ok)throw new AssertionError(n);passed++;}
 static void eq(String n,Object a,Object b){check(n,a.equals(b));}
 public static void main(String[] args){
  eq("bytes","0 Б",ByteFormat.size(0));eq("bytes","1023 Б",ByteFormat.size(1023));
  eq("KB","1.00 КБ",ByteFormat.size(1024));eq("MB","1.00 МБ",ByteFormat.size(1048576));
  eq("GB","2.58 ГБ",ByteFormat.size(2640.7*1048576));eq("TB","1.00 ТБ",ByteFormat.size(1L<<40));
  eq("unknown","Нет данных",ByteFormat.size(-1));eq("unknown nan","Нет данных",ByteFormat.size(Double.NaN));
  eq("speed","512.00 КБ/с",ByteFormat.rate(524288));eq("limit","Без ограничений",ByteFormat.limit(0));
  eq("legacy queue label","1080p · MP4 · ~2.00 ГБ",ByteFormat.label("1080p · MP4 · ~2048.0 МБ",2L<<30));
  int[] samples=new int[144];Arrays.fill(samples,0xff000000);check("black",!ThumbnailPolicy.usable(samples));
  Arrays.fill(samples,0xff050505);check("almost black",!ThumbnailPolicy.usable(samples));
  Arrays.fill(samples,0x00ffffff);check("transparent",!ThumbnailPolicy.usable(samples));
  Arrays.fill(samples,0xff777777);check("flat",!ThumbnailPolicy.usable(samples));
  for(int i=0;i<samples.length;i++)samples[i]=i%2==0?0xff141414:0xff666666;
  check("detail",ThumbnailPolicy.usable(samples));check("empty",!ThumbnailPolicy.usable(new int[0]));
  check("sample offsets",Arrays.equals(ThumbnailPolicy.times(100_000),new long[]{10_000_000,25_000_000,50_000_000}));
  check("unknown duration",ThumbnailPolicy.times(0).length==3);
  DownloadTimeline t=new DownloadTimeline();t.initialize(1000,true,false);t.startSession(3000);t.transition("transfer",4000);
  t.parameters(4000,1024,512,"Высокий","Wi-Fi");t.point(4000,500,false);t.point(4500,800,false);t.point(5000,900,false);
  eq("sample interval",2,t.points.size());t.endSession("paused",6000);t.startSession(9000);t.transition("transfer",10000);t.endSession("network",12000);t.startSession(15000);t.transition("transfer",16000);t.transition("merge",19000);t.transition("publish",20000);t.endSession("done",21000);
  eq("queued",2000L,t.duration("queued",22000));eq("transfer",7000L,t.duration("transfer",22000));
  eq("pause",3000L,t.duration("paused",22000));eq("merge",1000L,t.duration("merge",22000));eq("network",3000L,t.duration("network",22000));eq("publish",1000L,t.duration("publish",22000));
  eq("first start",3000L,t.firstStart);eq("finished",21000L,t.finished);eq("pauses",1L,t.pauses);eq("resumes",2L,t.resumes);eq("network count",1L,t.disconnects);
  DownloadTimeline decoded=DownloadTimeline.decode(t.encode(22000));eq("persist states",7000L,decoded.duration("transfer",30000));eq("persist historical limits",1024,decoded.global);eq("persist transport","Wi-Fi",decoded.transport);eq("persist graph",t.points.size(),decoded.points.size());eq("persist events",t.events.size(),decoded.events.size());
  DownloadTimeline missing=new DownloadTimeline();missing.initialize(1000,false,false);check("partial migration",missing.partial&&missing.added==0);missing.startSession(2000);missing.transition("transfer",3000);
  DownloadTimeline restarted=DownloadTimeline.decode(missing.encode(5000));restarted.recover(100000);eq("no inferred lost session",2000L,restarted.duration("transfer",100000));check("recovered marked partial",restarted.partial);
  DownloadTimeline retrying=new DownloadTimeline();retrying.initialize(1000,true,false);retrying.startSession(2000);retrying.transition("retry",3000);
  DownloadTimeline retryRestart=DownloadTimeline.decode(retrying.encode(4000));retryRestart.recover(100000);check("crash during active retry marked partial",retryRestart.partial);eq("active retry gap not guessed",1000L,retryRestart.duration("retry",100000));
  retrying.endSession("retry",4000);DownloadTimeline scheduled=DownloadTimeline.decode(retrying.encode(5000));scheduled.recover(6000);check("scheduled retry wait survives restart",!scheduled.partial);eq("scheduled retry duration",3000L,scheduled.duration("retry",6000));
  scheduled.transition("queued",6000);scheduled.endSession("paused",6200);eq("slot drain with manual hold",1L,scheduled.pauses);eq("finished session closed",false,scheduled.sessionOpen);

  DownloadTimeline longRun=new DownloadTimeline();longRun.initialize(1000,true,false);longRun.startSession(2000);longRun.transition("transfer",3000);for(int i=0;i<100_000;i++)longRun.point(3000L+i*1000L,500,false);
  check("bounded graph",longRun.points.size()<=DownloadTimeline.MAX_POINTS);eq("first point retained",3000L,longRun.points.get(0).time);check("adaptive resolution",longRun.interval>1000);
  for(int i=0;i<500;i++)longRun.event(500000L+i,"event");eq("bounded events",DownloadTimeline.MAX_EVENTS,longRun.events.size());check("event count retained",longRun.eventCount>longRun.events.size());
  DownloadMetrics old=DownloadMetrics.decode("1|1|0|100|0|200|0|300|50|10.0|2|5|10");eq("legacy bytes",100L,old.snapshot(0).loaded);eq("legacy graph",2,old.snapshot(0).samples.length);check("old has no timeline",!old.timeline(1000).present());
  old.initializeTimeline(System.currentTimeMillis(),false,false);old.parameters(System.currentTimeMillis(),0,1,"Обычный","Wi-Fi");DownloadMetrics restored=DownloadMetrics.decode(old.encode(0));eq("additive migration",100L,restored.snapshot(0).loaded);check("timeline persists",restored.timeline(System.currentTimeMillis()).present());eq("new limit",1,restored.timeline(System.currentTimeMillis()).individual);
  check("malformed history safe",!DownloadTimeline.decode("broken").present());
  System.out.println("Media statistics fix tests: "+passed+"/"+passed);
 }
}
