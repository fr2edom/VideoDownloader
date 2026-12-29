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
  ok("empty batch disabled",!QueueControls.batchAllowed(0));
  ok("one link enabled",QueueControls.batchAllowed(1));
  ok("twenty links enabled",QueueControls.batchAllowed(20));
  ok("twenty-one links disabled",!QueueControls.batchAllowed(21));
  eq("link limit",20,QueueControls.MAX_BATCH_LINKS);
  StringBuilder batch=new StringBuilder();for(int i=1;i<=20;i++)batch.append("https://example.test/video/long-link-").append(i).append("\r\n");
  eq("20 pasted links retained",20,QueueControls.links(batch.toString()).size());
  batch.append("https://example.test/video/long-link-1\n");
  eq("duplicate does not increase processing count",20,QueueControls.links(batch.toString()).size());
  batch.append("https://example.test/video/long-link-21");
  eq("over limit does not truncate",21,QueueControls.links(batch.toString()).size());
  ok("count matches actual unique list",QueueControls.batchCountLabel(20).equals("Уникальных ссылок: 20 / 20"));
  ok("overflow count warns",QueueControls.batchCountLabel(21).contains("21 / 20 — удалите лишние"));
  System.out.println("Queue controls: "+passed+"/31");
 }
}
