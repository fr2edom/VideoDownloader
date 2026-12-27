package ru.home.video;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
public final class ParallelRegistryTest {
 private static int passed;
 private static void ok(String name,boolean v){if(!v)throw new AssertionError(name);passed++;}
 public static void main(String[] args) throws Exception {
  ParallelRegistry<String> registry=new ParallelRegistry<>();
  String a=new String("a"),b=new String("b");
  ok("reserve",registry.reserve("1","path1",a));
  ok("duplicate id rejected",!registry.reserve("1","path2",b));
  ok("duplicate path rejected",!registry.reserve("2","path1",b));
  ok("second path independent",registry.reserve("2","path2",b));
  ok("lookup correct",registry.get("2")==b);
  ok("two registered",registry.size()==2);
  ok("stale worker cannot release",!registry.release("1",new String("a")));
  ok("release out of order",registry.release("2",b));
  ok("other worker retained",registry.get("1")==a&&registry.size()==1);
  ok("released path reusable",registry.reserve("3","path2",b));
  ok("snapshot detached",registry.snapshot().size()==2&&registry.release("3",b)&&registry.size()==1);
  ok("release last",registry.release("1",a)&&registry.size()==0);
  CountDownLatch start=new CountDownLatch(1);
  AtomicInteger winners=new AtomicInteger();
  Thread[] threads=new Thread[5];
  for(int i=0;i<threads.length;i++){final int id=i;threads[i]=new Thread(()->{
   try{start.await();if(registry.reserve("id"+id,"same","worker"+id))winners.incrementAndGet();}
   catch(InterruptedException e){Thread.currentThread().interrupt();}
  });threads[i].start();}
  start.countDown();for(Thread t:threads)t.join();
  ok("concurrent path reservation exclusive",winners.get()==1&&registry.size()==1);
  System.out.println("Parallel registry: "+passed+"/13");
 }
}
