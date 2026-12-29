package ru.home.video;
public class RecoveryPolicyTest {
 private static int count=0;
 private static void check(boolean value){count++;if(!value)throw new AssertionError("case "+count);}
 public static void main(String[] args){
  check(RecoveryPolicy.limit(0)==0);
  check(RecoveryPolicy.limit(1)==1);
  check(RecoveryPolicy.limit(2)==2);
  check(RecoveryPolicy.limit(10)==3);
  check(RecoveryPolicy.limit(20)==3);
  check(!RecoveryPolicy.canRetry(0,0));
  check(RecoveryPolicy.canRetry(0,1));
  check(!RecoveryPolicy.canRetry(1,1));
  check(RecoveryPolicy.canRetry(2,10));
  check(!RecoveryPolicy.canRetry(3,10));
  check(!RecoveryPolicy.canRetry(-1,10));
  check(RecoveryPolicy.delayMs(0)==5000);
  check(RecoveryPolicy.delayMs(1)==10000);
  check(RecoveryPolicy.delayMs(2)==20000);
  check(RecoveryPolicy.delayMs(1000)==60000);
  check(RecoveryPolicy.remaining(5000,1000)==4000);
  check(RecoveryPolicy.remaining(5000,5000)==0);
  check(RecoveryPolicy.remaining(5000,6000)==0);
  check(RecoveryPolicy.remaining(100000,1000)==0);
  check(RecoveryPolicy.remaining(Long.MAX_VALUE,1000)==0);
  check(RecoveryPolicy.eligible(false,false,false,true,0,5000));
  check(!RecoveryPolicy.eligible(true,false,false,true,0,5000));
  check(!RecoveryPolicy.eligible(false,true,false,true,0,5000));
  check(!RecoveryPolicy.eligible(false,false,true,true,0,5000));
  check(!RecoveryPolicy.eligible(false,false,false,false,0,5000));
  check(!RecoveryPolicy.eligible(false,false,false,true,10000,5000));
  check(RecoveryPolicy.eligible(false,false,false,true,5000,5000));
  for(String phase:new String[]{"formats","transfer","retry","rate_wait"})check(RecoveryPolicy.networkPhase(phase));
  for(String phase:new String[]{"merge","merge_wait","verify","publish_wait","publish"})check(!RecoveryPolicy.networkPhase(phase));
  System.out.println("RecoveryPolicy: "+count+" checks passed");
 }
}
