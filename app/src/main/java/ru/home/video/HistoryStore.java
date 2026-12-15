package ru.home.video;
import android.content.*;
import android.net.Uri;
import org.json.*;
final class HistoryStore {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("history",0);}
 static synchronized String raw(Context c){return prefs(c).getString("items","[]");}
 static synchronized int count(Context c){try{return new JSONArray(raw(c)).length();}catch(JSONException e){return 0;}}
 static synchronized void add(Context c,Uri uri,String name,long bytes,long ms,String url){try{JSONArray a=new JSONArray(raw(c));long sec=ms/1000;String duration=String.format(java.util.Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);a.put(new JSONObject().put("url",url).put("uri",uri.toString()).put("name",name).put("bytes",bytes).put("duration",duration).put("date",System.currentTimeMillis()));prefs(c).edit().putString("items",a.toString()).commit();}catch(Exception e){android.util.Log.e("HistoryStore","History save failed",e);}}
 static synchronized void remove(Context c,String uri){try{JSONArray a=new JSONArray(raw(c)),b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!uri.equals(j.optString("uri")))b.put(j);}prefs(c).edit().putString("items",b.toString()).commit();}catch(JSONException e){android.util.Log.e("HistoryStore","History remove failed",e);}}
}
