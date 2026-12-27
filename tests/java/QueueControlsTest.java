package ru.home.video;
public final class QueueControlsTest {
 private static int passed;
 private static void eq(String name,long expected,long actual){if(expected!=actual)throw new AssertionError(name+": "+actual);passed++;}
 private static void ok(String name,boolean value){eq(name,1,value?1:0);}
 public static void main(String[] args){
  eq("unlimited",0,QueueControls.effectiveRate(0,0));
  eq("global only",512,QueueControls.effectiveRate(512,0));
  eq("local only",256,QueueControls.effectiveRate(0,256));
  eq("local cannot exceed global",512,QueueControls.effectiveRate(512,1024));
  eq("lower local",256,QueueControls.effectiveRate(512,256));
  eq("negative normalized",0,QueueControls.rate(-1));
  eq("upper bounded",102400,QueueControls.rate(999999));
  eq("zero retries",0,QueueControls.retries(0));
  eq("retry ceiling",20,QueueControls.retries(100));
  eq("bad retry default",10,QueueControls.retries(-1));
  ok("same ID and format",QueueControls.duplicate("a","id","f","b","id","f"));
  ok("different quality allowed",!QueueControls.duplicate("a","id","f","b","id","g"));
  ok("same URL",QueueControls.duplicate("a","","f","a","","f"));
  ok("missing IDs not equal",!QueueControls.duplicate("a","","f","b","","f"));
  ok("active visible",QueueControls.visible(1,true,false,false));
  ok("paused filter",QueueControls.visible(3,false,true,false));
  ok("global pause filter",QueueControls.visible(3,false,false,true));
  ok("waiting excludes held",!QueueControls.visible(2,false,true,false));
  ok("active excluded from waiting",!QueueControls.visible(2,true,false,false));
  eq("batch unique",2,QueueControls.links("https://a\nhttps://b\nhttps://a").size());
  eq("batch blank",0,QueueControls.links(" \n ").size());
  System.out.println("Queue controls: "+passed+"/21");
 }
}
