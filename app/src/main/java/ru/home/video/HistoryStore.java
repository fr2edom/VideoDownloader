package ru.home.video;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;
final class HistoryStore {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("history",0);}
 static void persist(Context c,JSONArray a){if(!prefs(c).edit().putString("items",a.toString()).commit())throw new IllegalStateException("Не удалось сохранить историю");}
 static synchronized String raw(Context c){String raw=prefs(c).getString("items","[]");try{JSONArray a=new JSONArray(raw);HashSet<String> seen=new HashSet<>();boolean changed=false;for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);String id=j.optString("recordId");if(id.isEmpty()||!seen.add(id)){id=UUID.randomUUID().toString();j.put("recordId",id);seen.add(id);changed=true;}}if(changed){persist(c,a);return a.toString();}}catch(JSONException e){android.util.Log.e("HistoryStore","History migration failed",e);}return raw;}
 static synchronized boolean hasTask(Context c,String taskId){try{JSONArray a=new JSONArray(raw(c));for(int i=0;i<a.length();i++)if(taskId.equals(a.getJSONObject(i).optString("taskId")))return true;}catch(JSONException e){throw new IllegalStateException("Ошибка истории",e);}return false;}
 static synchronized int count(Context c){try{return new JSONArray(raw(c)).length();}catch(JSONException e){return 0;}}
 static synchronized void add(Context c,Uri uri,String name,long bytes,long ms,String url,String recordId,String taskId,String videoId,String metrics) throws JSONException {JSONArray a=new JSONArray(raw(c));long sec=ms/1000;String duration=String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);JSONObject entry=new JSONObject().put("recordId",recordId).put("taskId",taskId).put("videoId",videoId).put("url",url).put("uri",uri.toString()).put("name",name).put("bytes",bytes).put("duration",duration).put("date",System.currentTimeMillis()).put("metrics",metrics);JSONArray b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!recordId.equals(j.optString("recordId")))b.put(j);}b.put(entry);persist(c,b);android.util.Log.i("HistoryStore","Saved recordId="+recordId+" taskId="+taskId);}
 static synchronized void remove(Context c,String id){try{JSONArray a=new JSONArray(raw(c)),b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!id.equals(j.optString("recordId")))b.put(j);}persist(c,b);}catch(JSONException e){android.util.Log.e("HistoryStore","History remove failed",e);}}
}
