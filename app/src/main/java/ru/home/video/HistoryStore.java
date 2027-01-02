package ru.home.video;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;
final class HistoryStore {
 private static String validatedRaw=null;private static int validatedCount=0;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("history",0);}
 static void persist(Context c,JSONArray a){if(!prefs(c).edit().putString("items",a.toString()).commit())throw new IllegalStateException("Не удалось сохранить историю");QueueWidget.historyChanged(c);}
 static synchronized String raw(Context c){String raw=prefs(c).getString("items","[]");if(raw.equals(validatedRaw))return raw;try{JSONArray a=new JSONArray(raw);HashSet<String> seen=new HashSet<>();boolean changed=false;for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);String id=j.optString("recordId");if(id.isEmpty()||!seen.add(id)){id=UUID.randomUUID().toString();j.put("recordId",id);seen.add(id);changed=true;}}if(changed){persist(c,a);raw=a.toString();}validatedRaw=raw;validatedCount=a.length();}catch(JSONException e){android.util.Log.e("HistoryStore","History migration failed",e);}return raw;}
 static synchronized boolean hasTask(Context c,String taskId){try{JSONArray a=new JSONArray(raw(c));for(int i=0;i<a.length();i++)if(taskId.equals(a.getJSONObject(i).optString("taskId")))return true;}catch(JSONException e){throw new IllegalStateException("Ошибка истории",e);}return false;}
 static synchronized int count(Context c){String raw=raw(c);return raw.equals(validatedRaw)?validatedCount:0;}
 static synchronized int widgetCount(Context c){String raw=raw(c);return raw.equals(validatedRaw)?validatedCount:-1;}
 static synchronized void add(Context c,Uri uri,String name,long bytes,long ms,String url,String recordId,String taskId,String videoId,String metrics,JSONObject fileMetadata,String categoryId,MediaSpec spec,String format,String subtitle,Uri subtitleUri,String subtitleName,String bundleFolder,String bundleDirectoryUri,String engineTrace) throws JSONException {JSONArray a=new JSONArray(raw(c));long sec=ms/1000;String duration=String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);String assigned="";try{assigned=categoryName(c,categoryId);}catch(RuntimeException e){android.util.Log.w("HistoryStore","Category catalog unavailable; retaining video");}JSONObject entry=new JSONObject().put("favorite",false).put("category",assigned).put("recordId",recordId).put("taskId",taskId).put("videoId",videoId).put("url",url).put("uri",uri.toString()).put("name",name).put("bytes",bytes).put("duration",duration).put("date",System.currentTimeMillis()).put("metrics",metrics).put("engineTrace",EngineTrace.decode(engineTrace).encode()).put("fileMetadata",fileMetadata).put("mimeType",spec.mime).put("extension",spec.extension).put("mediaKind",spec.kind).put("format",format).put("subtitle",subtitle).put("subtitleUri",subtitleUri==null?"":subtitleUri.toString()).put("subtitleName",subtitleName).put("bundleFolder",bundleFolder).put("bundleDirectoryUri",bundleDirectoryUri);JSONArray b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!recordId.equals(j.optString("recordId")))b.put(j);else{entry.put("favorite",j.optBoolean("favorite"));entry.put("category",j.optString("category",""));}}b.put(entry);persist(c,b);android.util.Log.i("HistoryStore","Saved recordId="+recordId+" taskId="+taskId);}
 static synchronized void remove(Context c,String id){try{JSONArray a=new JSONArray(raw(c)),b=new JSONArray();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!id.equals(j.optString("recordId")))b.put(j);}persist(c,b);}catch(JSONException e){throw new IllegalStateException("Не удалось удалить запись",e);}}

 // Compare storage identity, not favorite/category changes. A redownload
 // may have replaced this record while file deletion was in progress.
 private static boolean sameBundle(JSONObject current,JSONObject expected){
  if(current==null||current.optLong("date")!=expected.optLong("date"))return false;
  for(String key:new String[]{"recordId","uri","name","subtitle","subtitleUri","subtitleName","bundleFolder","bundleDirectoryUri"})
   if(!current.optString(key).equals(expected.optString(key)))return false;
  return true;
 }

 static synchronized void addConversion(Context c,JSONObject expected,Uri uri,String name,long bytes,long ms,MediaSpec spec,JSONObject metadata,String method,String settings) throws JSONException {
  JSONArray entries=new JSONArray(raw(c));JSONObject source=find(entries,expected.optString("recordId"));
  if(!sameBundle(source,expected))throw new IllegalStateException("Исходная запись изменилась");
  String id=UUID.randomUUID().toString();
  JSONObject item=new JSONObject().put("recordId",id).put("taskId","").put("videoId","").put("url","")
   .put("uri",uri.toString()).put("name",name).put("bytes",bytes).put("date",System.currentTimeMillis())
   .put("category",source.optString("category","")).put("favorite",false).put("metrics","")
   .put("fileMetadata",metadata).put("mimeType",spec.mime).put("extension",spec.extension).put("mediaKind",spec.kind)
   .put("convertedFrom",source.optString("name")).put("conversionDurationMs",ms).put("localConversion",true)
   .put("conversionMethod",method).put("conversionSettings",settings);
  entries.put(item);persist(c,entries);
 }
 static synchronized boolean bundleCurrent(Context c,JSONObject expected){
  try{return sameBundle(find(new JSONArray(raw(c)),expected.optString("recordId")),expected);}
  catch(JSONException e){throw new IllegalStateException("Ошибка чтения комплекта",e);}
 }
 static synchronized boolean removeBundleIfCurrent(Context c,JSONObject expected){
  try{
   JSONArray a=new JSONArray(raw(c)),b=new JSONArray();
   if(!sameBundle(find(a,expected.optString("recordId")),expected))return false;
   for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(!expected.optString("recordId").equals(j.optString("recordId")))b.put(j);}
   persist(c,b);return true;
  }catch(JSONException e){throw new IllegalStateException("Ошибка удаления записи",e);}
 }

 static synchronized CategoryCatalog catalog(Context c){
  try{
   SharedPreferences p=prefs(c);String stored=p.getString("categoryCatalog",null);
   if(stored!=null){
    JSONArray a=new JSONArray(stored);LinkedHashMap<String,String> map=new LinkedHashMap<>();
    for(int i=0;i<a.length();i++){JSONObject entry=a.getJSONObject(i);String id=entry.getString("id");if(map.put(id,entry.getString("name"))!=null)throw new JSONException("Повтор id");}
    return new CategoryCatalog(map,p.getString("lastAddCategoryId",""));
   }
   // Additive migration of existing name-based categories; records stay unchanged.
   CategoryCatalog result=new CategoryCatalog();JSONArray a=new JSONArray(p.getString("categories","[]"));
   for(int i=0;i<a.length();i++){String name=a.getString(i);if(result.idForName(name).isEmpty())result.create(UUID.randomUUID().toString(),name);}
   persistCatalog(c,null,result);return result;
  }catch(JSONException e){throw new IllegalStateException("Ошибка чтения категорий",e);}
 }
 static synchronized ArrayList<String> categories(Context c){return catalog(c).names();}
 static synchronized String categoryName(Context c,String id){return catalog(c).name(id);}
 static synchronized String categoryId(Context c,String name){return catalog(c).idForName(name);}
 static synchronized String lastCategory(Context c){return catalog(c).last();}
 static synchronized void selectCategory(Context c,String id){CategoryCatalog categories=catalog(c);categories.select(id);persistCatalog(c,null,categories);}
 static synchronized String recordCategoryId(Context c,String recordId){
  try{JSONObject record=find(new JSONArray(raw(c)),recordId);return record==null?"":categoryId(c,record.optString("category"));}
  catch(JSONException e){throw new IllegalStateException("Ошибка чтения категории",e);}
 }
 private static void persistCatalog(Context c,JSONArray records,CategoryCatalog catalog){
  try{
   JSONArray entries=new JSONArray();for(Map.Entry<String,String> e:catalog.entries().entrySet())entries.put(new JSONObject().put("id",e.getKey()).put("name",e.getValue()));
   SharedPreferences.Editor editor=prefs(c).edit().putString("categoryCatalog",entries.toString()).putString("categories",new JSONArray(catalog.names()).toString()).putString("lastAddCategoryId",catalog.last());
   if(records!=null)editor.putString("items",records.toString());
   if(!editor.commit())throw new IllegalStateException("Не удалось сохранить категории");
  }catch(JSONException e){throw new IllegalStateException("Ошибка сохранения категорий",e);}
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
  CategoryCatalog catalog=catalog(c);String name=catalog.create(UUID.randomUUID().toString(),rawName);persistCatalog(c,null,catalog);return name;
 }
 static synchronized String createAndSelectCategory(Context c,String rawName){
  CategoryCatalog catalog=catalog(c);String id=UUID.randomUUID().toString();catalog.create(id,rawName);catalog.select(id);persistCatalog(c,null,catalog);return id;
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
  CategoryCatalog catalog=catalog(c);String id=catalog.idForName(old),name=catalog.rename(id,rawName);
  try{
   JSONArray a=new JSONArray(raw(c));
   for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(LibraryPolicy.sameCategory(old,j.optString("category","")))j.put("category",name);}
   persistCatalog(c,a,catalog);return name;
  }catch(JSONException e){throw new IllegalStateException("Ошибка переименования категории",e);}
 }
 static synchronized void deleteCategory(Context c,String name){
  CategoryCatalog catalog=catalog(c);String id=catalog.idForName(name);if(id.isEmpty())return;catalog.delete(id);
  try{
   JSONArray a=new JSONArray(raw(c));
   for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);if(LibraryPolicy.sameCategory(name,j.optString("category","")))j.put("category","");}
   persistCatalog(c,a,catalog);
  }catch(JSONException e){throw new IllegalStateException("Ошибка удаления категории",e);}
 }
}

