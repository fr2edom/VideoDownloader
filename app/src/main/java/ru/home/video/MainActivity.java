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
 public class Callback { public boolean cancelled(){return false;} public void attempt(int n){runOnUiThread(()->status.setText("Получение информации: попытка "+n+" из 3"));} }
 @Override public void onCreate(Bundle b){super.onCreate(b); if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
 LinearLayout l=new LinearLayout(this);l.setOrientation(1);int p=(int)(20*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);
 ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll); scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});scroll.requestApplyInsets();
 TextView title=new TextView(this);title.setText("Video Downloader 0.12");title.setTextSize(26);l.addView(title);
 TextView sites=new TextView(this);sites.setText("VK Видео • RUTUBE • OK.RU");l.addView(sites);
 url=new EditText(this);url.setHint("HTTPS-ссылка на видео");url.setInputType(17);l.addView(url); paste=new Button(this);paste.setText("Вставить ссылку");l.addView(paste);paste.setOnClickListener(v->{if(busy)return;android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(c.hasPrimaryClip())url.setText(c.getPrimaryClip().getItemAt(0).coerceToText(this));});
 inspect=new Button(this);inspect.setText("Найти видео");l.addView(inspect);
 status=new TextView(this);l.addView(status);TextView q=new TextView(this);q.setText("Качество видео");l.addView(q);quality=new Spinner(this);l.addView(quality);
 download=new Button(this);download.setText("Скачать видео");download.setEnabled(false);l.addView(download);
 cancel=new Button(this);cancel.setText("Отменить загрузку");cancel.setEnabled(false);l.addView(cancel);cancel.setOnClickListener(v->{if(!DownloadService.publishing)DownloadService.cancelled=true;cancel.setEnabled(false);status.setText("Отмена…");});
 progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);l.addView(progress);details=new TextView(this);l.addView(details);Button log=new Button(this);log.setText("Копировать журнал ошибки");l.addView(log);log.setOnClickListener(v->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("VideoDownloader",lastError));Toast.makeText(this,lastError.isEmpty()?"Ошибок нет":"Журнал скопирован",Toast.LENGTH_SHORT).show();});
 TextView folder=new TextView(this);folder.setText("Сохранение: Download/VideoDownloader");l.addView(folder);
 open=new Button(this);open.setText("Открыть скачанное видео");open.setEnabled(false);l.addView(open);open.setOnClickListener(v->{if(savedUri==null)return;android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_VIEW);intent.setDataAndType(savedUri,"video/mp4");intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(android.content.Intent.createChooser(intent,"Открыть видео"));}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"Видеоплеер не найден",Toast.LENGTH_SHORT).show();}});
 clear=new Button(this);clear.setText("Удалить незавершённые загрузки");l.addView(clear);clear.setOnClickListener(v->{if(busy||DownloadService.active)return;new android.app.AlertDialog.Builder(this).setMessage("Удалить все сохранённые части загрузок?").setNegativeButton("Нет",null).setPositiveButton("Удалить",(d,w)->{if(!busy&&!DownloadService.active){deleteTree(new File(getFilesDir(),"partial"));Toast.makeText(this,"Очистка завершена",Toast.LENGTH_SHORT).show();}}).show();});
 TextView ver=new TextView(this);l.addView(ver);new Thread(()->{try{String t=Python.getInstance().getModule("downloader").callAttr("versions").toString();runOnUiThread(()->ver.setText(t));}catch(Exception e){runOnUiThread(()->ver.setText("Версия Python недоступна"));}}).start();
 url.addTextChangedListener(new android.text.TextWatcher(){
 public void beforeTextChanged(CharSequence s,int start,int count,int after){}
 public void onTextChanged(CharSequence s,int start,int before,int count){if(!busy){ids.clear();inspected="";quality.setAdapter(null);download.setEnabled(false);progress.setProgress(0);details.setText("");status.setText("");lastError="";}}
 public void afterTextChanged(android.text.Editable e){}
 });
 inspect.setOnClickListener(v->lookup());download.setOnClickListener(v->save()); sync(); receiveShare(getIntent()); }
 @Override protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);setIntent(intent);sync();receiveShare(intent);}
 void receiveShare(android.content.Intent intent){
  if(intent==null||!android.content.Intent.ACTION_SEND.equals(intent.getAction()))return;
  CharSequence text=intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT);
  intent.setAction(null);intent.removeExtra(android.content.Intent.EXTRA_TEXT);
  if(busy||DownloadService.active){Toast.makeText(this,"Дождитесь окончания текущей операции и поделитесь ссылкой снова",Toast.LENGTH_LONG).show();return;}
  if(text!=null){java.util.regex.Matcher m=android.util.Patterns.WEB_URL.matcher(text);while(m.find()){
   String candidate=m.group().replaceAll("[.,;!?)]+$", "");
   Uri parsed=Uri.parse(candidate);String host=parsed.getHost();
   if(!"https".equalsIgnoreCase(parsed.getScheme())||host==null)continue;
   host=host.toLowerCase(java.util.Locale.ROOT);
   for(String domain:new String[]{"vk.ru","vk.com","vkvideo.ru","ok.ru","rutube.ru"}){
    if(host.equals(domain)||host.endsWith("."+domain)){url.setText(candidate);lookup();return;}
   }
  }}
  Toast.makeText(this,"Поддерживаемая HTTPS-ссылка не найдена",Toast.LENGTH_LONG).show();
 }
 void setBusy(boolean b){busy=b;paste.setEnabled(!b);if(!b)cancel.setEnabled(false);inspect.setEnabled(!b);url.setEnabled(!b);quality.setEnabled(!b);download.setEnabled(!b&&!ids.isEmpty());progress.setIndeterminate(b);}
 void lookup(){if(DownloadService.active)return;String u=url.getText().toString().trim();ids.clear();inspected="";quality.setAdapter(null);progress.setProgress(0);details.setText("");lastError="";setBusy(true);status.setText("Получение форматов…");new Thread(()->{try{
 JSONObject obj=new JSONObject(Python.getInstance().getModule("downloader").callAttr("inspect",u,new Callback()).toString());JSONArray a=obj.getJSONArray("formats");ArrayList<String> labels=new ArrayList<>(), keys=new ArrayList<>();for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i);keys.add(f.getString("id"));labels.add(f.getString("label"));}
 runOnUiThread(()->{ids.addAll(keys);inspected=u;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));videoTitle=obj.optString("title","Видео");int seconds=obj.optInt("duration",0);status.setText(obj.optString("title")+(seconds>0?"\nПродолжительность: "+(seconds/60)+" мин "+(seconds%60)+" с":""));setBusy(false);});
 }catch(Exception e){error(e);}}).start();}
 Button clear; long seen=-1; boolean attached=false; final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
 final Runnable tick=new Runnable(){public void run(){sync();handler.postDelayed(this,300);}};
 @Override protected void onStart(){super.onStart();handler.removeCallbacks(tick);handler.post(tick);}
 @Override protected void onStop(){handler.removeCallbacks(tick);super.onStop();}
 void sync(){if(DownloadService.active){if(!attached||seen!=DownloadService.generation){setBusy(true);url.setText(DownloadService.link);ids.clear();ids.add(DownloadService.format);inspected=DownloadService.link;videoTitle=DownloadService.title;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{DownloadService.label}));seen=DownloadService.generation;attached=true;}clear.setEnabled(false);cancel.setEnabled(!DownloadService.cancelled&&!DownloadService.publishing);status.setText(DownloadService.cancelled?"Отмена…":DownloadService.title+"\n"+DownloadService.message);progress.setIndeterminate(DownloadService.unknown);progress.setProgress(DownloadService.percent);details.setText(DownloadService.detail);}else if(attached|| (seen!=DownloadService.generation && DownloadService.generation>0)){seen=DownloadService.generation;attached=false;setBusy(true);url.setText(DownloadService.link);ids.clear();inspected="";quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{DownloadService.label}));setBusy(false);clear.setEnabled(true);status.setText(DownloadService.message);details.setText(DownloadService.detail);progress.setProgress(DownloadService.percent);lastError=DownloadService.errorLog;savedUri=DownloadService.resultUri;open.setEnabled(savedUri!=null);}}
 void save(){if(DownloadService.active)return;String u=url.getText().toString().trim();if(!u.equals(inspected)){status.setText("Сначала найдите видео по новой ссылке");return;}int i=quality.getSelectedItemPosition();if(i<0||i>=ids.size())return;DownloadService.link=u;DownloadService.format=ids.get(i);DownloadService.label=quality.getSelectedItem().toString();DownloadService.title=videoTitle;DownloadService.message="Подготовка загрузки";DownloadService.detail="";DownloadService.errorLog="";DownloadService.resultUri=null;DownloadService.percent=0;DownloadService.unknown=true;DownloadService.publishing=false;DownloadService.cancelled=false;DownloadService.generation++;DownloadService.active=true;try{startForegroundService(new android.content.Intent(this,DownloadService.class).setAction("start"));sync();}catch(Exception e){DownloadService.active=false;seen=DownloadService.generation;error(e);}}
 void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);f.delete();}
 void error(Exception e){runOnUiThread(()->{setBusy(false);lastError=android.util.Log.getStackTraceString(e);progress.setProgress(0);details.setText("");String m=e.getMessage();String low=lastError.toLowerCase(java.util.Locale.ROOT);String friendly=low.contains("only available to followers")?"Видео доступно только подписчикам":low.contains("incompleteread")?"Сервер передал неполный ответ. Повторите поиск позже.":low.contains("unsupported url")?(low.contains("ok.ru/clip/")?"Не удалось обработать ссылку OK Клипа":"Ссылка пока не поддерживается"):(low.contains("no address associated")||low.contains("name resolution"))?"Ошибка DNS. Повторите скачивание той же ссылки и качества.":low.contains("timed out")?"Превышено время ожидания ответа":low.contains("загрузка отменена")?"Загрузка отменена":(m==null?e.toString():m.substring(Math.max(0,m.length()-350)));status.setText(friendly+"\nПолный журнал можно скопировать.");});}
}
