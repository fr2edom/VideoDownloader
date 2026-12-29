package ru.home.video;

import java.util.Arrays;

public final class ParallelReductionTest {
 private static int passed;
 private static void yes(String name,boolean value){if(!value)throw new AssertionError(name);passed++;}
 private static void eq(String name,int expected,int actual){yes(name+" expected="+expected+" actual="+actual,expected==actual);}
 private static boolean[] flags(int n,int... set){boolean[] out=new boolean[n];for(int i:set)out[i]=true;return out;}
 private static boolean[] drain(int limit,int[] priorities,boolean[] stopping,boolean[] publishing){
  boolean[] result=stopping.clone();
  for(int n=0;n<priorities.length;n++){
   int victim=ParallelPolicy.reductionVictim(limit,priorities,result,publishing);
   if(victim<0)return result;
   result[victim]=true;
  }
  return result;
 }
 public static void main(String[] args){
  int[] all={1,1,1,1,1};boolean[] empty=flags(5);
  eq("no reduction at five",-1,ParallelPolicy.reductionVictim(5,all,empty,empty));
  eq("last equal-priority job first",4,ParallelPolicy.reductionVictim(3,all,empty,empty));
  yes("five to three keeps first three",Arrays.equals(flags(5,3,4),drain(3,all,empty,empty)));
  yes("five to one keeps first",Arrays.equals(flags(5,1,2,3,4),drain(1,all,empty,empty)));
  yes("three to one while two drain",Arrays.equals(flags(5,1,2,3,4),drain(1,all,flags(5,3,4),empty)));
  yes("increase never uncancels pending exits",Arrays.equals(flags(5,3,4),drain(5,all,flags(5,3,4),empty)));
  int[] mixed={0,2,1,2,0};
  eq("lowest priority and latest tie first",4,ParallelPolicy.reductionVictim(3,mixed,empty,empty));
  yes("high priority workers retained",Arrays.equals(flags(5,0,2,4),drain(2,mixed,empty,empty)));
  yes("high-priority tie retains earliest",Arrays.equals(flags(5,0,2,3,4),drain(1,mixed,empty,empty)));
  yes("already-cancelling high task not selected",Arrays.equals(flags(5,0,1,4),drain(2,mixed,flags(5,1),empty)));
  eq("cancelled workers not counted as executing",-1,ParallelPolicy.reductionVictim(3,all,flags(5,1,3),empty));
  yes("publishing job protected even at low priority",Arrays.equals(flags(5,0,1,2,3),drain(1,mixed,empty,flags(5,4))));
  yes("publishing job plus highest queue priority",Arrays.equals(flags(5,0,2,3),drain(2,mixed,empty,flags(5,4))));
  yes("multiple protected finalizations converge only after exit",Arrays.equals(flags(5,1,2,3),drain(1,mixed,empty,flags(5,0,4))));
  eq("publication race recomputes next victim",3,ParallelPolicy.reductionVictim(3,all,empty,flags(5,4)));
  eq("all publishing no victim",-1,ParallelPolicy.reductionVictim(1,all,empty,flags(5,0,1,2,3,4)));
  eq("empty registry",-1,ParallelPolicy.reductionVictim(1,new int[0],new boolean[0],new boolean[0]));
  eq("clamp zero slots",4,ParallelPolicy.reductionVictim(0,all,empty,empty));
  eq("clamp large slots",-1,ParallelPolicy.reductionVictim(9,all,empty,empty));
  eq("unknown priority normalized",0,ParallelPolicy.reductionVictim(1,new int[]{99,2},flags(2),flags(2)));
  boolean bad=false;try{ParallelPolicy.reductionVictim(2,all,flags(4),empty);}catch(IllegalArgumentException ex){bad=true;}
  yes("mismatched policy inputs rejected",bad);
  // Registry reservations remain until cooperative exits; no duplicate jobs
  // or partial-directory access during rapid 5 -> 3 -> 1 -> 5 changes.
  ParallelRegistry<Object> registry=new ParallelRegistry<>();
  Object[] workers=new Object[5];
  for(int i=0;i<5;i++){workers[i]=new Object();yes("reserve worker "+i,registry.reserve("job"+i,"path"+i,workers[i]));}
  boolean[] stopping=drain(3,all,empty,empty);
  yes("two pending exits retain reservations",registry.size()==5&&stopping[3]&&stopping[4]);
  yes("lowered cap cannot start another worker",!ParallelPolicy.canStart(3,registry.size(),false));
  yes("raise before exits cannot duplicate old jobs",!registry.reserve("job4","newPath",new Object()));
  yes("raise before exits cannot duplicate a partial directory",!registry.reserve("newJob","path4",new Object()));
  yes("stale worker cannot release reservation",!registry.release("job4",new Object()));
  yes("release after old worker exits",registry.release("job4",workers[4]));
  yes("raised cap admits eligible waiting job",ParallelPolicy.canStart(5,registry.size(),false));
  yes("resume using same task and partial path",registry.reserve("job4","path4",new Object()));
  yes("remaining old worker still owns its path",!registry.reserve("another","path3",new Object()));
  System.out.println("Parallel reduction: "+passed+" checks passed");
 }
}
