package ru.home.video;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;

/** One latest result per finite source label. No URI, title, raw messages or credentials. */
final class EngineDiagnosticsStore {
 private static final String KEY="latest";
 private EngineDiagnosticsStore(){}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("engine_diagnostics",0);}
 static LinkedHashMap<String,EngineProbeResult> load(Context c){
  LinkedHashMap<String,EngineProbeResult> result=new LinkedHashMap<>();
  try{
   String raw=prefs(c).getString(KEY,"[]");
   if(raw.length()>16384)return result;
   JSONArray items=new JSONArray(raw);
   for(int i=0;i<Math.min(items.length(),13);i++){
    JSONObject v=items.optJSONObject(i);if(v==null)continue;
    EngineProbeResult item=EngineProbeResult.create(v.optString("source"),v.optString("reason"),v.optInt("formats"),v.optString("version"),v.optLong("time"),v.optLong("elapsed"),v.optString("direct"));
    if(item!=null)result.put(item.label,item);
   }
  }catch(Exception ignored){}
  return result;
 }
 static void save(Context c,LinkedHashMap<String,EngineProbeResult> results){
  try{
   JSONArray items=new JSONArray();
   for(EngineProbeResult v:results.values()){
    items.put(new JSONObject().put("source",v.label).put("reason",v.reason).put("formats",v.formats).put("version",v.version).put("time",v.time).put("elapsed",v.elapsed).put("direct",v.direct));
   }
   prefs(c).edit().putString(KEY,items.toString()).apply();
  }catch(Exception e){android.util.Log.w("EngineDiagnostics","Unable to save diagnostics");}
 }
 static void clear(Context c){prefs(c).edit().remove(KEY).apply();}
}
