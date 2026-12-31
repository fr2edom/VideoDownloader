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
  System.out.println("QueueWidgetPolicy: "+n+" checks passed");
 }
}
