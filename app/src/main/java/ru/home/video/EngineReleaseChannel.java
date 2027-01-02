package ru.home.video;

/** Fixed official upstream release repositories; no arbitrary update URLs. */
enum EngineReleaseChannel {
 STABLE("stable","Stable (стабильный)","yt-dlp"),
 NIGHTLY("nightly","Nightly (экспериментальный)","yt-dlp-nightly-builds");
 final String key,label,repository;
 EngineReleaseChannel(String key,String label,String repository){this.key=key;this.label=label;this.repository=repository;}
 static EngineReleaseChannel from(String key){return "nightly".equals(key)?NIGHTLY:STABLE;}
 String api(){return "https://api.github.com/repos/yt-dlp/"+repository+"/releases/latest";}
 boolean validTag(String tag){
  if(!EngineCheckPolicy.validTag(tag))return false;
  if(this==STABLE)return true;
  if(!tag.matches("[0-9]{4}\\.[0-9]{2}\\.[0-9]{2}\\.[0-9]{6}"))return false;
  String suffix=tag.substring(tag.lastIndexOf('.')+1);
  return Integer.parseInt(suffix.substring(0,2))<24&&Integer.parseInt(suffix.substring(2,4))<60&&Integer.parseInt(suffix.substring(4,6))<60;
 }
 String notesPage(String tag){
  String base="https://github.com/yt-dlp/"+repository+"/releases/";
  return validTag(tag)?base+"tag/"+tag:base+"latest";
 }
}
