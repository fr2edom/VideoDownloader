package ru.home.video;
import static ru.home.video.QueueWidgetPolicy.Action.*;
public class QueueWidgetPolicyTest {
 static int n;
 static void check(boolean b){n++;if(!b)throw new AssertionError("widget check "+n);}
 public static void main(String[] args){
  QueueWidgetPolicy q=new QueueWidgetPolicy();
  check(q.count()==0);check(q.percent()==-1);check(q.action(false,false,false)==OPEN);
  check(q.status(false,false,false,false,false,"",0).equals("Очередь пуста"));
  q.add(false,false,0,100,0);
  check(q.count()==1);check(q.percent()==0);check(q.action(false,false,false)==RESUME);
  check(q.action(true,false,false)==RESUME);check(q.action(true,false,true)==OPEN);
  check(q.action(false,true,false)==PAUSE);check(q.action(true,true,false)==OPEN);
  q.add(true,false,50,100,0);q.add(false,true,25,0,100);
  check(q.active==1);check(q.waiting==1);check(q.held==1);check(q.count()==3);check(q.percent()==25);
  check(q.action(false,true,false)==PAUSE);check(q.action(true,true,false)==OPEN);
  check(q.action(true,false,false)==OPEN);
  check(q.status(true,true,false,false,false,"",0).equals("Приостановка…"));
  check(q.status(true,true,false,true,false,"",0).equals("Сохранение на паузе"));
  check(q.status(false,true,false,false,true,"",0).equals("Ожидание поиска"));
  check(q.status(false,true,false,false,false,"Ожидание сети",0).equals("Ожидание сети"));
  check(q.status(false,true,false,false,false,"",1).equals("Освобождаются слоты"));
  check(q.status(false,true,true,false,false,"",0).equals("Папка недоступна"));
  q.add(false,false,10,0,0);check(q.unknown==1);check(q.percent()==-1);
  QueueWidgetPolicy held=new QueueWidgetPolicy();held.add(false,true,90,100,0);
  check(held.action(true,false,false)==OPEN);check(held.action(false,false,false)==OPEN);
  check(held.status(false,false,false,false,false,"",0).equals("Задания на паузе"));
  QueueWidgetPolicy large=new QueueWidgetPolicy();large.add(true,false,Long.MAX_VALUE,Long.MAX_VALUE,0);large.add(false,false,0,Long.MAX_VALUE,0);
  check(large.percent()==50);
  QueueWidgetPolicy over=new QueueWidgetPolicy();over.add(true,false,120,100,0);check(over.percent()==100);
  QueueWidgetPolicy neg=new QueueWidgetPolicy();neg.add(false,false,-5,-1,100);check(neg.percent()==0);
  check(QueueWidgetPolicy.sampleDue(-1,0,true,1));
  check(!QueueWidgetPolicy.sampleDue(-1,0,false,1));
  check(!QueueWidgetPolicy.sampleDue(-1,0,true,0));
  check(!QueueWidgetPolicy.sampleDue(100,5099,true,2));
  check(QueueWidgetPolicy.sampleDue(100,5100,true,2));
  check(!QueueWidgetPolicy.sampleDue(100,100000,false,2));
  check(!QueueWidgetPolicy.sampleDue(100,100000,true,0));
  QueueWidgetPolicy eta=new QueueWidgetPolicy();
  check(eta.expected()==-1);check(eta.eta(10,true)==-1);
  eta.add(true,false,30,100,0);
  check(eta.received()==30);check(eta.expected()==100);
  check(eta.eta(10,true)==7);check(eta.eta(9,true)==8);
  check(eta.eta(0,true)==-1);check(eta.eta(Double.NaN,true)==-1);
  check(eta.eta(Double.POSITIVE_INFINITY,true)==-1);check(eta.eta(10,false)==-1);
  check(eta.tone(false,false,false,true,false)==QueueWidgetPolicy.Tone.ACTIVE);
  check(eta.tone(true,false,false,true,false)==QueueWidgetPolicy.Tone.PAUSED);
  check(eta.tone(false,true,false,true,false)==QueueWidgetPolicy.Tone.ERROR);
  check(eta.tone(false,false,false,false,false)==QueueWidgetPolicy.Tone.WAITING);
  eta.add(false,false,20,0,100);
  check(eta.received()==50);check(eta.expected()==200);check(eta.eta(10,true)==15);
  eta.add(false,true,10,100,0);check(eta.eta(10,true)==-1);
  check(held.tone(false,false,true,false,false)==QueueWidgetPolicy.Tone.ERROR);
  check(held.tone(false,false,false,false,false)==QueueWidgetPolicy.Tone.PAUSED);
  QueueWidgetPolicy empty=new QueueWidgetPolicy();
  check(empty.tone(false,false,false,false,true)==QueueWidgetPolicy.Tone.COMPLETE);
  check(empty.tone(false,false,false,false,false)==QueueWidgetPolicy.Tone.EMPTY);
  check(q.expected()==-1);check(q.eta(10,true)==-1);
  check(over.eta(10,true)==-1);
  check(large.expected()>Long.MAX_VALUE);
  System.out.println("QueueWidgetPolicy: "+n+" checks passed");
 }
}

