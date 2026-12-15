package ru.home.video;
import android.content.*;
import org.json.*;
import java.util.*;
final class QueueStore {
 static class Job {final String url,format,label,title; Job(String u,String f,String l,String t){url=u;format=f;label=l;title=t;} JSONObject json() throws JSONException{return new JSONObject().put("url",url).put("format",format).put("label",label).put("title",title);}}
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("queue",0);}
 static synchronized ArrayList<Job> jobs(Context c){ArrayList<Job> out=new ArrayList<>();try{JSONArray a=new JSONArray(prefs(c).getString("jobs","[]"));for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);out.add(new Job(j.getString("url"),j.getString("format"),j.getString("label"),j.getString("title")));}}catch(JSONException e){throw new IllegalStateException(e);}return out;}
 static void save(Context c,ArrayList<Job> a){try{JSONArray j=new JSONArray();for(Job x:a)j.put(x.json());if(!prefs(c).edit().putString("jobs",j.toString()).commit())throw new IllegalStateException("Не удалось сохранить очередь");}catch(JSONException e){throw new IllegalStateException(e);}}
 static synchronized void add(Context c,Job j){ArrayList<Job>a=jobs(c);for(Job x:a)if(x.url.equals(j.url)&&x.format.equals(j.format))return;a.add(j);save(c,a);}
 static synchronized void remove(Context c,int i){ArrayList<Job>a=jobs(c);if(i>=0&&i<a.size()&&!(i==0&&DownloadService.active)){a.remove(i);save(c,a);if(a.isEmpty())resume(c);}}
 static synchronized void removeWithPartial(Context c,Job selected) throws java.io.IOException {int i=index(c,selected);if(i<0)return;if(i==0&&DownloadService.active)throw new java.io.IOException("Загрузка активна");java.io.File dir=DownloadService.partialDir(c,selected.url,selected.format);for(Job other:jobs(c)){if(other.url.equals(selected.url)&&other.format.equals(selected.format))continue;if(DownloadService.partialDir(c,other.url,other.format).equals(dir)){remove(c,i);return;}}if(dir.exists())deletePartial(dir);remove(c,i);}
 static void deletePartial(java.io.File f) throws java.io.IOException {if(!f.exists())return;if(f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())){java.io.File[] children=f.listFiles();if(children==null)throw new java.io.IOException("Не удалось прочитать папку");for(java.io.File child:children)deletePartial(child);}if(!f.delete()&&f.exists())throw new java.io.IOException("Не удалось удалить файл");}
 static boolean paused(Context c){return prefs(c).getBoolean("paused",false);}
 static synchronized int index(Context c,Job selected){ArrayList<Job>a=jobs(c);for(int i=0;i<a.size();i++)if(a.get(i).url.equals(selected.url)&&a.get(i).format.equals(selected.format))return i;return -1;}
 static synchronized void move(Context c,Job selected,int delta){ArrayList<Job>a=jobs(c);int i=index(c,selected),j=i+delta;int first=DownloadService.active?1:0;if(i>=first&&j>=first&&j<a.size()){Collections.swap(a,i,j);save(c,a);}}
 static synchronized void complete(Context c){ArrayList<Job>a=jobs(c);if(!a.isEmpty()){a.remove(0);save(c,a);if(a.isEmpty())resume(c);}}
 static void pause(Context c){prefs(c).edit().putBoolean("paused",true).commit();}
 static void resume(Context c){prefs(c).edit().putBoolean("paused",false).commit();}
 static synchronized Job next(Context c){ArrayList<Job>a=jobs(c);return a.isEmpty()||prefs(c).getBoolean("paused",false)?null:a.get(0);}
}
