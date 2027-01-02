package ru.home.video;

public final class EngineBundlePolicyTest {
 private static int checks;
 private static void check(EngineBundlePolicy.Status expected,boolean loaded,String engine,String ejs){
  checks++;
  if(EngineBundlePolicy.compare("2026.12.12","0.9.0",loaded,engine,ejs)!=expected)
   throw new AssertionError("bundle status check "+checks);
 }
 public static void main(String[] args){
  check(EngineBundlePolicy.Status.MATCHED,true,"2026.12.12","0.9.0");
  check(EngineBundlePolicy.Status.MISMATCH,true,"2026.12.22.232701","0.9.0");
  check(EngineBundlePolicy.Status.MISMATCH,true,"2026.12.12","0.8.0");
  check(EngineBundlePolicy.Status.MISMATCH,true,"2026.11.01","");
  check(EngineBundlePolicy.Status.MISMATCH,false,null,"1.0.0");
  check(EngineBundlePolicy.Status.UNKNOWN,true,"","0.9.0");
  check(EngineBundlePolicy.Status.UNKNOWN,true,"2026.12.12",null);
  check(EngineBundlePolicy.Status.UNKNOWN,false,"2026.12.12","0.9.0");
  check(EngineBundlePolicy.Status.UNKNOWN,true,"https://secret","0.9.0");
  check(EngineBundlePolicy.Status.UNKNOWN,true,"2026.12.12","token\nsecret");
  if(EngineBundlePolicy.compare("","0.9.0",true,"2026.12.12","0.9.0")!=EngineBundlePolicy.Status.UNKNOWN)throw new AssertionError("missing pin");
  checks++;
  for(EngineBundlePolicy.Status s:EngineBundlePolicy.Status.values()){
   if(EngineBundlePolicy.message(s).isEmpty())throw new AssertionError("missing message");
   checks++;
  }
  System.out.println("EngineBundlePolicyTest: "+checks+"/"+checks+" passed");
 }
}
