package ru.home.video;

/** Recorded backend selection, not a guess from the currently installed APK. */
final class EngineTrace {
 final boolean selected,changed,partial;
 final String first,last;
 EngineTrace(){this(false,"","",false,false);}
 private EngineTrace(boolean selected,String first,String last,boolean changed,boolean partial){
  this.selected=selected;this.first=first;this.last=last;this.changed=changed;this.partial=partial;
 }
 EngineTrace legacy(){return new EngineTrace(selected,first,last,changed,true);}
 EngineTrace observe(String id,String version){
  if(!"yt-dlp".equals(id))return legacy();
  String safe=EngineCheckPolicy.versionToken(version);
  String initial=first.isEmpty()?safe:first;
  return new EngineTrace(true,initial,safe,changed||(!first.isEmpty()&&!safe.isEmpty()&&!first.equals(safe)),partial||safe.isEmpty());
 }
 String encode(){return "1;"+(selected?1:0)+";"+first+";"+last+";"+(changed?1:0)+";"+(partial?1:0);}
 static EngineTrace decode(String raw){
  if(raw==null||raw.length()>180)return new EngineTrace();
  String[] p=raw.split(";",-1);
  if(p.length!=6||!"1".equals(p[0])||!flag(p[1])||!flag(p[4])||!flag(p[5]))return new EngineTrace();
  String first=EngineCheckPolicy.versionToken(p[2]),last=EngineCheckPolicy.versionToken(p[3]);
  if(!first.equals(p[2])||!last.equals(p[3]))return new EngineTrace();
  boolean selected="1".equals(p[1]),changed="1".equals(p[4]),partial="1".equals(p[5]);
  if(!selected&&(!first.isEmpty()||!last.isEmpty()||changed))return new EngineTrace();
  if(selected&&((first.isEmpty()||last.isEmpty())&&!partial||first.isEmpty()&&!last.isEmpty()))return new EngineTrace();
  if(!last.isEmpty()&&!last.equals(first)&&!changed)return new EngineTrace();
  return new EngineTrace(selected,first,last,changed,partial);
 }
 private static boolean flag(String s){return "0".equals(s)||"1".equals(s);}
}
