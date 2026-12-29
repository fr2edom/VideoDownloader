package ru.home.video;
import java.util.ArrayList;
import java.util.LinkedHashSet;
final class QueueControls {
 private QueueControls(){}
 static final int MAX_BATCH_LINKS=20;
 static boolean batchAllowed(int count){return count>0&&count<=MAX_BATCH_LINKS;}
 static String batchCountLabel(int count){return "Уникальных ссылок: "+count+" / "+MAX_BATCH_LINKS+(count>MAX_BATCH_LINKS?" — удалите лишние":"");}
 static int rate(int kib){return Math.max(0,Math.min(102400,kib));}
 static int retries(int n){return n<0?10:Math.min(20,n);}
 static int effectiveRate(int global,int local){global=rate(global);local=rate(local);return global==0?local:local==0?global:Math.min(global,local);}
 static boolean duplicate(String url,String id,String format,String otherUrl,String otherId,String otherFormat){
  return format.equals(otherFormat)&&(url.equals(otherUrl)||(!id.isEmpty()&&id.equals(otherId)));
 }
 static boolean visible(int filter,boolean active,boolean held,boolean paused){
  switch(filter){case 1:return active;case 2:return !active&&!held&&!paused;case 3:return !active&&(held||paused);default:return true;}
 }
 static ArrayList<String> links(String input){
  LinkedHashSet<String> unique=new LinkedHashSet<>();
  for(String line:input.split("\\s+")){String s=line.trim();if(!s.isEmpty())unique.add(s);}
  return new ArrayList<>(unique);
 }
}
