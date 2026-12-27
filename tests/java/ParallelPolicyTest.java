package ru.home.video;
import java.util.Arrays;
public final class ParallelPolicyTest {
 private static int passed;
 private static void eq(String name,long expected,long actual){if(expected!=actual)throw new AssertionError(name+": "+actual+" != "+expected);passed++;}
 private static void yes(String name,boolean v){eq(name,1,v?1:0);}
 public static void main(String[] args){
  eq("default lower bound",1,ParallelPolicy.slots(0));
  eq("upper bound",5,ParallelPolicy.slots(9));
  eq("three slots",3,ParallelPolicy.slots(3));
  eq("high eligible",2,ParallelPolicy.next(new int[]{1,2,2},new boolean[]{false,true,false},new boolean[]{false,false,false}));
  eq("held excluded",0,ParallelPolicy.next(new int[]{1,2},new boolean[]{false,false},new boolean[]{false,true}));
  eq("all reserved or held",-1,ParallelPolicy.next(new int[]{1,2},new boolean[]{true,false},new boolean[]{false,true}));
  eq("ties stable",0,ParallelPolicy.next(new int[]{2,2},new boolean[]{false,false},new boolean[]{false,false}));
  eq("unlimited local",100*1024L,ParallelPolicy.share(0,100,3));
  eq("unlimited both",0,ParallelPolicy.share(0,0,3));
  eq("three workers divide total",1024*1024L/3,ParallelPolicy.share(1024,0,3));
  eq("local cap",100*1024L,ParallelPolicy.share(1024,100,3));
  eq("one KiB shared without becoming unlimited",1024/5,ParallelPolicy.share(1,0,5));
  eq("single worker full global",512*1024L,ParallelPolicy.share(512,0,1));
  yes("memory allows start",ParallelPolicy.canStart(3,1,false));
  yes("slot full",!ParallelPolicy.canStart(3,3,false));
  yes("memory pressure",!ParallelPolicy.canStart(3,1,true));
  yes("limit reduced waits for running tasks",!ParallelPolicy.canStart(1,2,false));
  eq("known remaining",900,ParallelPolicy.remaining(1000,100));
  eq("checkpoint exceeds estimate",0,ParallelPolicy.remaining(100,200));
  eq("unknown size not invented",0,ParallelPolicy.remaining(0,200));
  yes("reserve adequate",ParallelPolicy.enoughSpace(1000,100,300,600));
  yes("combined reservations block",!ParallelPolicy.enoughSpace(1000,100,400,600));
  System.out.println("Parallel policy: "+passed+"/22");
 }
}
