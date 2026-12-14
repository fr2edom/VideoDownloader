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
 volatile boolean cancelRequested=false; Button cancel,open,paste; String videoTitle="Видео"; Uri savedUri;
 public class Callback {
  public boolean cancelled(){return cancelRequested || DownloadService.cancelled;}
  public void attempt(int n){runOnUiThread(()->status.setText("Получение информации: попытка "+n+" из 3"));}
  public void report(int n,double speed,int eta,long bytes,long total,String stage){DownloadService.report(n,speed,eta,total,stage);runOnUiThread(()->{progress.setIndeterminate(total<=0);progress.setProgress(Math.min(99,n));status.setText("Загрузка: "+stage);details.setText((total>0?Math.min(99,n)+"% · ":"")+String.format(java.util.Locale.US,"%.1f / %s МБ · %.2f МБ/с",bytes/1048576.0,total>0?String.format(java.util.Locale.US,"%.1f",total/1048576.0):"?",speed/1048576)+(eta>=0?" · этап: "+(eta/3600)+" ч "+(eta%3600/60)+" мин "+(eta%60)+" с":""));});}
  public void merge(String v,String a,String out) throws IOException {
   DownloadService.report(99,0,-1,0,"Объединение");runOnUiThread(()->{status.setText("Объединение видео и звука…");progress.setIndeterminate(true);});
   android.media.MediaExtractor ve=new android.media.MediaExtractor(), ae=new android.media.MediaExtractor(); android.media.MediaMuxer mux=null;
   try {ve.setDataSource(v);ae.setDataSource(a);int vi=track(ve,"video/"), ai=track(ae,"audio/");ve.selectTrack(vi);ae.selectTrack(ai);
    mux=new android.media.MediaMuxer(out,android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    int vt=mux.addTrack(ve.getTrackFormat(vi)),at=mux.addTrack(ae.getTrackFormat(ai));mux.start();copyTrack(ve,mux,vt);copyTrack(ae,mux,at);mux.stop();
   } finally {try {if(mux!=null)mux.release();} finally {ve.release();ae.release();}}
  }
  private int track(android.media.MediaExtractor e,String prefix) throws IOException {for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith(prefix))return i;}throw new IOException("Поток не найден: "+prefix);}
  private void copyTrack(android.media.MediaExtractor e,android.media.MediaMuxer m,int track) throws IOException {java.nio.ByteBuffer buf=java.nio.ByteBuffer.allocateDirect(1024*1024);android.media.MediaCodec.BufferInfo bi=new android.media.MediaCodec.BufferInfo();while(e.getSampleTime()>=0){if(cancelRequested || DownloadService.cancelled)throw new IOException("Загрузка отменена");long size=e.getSampleSize();if(size>32L*1024*1024)throw new IOException("Слишком большой медиасэмпл");if(size>buf.capacity())buf=java.nio.ByteBuffer.allocateDirect((int)size);buf.clear();int n=e.readSampleData(buf,0);if(n<0)break;bi.set(0,n,e.getSampleTime(),(e.getSampleFlags()&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);m.writeSampleData(track,buf,bi);e.advance();}}
 }
 @Override public void onCreate(Bundle b){super.onCreate(b); if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
 LinearLayout l=new LinearLayout(this);l.setOrientation(1);int p=(int)(20*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);
 ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll); scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});scroll.requestApplyInsets();
 TextView title=new TextView(this);title.setText("Video Downloader 0.10");title.setTextSize(26);l.addView(title);
 TextView sites=new TextView(this);sites.setText("VK Видео • RUTUBE • OK.RU");l.addView(sites);
 url=new EditText(this);url.setHint("HTTPS-ссылка на видео");url.setInputType(17);l.addView(url); paste=new Button(this);paste.setText("Вставить ссылку");l.addView(paste);paste.setOnClickListener(v->{if(busy)return;android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(c.hasPrimaryClip())url.setText(c.getPrimaryClip().getItemAt(0).coerceToText(this));});
 inspect=new Button(this);inspect.setText("Найти видео");l.addView(inspect);
 status=new TextView(this);l.addView(status);TextView q=new TextView(this);q.setText("Качество видео");l.addView(q);quality=new Spinner(this);l.addView(quality);
 download=new Button(this);download.setText("Скачать видео");download.setEnabled(false);l.addView(download);
 cancel=new Button(this);cancel.setText("Отменить загрузку");cancel.setEnabled(false);l.addView(cancel);cancel.setOnClickListener(v->{cancelRequested=true;DownloadService.cancelled=true;cancel.setEnabled(false);status.setText("Отмена…");});
 progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);l.addView(progress);details=new TextView(this);l.addView(details);Button log=new Button(this);log.setText("Копировать журнал ошибки");l.addView(log);log.setOnClickListener(v->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("VideoDownloader",lastError));Toast.makeText(this,lastError.isEmpty()?"Ошибок нет":"Журнал скопирован",Toast.LENGTH_SHORT).show();});
 TextView folder=new TextView(this);folder.setText("Сохранение: Download/VideoDownloader");l.addView(folder);
 open=new Button(this);open.setText("Открыть скачанное видео");open.setEnabled(false);l.addView(open);open.setOnClickListener(v->{if(savedUri==null)return;android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_VIEW);intent.setDataAndType(savedUri,"video/mp4");intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(android.content.Intent.createChooser(intent,"Открыть видео"));}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"Видеоплеер не найден",Toast.LENGTH_SHORT).show();}});
 Button clear=new Button(this);clear.setText("Удалить незавершённые загрузки");l.addView(clear);clear.setOnClickListener(v->{if(busy||DownloadService.active)return;new android.app.AlertDialog.Builder(this).setMessage("Удалить все сохранённые части загрузок?").setNegativeButton("Нет",null).setPositiveButton("Удалить",(d,w)->{if(!busy&&!DownloadService.active){deleteTree(new File(getFilesDir(),"partial"));Toast.makeText(this,"Очистка завершена",Toast.LENGTH_SHORT).show();}}).show();});
 TextView ver=new TextView(this);l.addView(ver);new Thread(()->{try{String t=Python.getInstance().getModule("downloader").callAttr("versions").toString();runOnUiThread(()->ver.setText(t));}catch(Exception e){runOnUiThread(()->ver.setText("Версия Python недоступна"));}}).start();
 url.addTextChangedListener(new android.text.TextWatcher(){
 public void beforeTextChanged(CharSequence s,int start,int count,int after){}
 public void onTextChanged(CharSequence s,int start,int before,int count){if(!busy){ids.clear();inspected="";quality.setAdapter(null);download.setEnabled(false);progress.setProgress(0);details.setText("");status.setText("");lastError="";}}
 public void afterTextChanged(android.text.Editable e){}
 });
 inspect.setOnClickListener(v->lookup());download.setOnClickListener(v->save()); }
 void setBusy(boolean b){busy=b;paste.setEnabled(!b);if(!b)cancel.setEnabled(false);inspect.setEnabled(!b);url.setEnabled(!b);quality.setEnabled(!b);download.setEnabled(!b&&!ids.isEmpty());progress.setIndeterminate(b);}
 void lookup(){cancelRequested=false;DownloadService.cancelled=false;String u=url.getText().toString().trim();ids.clear();inspected="";quality.setAdapter(null);progress.setProgress(0);details.setText("");lastError="";setBusy(true);status.setText("Получение форматов…");new Thread(()->{try{
 JSONObject obj=new JSONObject(Python.getInstance().getModule("downloader").callAttr("inspect",u,new Callback()).toString());JSONArray a=obj.getJSONArray("formats");ArrayList<String> labels=new ArrayList<>(), keys=new ArrayList<>();for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i);keys.add(f.getString("id"));labels.add(f.getString("label"));}
 runOnUiThread(()->{ids.addAll(keys);inspected=u;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));videoTitle=obj.optString("title","Видео");int seconds=obj.optInt("duration",0);status.setText(obj.optString("title")+(seconds>0?"\nПродолжительность: "+(seconds/60)+" мин "+(seconds%60)+" с":""));setBusy(false);});
 }catch(Exception e){error(e);}}).start();}
 void verifyTracks(File f) throws IOException {
  android.media.MediaExtractor e=new android.media.MediaExtractor();
  try {e.setDataSource(f.getAbsolutePath()); boolean video=false,audio=false;
   for(int i=0;i<e.getTrackCount();i++){String mime=e.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null){video|=mime.startsWith("video/");audio|=mime.startsWith("audio/");}}
   if(!video||!audio)throw new IOException("В скачанном файле отсутствует видео или звук");
  } finally {e.release();}
 }
 void save(){if(DownloadService.active){status.setText("Уже выполняется загрузка");return;}String u=url.getText().toString().trim();if(!u.equals(inspected)){status.setText("Сначала найдите видео по новой ссылке");return;}int i=quality.getSelectedItemPosition();if(i<0||i>=ids.size())return;String fmt=ids.get(i);String displayName=videoTitle.replaceAll("[\\p{Cntrl}/]", "_").replace((char)92, '_');displayName=displayName.replaceFirst("(?i)(\\.mp4)+$", "");if(displayName.isEmpty())displayName="Видео";if(displayName.length()>100)displayName=displayName.substring(0,100);final String outputName=displayName+".mp4";cancelRequested=false;lastError="";progress.setProgress(0);details.setText("");setBusy(true);cancel.setEnabled(true);status.setText("Загрузка…");DownloadService.cancelled=false;DownloadService.active=true;try{startForegroundService(new android.content.Intent(this,DownloadService.class));}catch(Exception e){DownloadService.active=false;error(e);return;}new Thread(()->{File dir=null;Uri dest=null;boolean published=false;try{
 String key=java.util.UUID.nameUUIDFromBytes((Python.getInstance().getModule("downloader").callAttr("normalize",u).toString()+"\n"+fmt).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();dir=new File(new File(getFilesDir(),"partial"),key);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Не удалось создать папку загрузки");File f=new File(Python.getInstance().getModule("downloader").callAttr("download",u,fmt,dir.getAbsolutePath(),new Callback()).toString());
 if(cancelRequested || DownloadService.cancelled)throw new IOException("Загрузка отменена");verifyTracks(f);if(cancelRequested || DownloadService.cancelled)throw new IOException("Загрузка отменена");runOnUiThread(()->cancel.setEnabled(false));ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.DISPLAY_NAME,outputName);cv.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");cv.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VideoDownloader");cv.put(MediaStore.Downloads.IS_PENDING,1);dest=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);if(dest==null)throw new IOException("Не удалось создать файл");try(OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Нет доступа к файлу");Files.copy(f.toPath(),out);}cv.clear();cv.put(MediaStore.Downloads.IS_PENDING,0);getContentResolver().update(dest,cv,null,null);published=true;DownloadService.finish("Сохранено: "+outputName);final Uri completed=dest;runOnUiThread(()->{setBusy(false);progress.setProgress(100);details.setText("100%");status.setText("Сохранено: "+outputName);savedUri=completed;open.setEnabled(true);});
 }catch(Exception e){if(dest!=null)getContentResolver().delete(dest,null,null);DownloadService.finish((cancelRequested||DownloadService.cancelled)?"Загрузка отменена":"Ошибка загрузки");error(e);}finally{if(dir!=null&&published){File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}DownloadService.active=false;stopService(new android.content.Intent(this,DownloadService.class));}}).start();}
 void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);f.delete();}
 void error(Exception e){runOnUiThread(()->{setBusy(false);lastError=android.util.Log.getStackTraceString(e);progress.setProgress(0);details.setText("");String m=e.getMessage();String low=lastError.toLowerCase(java.util.Locale.ROOT);String friendly=low.contains("only available to followers")?"Видео доступно только подписчикам":low.contains("incompleteread")?"Сервер передал неполный ответ. Повторите поиск позже.":low.contains("unsupported url")?(low.contains("ok.ru/clip/")?"Не удалось обработать ссылку OK Клипа":"Ссылка пока не поддерживается"):(low.contains("no address associated")||low.contains("name resolution"))?"Ошибка DNS. Повторите скачивание той же ссылки и качества.":low.contains("timed out")?"Превышено время ожидания ответа":low.contains("загрузка отменена")?"Загрузка отменена":(m==null?e.toString():m.substring(Math.max(0,m.length()-350)));status.setText(friendly+"\nПолный журнал можно скопировать.");});}
}
