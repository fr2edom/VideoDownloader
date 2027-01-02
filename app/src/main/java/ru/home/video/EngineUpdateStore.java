package ru.home.video;

import android.content.Context;
import android.content.SharedPreferences;

/** Separate bounded records for each channel: last attempt and last verified release. */
final class EngineUpdateStore {
 private EngineUpdateStore(){}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("engine_updates",0);}
 static EngineReleaseChannel channel(Context c){
  try{return EngineReleaseChannel.from(prefs(c).getString("channel","stable"));}catch(RuntimeException e){return EngineReleaseChannel.STABLE;}
 }
 static void select(Context c,EngineReleaseChannel channel){prefs(c).edit().putString("channel",channel.key).apply();}
 static EngineReleaseResult attempt(Context c,EngineReleaseChannel channel){return read(c,channel,"attempt:");}
 static EngineReleaseResult success(Context c,EngineReleaseChannel channel){
  EngineReleaseResult r=read(c,channel,"success:");return r!=null&&r.success()?r:null;
 }
 private static EngineReleaseResult read(Context c,EngineReleaseChannel channel,String prefix){
  try{return EngineReleaseResult.decode(channel,prefs(c).getString(prefix+channel.key,""));}catch(RuntimeException e){return null;}
 }
 static synchronized boolean save(Context c,EngineReleaseResult result){
  if(result==null||!result.persistable())return false;
  try{
   SharedPreferences.Editor edit=prefs(c).edit().putString("attempt:"+result.channel.key,result.encode());
   if(result.success())edit.putString("success:"+result.channel.key,result.encode());
   return edit.commit();
  }catch(RuntimeException e){return false;}
 }
}
