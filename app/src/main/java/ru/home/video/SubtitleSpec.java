package ru.home.video;

import java.util.List;
import java.util.Locale;

/** Sidecar selection is an independent additive field, not part of the media ID. */
final class SubtitleSpec {
 final String key,language,extension,kind,mime;
 private SubtitleSpec(String key,String kind,String language,String extension,String mime){
  this.key=key;this.kind=kind;this.language=language;this.extension=extension;this.mime=mime;
 }
 static SubtitleSpec parse(String key){
  if(key==null||key.isEmpty())return null;
  String[] p=key.split(":",-1);
  if(p.length!=3||!("manual".equals(p[0])||"auto".equals(p[0]))||!p[1].matches("[A-Za-z0-9][A-Za-z0-9_-]{0,34}"))return null;
  String mime;
  switch(p[2]){case "srt":mime="application/x-subrip";break;case "vtt":mime="text/vtt";break;case "ass":mime="text/x-ssa";break;case "ttml":mime="application/ttml+xml";break;default:return null;}
  return new SubtitleSpec(key,p[0],p[1],p[2],mime);
 }
 String label(){
  String lang=Locale.forLanguageTag(language.replace('_','-')).getDisplayLanguage(new Locale("ru"));
  if(lang.isEmpty()||lang.equalsIgnoreCase(language))lang=language;
  else lang=lang+" ("+language+")";
  return lang+" · "+extension.toUpperCase(Locale.ROOT)+" · "+("auto".equals(kind)?"Автоматические":"Предоставленные");
 }
 String stagedName(){return "subtitle-"+kind+"-"+language+"."+extension;}
 String outputName(String video){
  int dot=video.lastIndexOf('.');
  String base=dot>0?video.substring(0,dot):video;
  return base+"."+language+"."+extension;
 }
 static String label(String key){SubtitleSpec s=parse(key);return s==null?"Без субтитров":s.label();}
 static String preferred(List<String> available,String key){
  SubtitleSpec wanted=parse(key);if(wanted==null)return "";
  if(available.contains(key))return key;
  // Same language and origin only; never silently replace authored captions with auto.
  for(String item:available){SubtitleSpec s=parse(item);if(s!=null&&s.kind.equals(wanted.kind)&&s.language.equals(wanted.language))return item;}
  return "";
 }
}
