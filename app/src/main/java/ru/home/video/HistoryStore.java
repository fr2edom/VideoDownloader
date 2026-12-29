package ru.home.video;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;
final class HistoryStore {
 private static String validatedRaw=null;private static int validatedCount=0;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("history",0);}
 static void persist(Context c,JSONArray a){if(!prefs(c).edit().putString("items",a.toString()).commit())throw new IllegalStateException("Не удалось сохранить историю");}
 static synchronized String raw(Context c){String raw=prefs(c).getString("items","[]");if(raw.equals(validatedRaw))return raw;try{JSONArray a=new JSONArray(raw);HashSet<String> seen=new HashSet<>();boolean changed=false;for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);String id=j.optString("recordId");if(id.isEmpty()||!seen.add(id)){id=UUID.randomUUID().toString();j.put("recordId",id);seen.add(id);changed=true;}}if(changed){persist(c,a);raw=a.toString();}validatedRaw=raw;validatedCount=a.length();}catch(JSONException e){android.util.Log.e("HistoryStore","History migration failed",e);}return raw;}
 static synchronized boolean hasTask(Context c,String taskId){try{JSONArray a=new JSONArray(raw(c));for(int i=0;i<a.length();i++)if(taskId.equals(a.getJSONObject(i).optString("taskId")))return true;}catch(JSONException e){throw new IllegalStateException("Ошибка истории",e);}return false;}
 static synchronized int count(Context c){String raw=raw(c);return raw.equals(validatedRaw)?validatedCount:0;}
 static synchronized void add(Context c,Uri uri,String name,long bytes,long ms,String url,String recordId,String taskId,String videoId,String metrics,JSONObject fileMetadata) throws JSONException {JSONArray a=new JSONArray(raw(c));long sec=ms/1000;String duration=String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);JSONObject entry=new JSONObject().put("favorite",false).put("category","").put("recordId",recordId).put("taskId",taskId).put("videoId",videoId).put("url",url).put("uri",uri.toString()).put("name",name).put("bytes",bytes).put("duration",duration).put("date",System.currentTimeMillis()).put("metrics",metrics).put("fileMetadata",fileMetadata);JSONArray b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!recordId.equals(j.optString("recordId")))b.put(j);else{entry.put("favorite",j.optBoolean("favorite"));entry.put("category",j.optString("category",""));}}b.put(entry);persist(c,b);android.util.Log.i("HistoryStore","Saved recordId="+recordId+" taskId="+taskId);}
 static synchronized void remove(Context c,String id){try{JSONArray a=new JSONArray(raw(c)),b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!id.equals(j.optString("recordId")))b.put(j);}persist(c,b);}catch(JSONException e){throw new IllegalStateException("Не удалось удалить запись",e);}}

 static synchronized ArrayList<String> categories(Context c){
  try{
   JSONArray a=new JSONArray(prefs(c).getString("categories","[]"));ArrayList<String> names=new ArrayList<>();
   for(int i=0;i<a.length();i++){String name=a.getString(i);if(!LibraryPolicy.hasCategory(names,name))names.add(name);}
   return names;
  }catch(JSONException e){throw new IllegalStateException("Ошибка чтения категорий",e);}
 }
 private static void persistLibrary(Context c,JSONArray records,ArrayList<String> names){
  if(!prefs(c).edit().putString("items",records.toString()).putString("categories",new JSONArray(names).toString()).commit())
   throw new IllegalStateException("Не удалось сохранить медиатеку");
 }
 private static JSONObject find(JSONArray a,String id) throws JSONException{
  for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(id.equals(j.optString("recordId")))return j;}
  return null;
 }
 static synchronized boolean toggleFavorite(Context c,String id){
  try{JSONArray a=new JSONArray(raw(c));JSONObject j=find(a,id);if(j==null)return false;j.put("favorite",!j.optBoolean("favorite"));persist(c,a);return true;}
  catch(JSONException e){throw new IllegalStateException("Ошибка сохранения избранного",e);}
 }
 static synchronized String createCategory(Context c,String rawName){
  String name=LibraryPolicy.categoryName(rawName);ArrayList<String> names=categories(c);
  if(LibraryPolicy.hasCategory(names,name))throw new IllegalArgumentException("Такая категория уже существует");
  names.add(name);
  if(!prefs(c).edit().putString("categories",new JSONArray(names).toString()).commit())throw new IllegalStateException("Не удалось сохранить категорию");
  return name;
 }
 static synchronized boolean assignCategory(Context c,String id,String category){
  String name=category==null?"":category;
  if(!name.isEmpty()){
   String selected=null;for(String x:categories(c))if(LibraryPolicy.sameCategory(x,name)){selected=x;break;}
   if(selected==null)throw new IllegalArgumentException("Категория уже удалена");name=selected;
  }
  try{JSONArray a=new JSONArray(raw(c));JSONObject j=find(a,id);if(j==null)return false;j.put("category",name);persist(c,a);return true;}
  catch(JSONException e){throw new IllegalStateException("Ошибка сохранения категории",e);}
 }
 static synchronized String renameCategory(Context c,String old,String rawName){
  String name=LibraryPolicy.categoryName(rawName);ArrayList<String> names=categories(c);int at=names.indexOf(old);
  if(at<0)throw new IllegalArgumentException("Категория уже удалена");
  for(int i=0;i<names.size();i++)if(i!=at&&LibraryPolicy.sameCategory(names.get(i),name))throw new IllegalArgumentException("Такая категория уже существует");
  try{
   JSONArray a=new JSONArray(raw(c));names.set(at,name);
   for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(LibraryPolicy.sameCategory(old,j.optString("category","")))j.put("category",name);}
   persistLibrary(c,a,names);return name;
  }catch(JSONException e){throw new IllegalStateException("Ошибка переименования категории",e);}
 }
 static synchronized void deleteCategory(Context c,String name){
  ArrayList<String> names=categories(c);if(!names.remove(name))return;
  try{
   JSONArray a=new JSONArray(raw(c));
   for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(LibraryPolicy.sameCategory(name,j.optString("category","")))j.put("category","");}
   persistLibrary(c,a,names);
  }catch(JSONException e){throw new IllegalStateException("Ошибка удаления категории",e);}
 }
}
