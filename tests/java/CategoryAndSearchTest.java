package ru.home.video;
import java.util.*;

public final class CategoryAndSearchTest {
 private static int passed=0;
 static void check(String label,boolean condition){if(!condition)throw new AssertionError(label);passed++;}
 static void eq(String label,Object expected,Object actual){check(label,Objects.equals(expected,actual));}
 static void rejects(String label,Runnable task){boolean rejected=false;try{task.run();}catch(IllegalArgumentException ex){rejected=true;}check(label,rejected);}
 public static void main(String[] args){
  CategoryCatalog c=new CategoryCatalog();eq("new catalog default","",c.last());
  c.create("A"," Мультфильмы ");eq("trim name","Мультфильмы",c.name("A"));eq("id by name","A",c.idForName("мультфильмы"));
  c.create("B","Фильмы");c.select("A");eq("selected","A",c.last());eq("two categories",2,c.names().size());
  rejects("case insensitive duplicate",()->c.create("C","ФИЛЬМЫ"));rejects("id collision",()->c.create("A","Разное"));rejects("reserved",()->c.create("C","Без категории"));
  CategoryCatalog restored=new CategoryCatalog(c.entries(),c.last());eq("selection persists","A",restored.last());
  eq("name survives restart","Мультфильмы",restored.name("A"));eq("category order",Arrays.asList("Мультфильмы","Фильмы"),restored.names());
  String queued=restored.last();restored.rename("A","Анимация");eq("rename stable id","A",restored.last());eq("queued name follows rename","Анимация",restored.name(queued));eq("old name gone","",restored.idForName("Мультфильмы"));
  rejects("rename collision",()->restored.rename("B","анимация"));
  restored.delete("B");eq("non-selected deletion retains selection","A",restored.last());
  restored.delete("A");eq("delete selected resets","",restored.last());eq("queued category disappears","",restored.name(queued));
  CategoryCatalog afterDelete=new CategoryCatalog(restored.entries(),restored.last());eq("empty choice after restart","",afterDelete.last());
  afterDelete.create("C","Анимация");eq("recreated name not old queued id","",afterDelete.name(queued));eq("recreated name not auto-selected","",afterDelete.last());
  afterDelete.select(queued);eq("stale choice cannot resurrect","",afterDelete.last());afterDelete.select("C");eq("new id selectable","C",afterDelete.last());
  afterDelete.select("");eq("manual no category","",afterDelete.last());
  eq("stale persisted id normalized","",new CategoryCatalog(afterDelete.entries(),"missing").last());
  eq("exact label","1080p · MP4 · 2.00 ГБ",ByteFormat.label("1080p · MP4",2L<<30,"exact"));
  eq("approx label","1080p · MP4 · ≈ 2.00 ГБ",ByteFormat.label("1080p · MP4 · ~2048.0 МБ",2L<<30,"estimate"));
  eq("unknown label","1080p · MP4 · Размер неизвестен",ByteFormat.label("1080p · MP4",0,"unknown"));
  eq("unknown label replaced","1080p · MP4 · 1.00 МБ",ByteFormat.label("1080p · MP4 · Размер неизвестен",1048576,"exact"));
  eq("idempotent exact","1080p · MP4 · 1.00 МБ",ByteFormat.label("1080p · MP4 · 1.00 МБ",1048576,"exact"));
  eq("idempotent approximate","720p · MP4 · ≈ 512.00 КБ",ByteFormat.label("720p · MP4 · ≈ 512.00 КБ",524288,"estimate"));
  eq("legacy size kind","estimate",ByteFormat.kind("",100));eq("zero must be unknown","unknown",ByteFormat.kind("exact",0));
  eq("safe vk","vk",SearchDiagnostics.source("VkVideo.Ru"));eq("safe ok","ok",SearchDiagnostics.source("m.ok.ru"));
  eq("safe rutube","rutube",SearchDiagnostics.source("rutube.ru"));eq("lookalike","other",SearchDiagnostics.source("vkvideo.ru.example.com"));
  eq("video route","video",SearchDiagnostics.route("/video-123_456"));eq("clip route","clip",SearchDiagnostics.route("/clip/123/456"));
  eq("share route","share",SearchDiagnostics.route("/share/opaque"));eq("wall route","wall",SearchDiagnostics.route("/wall-12_34"));
  eq("unknown route not echoed","other",SearchDiagnostics.route("/private/token"));eq("arbitrary reason sanitized","unknown",SearchDiagnostics.kind("https://secret"));
  eq("unsupported code retained","unsupported",SearchDiagnostics.kind("unsupported"));
  check("unsupported message is meaningful",SearchDiagnostics.message("unsupported").contains("ссылки"));
  System.out.println("Category/size/search policy: "+passed+" checks passed");
 }
}
