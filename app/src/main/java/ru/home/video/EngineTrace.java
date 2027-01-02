package ru.home.video;

/** Recorded backend and version; v1 history represented only yt-dlp. */
final class EngineTrace {
 final boolean selected,changed,partial;
 final String first,last,firstId,lastId;
 EngineTrace(){this(false,"","","","",false,false);}
 private EngineTrace(boolean selected,String firstId,String first,String lastId,String last,boolean changed,boolean partial){
  this.selected=selected;this.firstId=firstId;this.first=first;this.lastId=lastId;this.last=last;this.changed=changed;this.partial=partial;
 }
 private static boolean known(String id){return "yt-dlp".equals(id)||"http-direct".equals(id);}
 EngineTrace legacy(){return new EngineTrace(selected,firstId,first,lastId,last,changed,true);}
 EngineTrace observe(String id,String version){
  if(!known(id))return legacy();
  String safe=EngineCheckPolicy.versionToken(version);
  String initialId=selected?firstId:id;
  String initial=first.isEmpty()&&initialId.equals(id)?safe:first;
  return new EngineTrace(true,initialId,initial,id,safe,changed||(selected&&!initialId.equals(id))||(!first.isEmpty()&&!safe.isEmpty()&&!first.equals(safe)),partial||safe.isEmpty());
 }
 String encode(){return "2;"+(selected?1:0)+";"+firstId+";"+first+";"+lastId+";"+last+";"+(changed?1:0)+";"+(partial?1:0);}
 static EngineTrace decode(String raw){
  if(raw==null||raw.length()>220)return new EngineTrace();
  String[] p=raw.split(";",-1);
  if(p.length==6&&"1".equals(p[0])){
   String id="1".equals(p[1])?"yt-dlp":"";
   p=new String[]{"2",p[1],id,p[2],id,p[3],p[4],p[5]};
  }
  if(p.length!=8||!"2".equals(p[0])||!flag(p[1])||!flag(p[6])||!flag(p[7]))return new EngineTrace();
  String first=EngineCheckPolicy.versionToken(p[3]),last=EngineCheckPolicy.versionToken(p[5]);
  if(!first.equals(p[3])||!last.equals(p[5]))return new EngineTrace();
  boolean selected="1".equals(p[1]),changed="1".equals(p[6]),partial="1".equals(p[7]);
  if(!selected&&(!p[2].isEmpty()||!p[4].isEmpty()||!first.isEmpty()||!last.isEmpty()||changed))return new EngineTrace();
  if(selected&&(!known(p[2])||!known(p[4])||((first.isEmpty()||last.isEmpty())&&!partial)))return new EngineTrace();
  if(selected&&p[2].equals(p[4])&&first.isEmpty()&&!last.isEmpty())return new EngineTrace();
  if(selected&&(!p[2].equals(p[4])||(!last.isEmpty()&&!last.equals(first)))&&!changed)return new EngineTrace();
  return new EngineTrace(selected,p[2],first,p[4],last,changed,partial);
 }
 private static boolean flag(String s){return "0".equals(s)||"1".equals(s);}
}
