package ru.home.video;

import java.util.*;
/** Compact timestamped history. No sampling thread; events and samples come from existing callbacks. */
final class DownloadTimeline {
 static final int MAX_POINTS=360, MAX_EVENTS=160;
 static final String[] STATES={"unknown","queued","paused","formats","transfer","merge","processing","publish","network","retry","done","error"};
 static final class Point {final long time,rate;Point(long t,long r){time=t;rate=r;}}
 static final class Event {final long time;final String text;Event(long t,String s){time=t;text=s;}}
 final ArrayList<Point> points=new ArrayList<>();
 final ArrayList<Event> events=new ArrayList<>();
 final long[] durations=new long[STATES.length];
 long added,firstStart,finished,since,interval=1000,pauses,resumes,disconnects,eventCount;
 boolean partial,sessionOpen;
 String state="unknown",transport="",priority="";
 int global=-1,individual=-1;
 boolean present(){return since>0||added>0||firstStart>0;}
 void initialize(long now,boolean newJob,boolean paused){
  if(present())return;partial=!newJob;added=newJob?now:0;since=now;state=paused?"paused":"queued";
  event(now,newJob?"Добавлено в очередь":"Начало расширенного учёта (неполная история)");
 }
 private int index(String s){for(int i=0;i<STATES.length;i++)if(STATES[i].equals(s))return i;return 0;}
 boolean active(){int i=index(state);return sessionOpen||i>=3&&i<=7;}
 void recover(long now){
  if(active()){sessionOpen=false;partial=true;state="unknown";since=now;event(now,"Предыдущая сессия прервана; интервал неизвестен");}
 }
 long duration(String s,long now){int i=index(s);return durations[i]+(state.equals(s)&&since>0?Math.max(0,now-since):0);}
 void transition(String next,long now){
  if(!present())initialize(now,false,false);
  if(state.equals(next))return;
  now=Math.max(now,since);
  if(since>0&&!state.equals("done"))durations[index(state)]+=now-since;
  state=next;since=now;
  
  if(next.equals("paused"))pauses++;
  if(next.equals("network"))disconnects++;
  if(next.equals("done"))finished=now;
  event(now,label(next));
  if(!next.equals("transfer")&&!points.isEmpty())point(now,0,true);
 }
 void startSession(long now){
  sessionOpen=true;
  if(firstStart==0)firstStart=now;else{resumes++;event(now,"Возобновление рабочей сессии");}
  transition("formats",now);
 }
 void endSession(String next,long now){transition(next,now);sessionOpen=false;}
 static String label(String s){switch(s){
 case "queued":return "Ожидание очереди";case "paused":return "Пауза";case "formats":return "Подготовка";case "transfer":return "Скачивание";case "merge":return "Объединение";case "processing":return "Проверка / обработка";case "publish":return "Сохранение";case "network":return "Ожидание сети";case "retry":return "Повторная попытка";case "done":return "Завершено";case "error":return "Ошибка";default:return "Нет данных";}}
 void parameters(long now,int g,int i,String p,String n){
  if(g!=global){global=g;event(now,"Общий лимит: "+ByteFormat.limit(g));}
  if(i!=individual){individual=i;event(now,"Индивидуальный лимит: "+ByteFormat.limit(i));}
  if(p!=null&&!p.equals(priority)){priority=p;event(now,"Приоритет: "+p);}
  if(n!=null&&!n.equals(transport)){transport=n;event(now,"Соединение: "+n);}
 }
 void event(long now,String text){eventCount++;if(events.size()==MAX_EVENTS)events.remove(0);events.add(new Event(now,text.replace(';',' ').replace('~',' ').replace('|',' ').replace('\n',' ')));}
 void point(long now,double rate,boolean force){
  if(!present())return;
  long r=Double.isFinite(rate)?Math.max(0,(long)rate):0;
  if(!points.isEmpty()){
   Point last=points.get(points.size()-1);now=Math.max(now,last.time);
   if(!force&&now-last.time<interval&&!(last.rate==0&&r>0))return;
   if(now==last.time&&!(force&&last.rate>0&&r==0)){points.set(points.size()-1,new Point(now,r));return;}
  }
  if(points.size()>=MAX_POINTS){
   ArrayList<Point> reduced=new ArrayList<>();for(int i=0;i<points.size();i+=2)reduced.add(points.get(i));
   Point last=points.get(points.size()-1);if(reduced.get(reduced.size()-1)!=last)reduced.add(last);
   points.clear();points.addAll(reduced);interval=Math.min(86_400_000,interval*2);
  }
  points.add(new Point(now,r));
 }
 String encode(long now){
  StringBuilder b=new StringBuilder("2;").append(added).append(';').append(firstStart).append(';').append(finished).append(';').append(Math.max(since,now)).append(';').append(interval).append(';').append(pauses).append(';').append(resumes).append(';').append(disconnects).append(';').append(eventCount).append(';').append(partial?1:0).append(';').append(state).append(';').append(global).append(';').append(individual).append(';').append(priority).append(';').append(transport);
  for(String s:STATES)b.append(';').append(s.equals("done")?0:duration(s,now));
  b.append(';').append(sessionOpen?1:0);
  b.append('~');for(Point p:points)b.append(p.time).append(',').append(p.rate).append(';');
  b.append('~');for(Event e:events)b.append(e.time).append(',').append(e.text).append(';');
  return b.toString();
 }
 static DownloadTimeline decode(String raw){
  try{
   String[] blocks=raw.split("~",-1),p=blocks[0].split(";",-1);if(blocks.length!=3)return new DownloadTimeline();boolean v2=p[0].equals("2");if(p.length!=16+STATES.length+(v2?1:0)||!(v2||p[0].equals("1")))return new DownloadTimeline();
   DownloadTimeline t=new DownloadTimeline();t.added=Long.parseLong(p[1]);t.firstStart=Long.parseLong(p[2]);t.finished=Long.parseLong(p[3]);t.since=Long.parseLong(p[4]);t.interval=Math.max(1000,Long.parseLong(p[5]));t.pauses=Long.parseLong(p[6]);t.resumes=Long.parseLong(p[7]);t.disconnects=Long.parseLong(p[8]);t.eventCount=Long.parseLong(p[9]);t.partial=p[10].equals("1");t.state=p[11];t.global=Integer.parseInt(p[12]);t.individual=Integer.parseInt(p[13]);t.priority=p[14];t.transport=p[15];
   for(int i=0;i<STATES.length;i++)t.durations[i]=Math.max(0,Long.parseLong(p[16+i]));
   t.sessionOpen=v2?p[16+STATES.length].equals("1"):t.active();
   for(String x:blocks[1].split(";"))if(!x.isEmpty()&&t.points.size()<MAX_POINTS){String[] a=x.split(",",2);t.points.add(new Point(Long.parseLong(a[0]),Long.parseLong(a[1])));}
   for(String x:blocks[2].split(";"))if(!x.isEmpty()&&t.events.size()<MAX_EVENTS){String[] a=x.split(",",2);t.events.add(new Event(Long.parseLong(a[0]),a[1]));}
   return t;
  }catch(RuntimeException e){return new DownloadTimeline();}
 }
}
