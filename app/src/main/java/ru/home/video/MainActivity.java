package ru.home.video;
import android.app.Activity;
import android.os.Bundle;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import com.chaquo.python.Python;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;

public class MainActivity extends Activity {
 EditText url; TextView status; Spinner quality; Button inspect,download; ProgressBar progress;
 ArrayList<String> ids=new ArrayList<>(); String inspected=""; boolean busy=false; String lastError=""; TextView details;
 public class Callback { public void update(int n){runOnUiThread(()->{progress.setIndeterminate(n<0);if(n>=0){progress.setProgress(Math.min(100,n));details.setText(Math.min(100,n)+"%");}});} }
 @Override public void onCreate(Bundle b){super.onCreate(b);
 LinearLayout l=new LinearLayout(this);l.setOrientation(1);int p=(int)(20*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);
 ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll); scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});scroll.requestApplyInsets();
 TextView title=new TextView(this);title.setText("Video Downloader");title.setTextSize(26);l.addView(title);
 TextView sites=new TextView(this);sites.setText("VK Видео • RUTUBE • OK.RU");l.addView(sites);
 url=new EditText(this);url.setHint("HTTPS-ссылка на видео");url.setInputType(17);l.addView(url); Button paste=new Button(this);paste.setText("Вставить ссылку");l.addView(paste);paste.setOnClickListener(v->{if(busy)return;android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(c.hasPrimaryClip())url.setText(c.getPrimaryClip().getItemAt(0).coerceToText(this));});
 inspect=new Button(this);inspect.setText("Найти видео");l.addView(inspect);
 status=new TextView(this);l.addView(status);TextView q=new TextView(this);q.setText("Качество видео");l.addView(q);quality=new Spinner(this);l.addView(quality);
 download=new Button(this);download.setText("Скачать видео");download.setEnabled(false);l.addView(download);
 progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);l.addView(progress);details=new TextView(this);l.addView(details);Button log=new Button(this);log.setText("Копировать журнал ошибки");l.addView(log);log.setOnClickListener(v->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("VideoDownloader",lastError));Toast.makeText(this,lastError.isEmpty()?"Ошибок нет":"Журнал скопирован",Toast.LENGTH_SHORT).show();});
 TextView folder=new TextView(this);folder.setText("Сохранение: Download/VideoDownloader");l.addView(folder);
 inspect.setOnClickListener(v->lookup());download.setOnClickListener(v->save()); }
 void setBusy(boolean b){busy=b;inspect.setEnabled(!b);url.setEnabled(!b);quality.setEnabled(!b);download.setEnabled(!b&&!ids.isEmpty());progress.setIndeterminate(b);}
 void lookup(){String u=url.getText().toString().trim();ids.clear();inspected="";quality.setAdapter(null);progress.setProgress(0);details.setText("");lastError="";setBusy(true);status.setText("Получение форматов…");new Thread(()->{try{
 JSONObject obj=new JSONObject(Python.getInstance().getModule("downloader").callAttr("inspect",u).toString());JSONArray a=obj.getJSONArray("formats");ArrayList<String> labels=new ArrayList<>(), keys=new ArrayList<>();for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i);keys.add(f.getString("id"));labels.add(f.getString("label"));}
 runOnUiThread(()->{ids.addAll(keys);inspected=u;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));status.setText(obj.optString("title"));setBusy(false);});
 }catch(Exception e){error(e);}}).start();}
 void save(){String u=url.getText().toString().trim();if(!u.equals(inspected)){status.setText("Сначала найдите видео по новой ссылке");return;}int i=quality.getSelectedItemPosition();if(i<0||i>=ids.size())return;String fmt=ids.get(i);progress.setProgress(0);details.setText("");setBusy(true);status.setText("Загрузка…");new Thread(()->{File dir=null;Uri dest=null;try{
 dir=Files.createTempDirectory(getCacheDir().toPath(),"video").toFile();File f=new File(Python.getInstance().getModule("downloader").callAttr("download",u,fmt,dir.getAbsolutePath(),new Callback()).toString());
 ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.DISPLAY_NAME,f.getName());cv.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");cv.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VideoDownloader");cv.put(MediaStore.Downloads.IS_PENDING,1);dest=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);if(dest==null)throw new IOException("Не удалось создать файл");try(OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Нет доступа к файлу");Files.copy(f.toPath(),out);}cv.clear();cv.put(MediaStore.Downloads.IS_PENDING,0);getContentResolver().update(dest,cv,null,null);runOnUiThread(()->{setBusy(false);progress.setProgress(100);details.setText("100%");status.setText("Сохранено: "+f.getName());});
 }catch(Exception e){if(dest!=null)getContentResolver().delete(dest,null,null);error(e);}finally{if(dir!=null){File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}}}).start();}
 void error(Exception e){runOnUiThread(()->{setBusy(false);lastError=android.util.Log.getStackTraceString(e);progress.setProgress(0);details.setText("");String m=e.getMessage();status.setText("Ошибка: "+(m==null?e.toString():m.substring(Math.max(0,m.length()-350)))+"\nПолный журнал можно скопировать.");});}
}
