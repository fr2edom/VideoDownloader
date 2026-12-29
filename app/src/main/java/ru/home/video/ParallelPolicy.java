package ru.home.video;

/** Scheduling and conservative allocation policy, independent of Android. */
final class ParallelPolicy {
 private ParallelPolicy(){}
 static int slots(int n){return Math.max(1,Math.min(5,n));}
 static int next(int[] priority,boolean[] reserved,boolean[] held){
  if(priority.length!=reserved.length||priority.length!=held.length)throw new IllegalArgumentException("length");
  boolean[] excluded=new boolean[held.length];
  for(int i=0;i<held.length;i++)excluded[i]=held[i]||reserved[i];
  return QueuePriority.next(priority,excluded);
 }
 // Inputs in persisted queue order. Cancel the lowest-priority, latest
 // eligible worker first. Draining workers own reservations but no longer
 // count towards the target set; publication is never preempted.
 static int reductionVictim(int limit,int[] priorities,boolean[] stopping,boolean[] publishing){
  if(priorities.length!=stopping.length||priorities.length!=publishing.length)throw new IllegalArgumentException("length");
  int active=0,victim=-1,worst=QueuePriority.HIGH+1;
  for(int i=0;i<priorities.length;i++){
   if(stopping[i])continue;
   active++;
   if(publishing[i])continue;
   int p=QueuePriority.normalize(priorities[i]);
   if(p<=worst){worst=p;victim=i;}
  }
  return active>slots(limit)?victim:-1;
 }
 static long share(int global,int local,int workers){
  long g=(long)QueueControls.rate(global)*1024, l=(long)QueueControls.rate(local)*1024;
  if(g==0)return l;
  long budget=Math.max(1,g/Math.max(1,workers));
  return l==0?budget:Math.min(budget,l);
 }
 static boolean canStart(int limit,int running,boolean lowMemory){return !lowMemory&&running<slots(limit);}
 static long remaining(long estimate,long loaded){return estimate>loaded&&estimate>0?estimate-Math.max(0,loaded):0;}
 static boolean enoughSpace(long available,long reserve,long reserved,long incoming){
  return available>=reserve&&reserved>=0&&incoming>=0&&reserved<=available-reserve&&incoming<=available-reserve-reserved;
 }
}
