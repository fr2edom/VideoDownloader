package ru.home.video;

/** Bounded scheduler retry policy, separate from yt-dlp's per-request retries. */
final class RecoveryPolicy {
 private RecoveryPolicy(){}
 static final long MAX_DELAY_MS=60_000;
 static int limit(int mediaRetries){return Math.min(3,QueueControls.retries(mediaRetries));}
 static boolean canRetry(int used,int mediaRetries){return used>=0&&used<limit(mediaRetries);}
 static long delayMs(int used){return Math.min(MAX_DELAY_MS,5_000L<<Math.max(0,Math.min(4,used)));}
 static long remaining(long at,long now){
  // A wall-clock correction must not leave the task waiting indefinitely.
  if(at<=now||at-now>MAX_DELAY_MS||at-now<0)return 0;
  return at-now;
 }
 static boolean eligible(boolean held,boolean paused,boolean blocked,boolean network,long at,long now){
  return !held&&!paused&&!blocked&&network&&remaining(at,now)==0;
 }
 static boolean networkPhase(String phase){
  return "formats".equals(phase)||"transfer".equals(phase)||"retry".equals(phase)||"rate_wait".equals(phase);
 }
}
